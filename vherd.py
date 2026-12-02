#!/usr/bin/env python3
"""The v-herd deployment of the Vaadin app in the current directory.

  python3 vherd.py            doctor: what state the deployment is in, and the one thing to do next
  python3 vherd.py init       write vherd.conf, the Dockerfile if missing, and this script into the app
  python3 vherd.py form       what goes into the v-herd admin form; secrets only by name
  python3 vherd.py status     last v-herd build and the public URL, console masked
  python3 vherd.py build      docker build with the build args v-herd passes
  python3 vherd.py run        docker run under the runtime memory limit and env vars, on VHERD_LOCAL_PORT
  python3 vherd.py check      build, run, wait for an answer, report memory, stop

vherd.conf names where each secret comes from, never its value:
  literal:VALUE  env:NAME  file:PATH  prokey (~/.vaadin/proKey)  offlinekey (~/.vaadin/offlineKey)
Standard library only, Python 3.9 or newer.
"""
import base64
import configparser
import datetime
import json
import os
import re
import shutil
import subprocess
import sys
import time
import urllib.error
import urllib.request

SKILL_SCRIPT = os.path.expanduser('~/.claude/skills/mcm-v-herd-deploy/scripts/vherd.py')
SKILL_DOCKERFILE = os.path.expanduser('~/.claude/skills/mcm-v-herd-deploy/templates/Dockerfile')
JENKINS = 'https://v-herd.eu:8443/jenkins'
ADMIN = 'https://v-herd.eu:8443/admin'
PUBLIC = 'https://v-herd.eu'
CREDENTIALS = os.environ.get('VHERD_JENKINS_CREDENTIALS',
                             os.path.expanduser('~/Github/platform/AI/credentials/v-herd-login.json'))
LOCAL_PORT = os.environ.get('VHERD_LOCAL_PORT', '8080')
# Martin removes projects that have not been built for a year.
STALE_DAYS = 300
# Jenkins polls every 5 minutes; a push older than this that is still not built means polling is stuck.
POLL_GRACE_MINUTES = 12
COMMERCIAL = ('vaadin-pdf-viewer', 'vaadin-charts', 'vaadin-spreadsheet', 'vaadin-crud', 'vaadin-grid-pro',
              'vaadin-board', 'vaadin-rich-text-editor', 'vaadin-cookie-consent', 'vaadin-classic-components',
              'kubernetes-kit', 'sso-kit', 'control-center', 'observability-kit', 'swing-kit', 'appsec-kit',
              'collaboration-engine')


# Helpers

def run(*cmd, cwd=None):
    try:
        done = subprocess.run(cmd, cwd=cwd, capture_output=True, text=True)
    except FileNotFoundError:
        return 127, ''
    return done.returncode, done.stdout.strip()


def root():
    if os.environ.get('VHERD_CONTEXT'):
        return os.path.abspath(os.environ['VHERD_CONTEXT'])
    code, out = run('git', 'rev-parse', '--show-toplevel')
    return out if code == 0 else os.getcwd()


def read(path):
    try:
        with open(path, encoding='utf-8') as f:
            return f.read()
    except OSError:
        return ''


def build_file(project):
    for name in ('pom.xml', 'build.gradle', 'build.gradle.kts'):
        if os.path.exists(os.path.join(project, name)):
            return name, read(os.path.join(project, name))
    return None, ''


def sources(project, pattern):
    """Whether any Java or Kotlin source under src/main matches the pattern."""
    regex = re.compile(pattern)
    for base, _, files in os.walk(os.path.join(project, 'src', 'main')):
        for name in files:
            if name.endswith(('.java', '.kt')) and regex.search(read(os.path.join(base, name))):
                return True
    return False


def properties(project):
    text = ''
    resources = os.path.join(project, 'src', 'main', 'resources')
    if os.path.isdir(resources):
        for name in sorted(os.listdir(resources)):
            if re.match(r'application.*\.(properties|ya?ml)$', name):
                text += read(os.path.join(resources, name)) + '\n'
    return text


def load(project):
    path = os.path.join(project, 'vherd.conf')
    if not os.path.exists(path):
        return None
    conf = configparser.ConfigParser(interpolation=None)
    conf.optionxform = str
    conf.read(path, encoding='utf-8')
    p = conf['project']
    return {
        'id': p.get('id'), 'description': p.get('description', ''), 'webpage': p.get('webpage', ''),
        'git': p.get('git', ''), 'branch': p.get('branch', 'main'),
        'build_memory': p.getint('build.memory', 2048), 'runtime_memory': p.getint('runtime.memory', 512),
        'heap_percent': p.getint('heap.percent', 75), 'dockerfile': p.get('dockerfile', 'Dockerfile'),
        'proxy_timeout': p.getint('proxy.timeout', 60), 'max_body': p.getint('max.body', 1),
        'services': p.get('services', ''),
        'args': dict(conf['build-args']) if conf.has_section('build-args') else {},
        'env': dict(conf['env']) if conf.has_section('env') else {},
    }


def resolve(source):
    if source.startswith('literal:'):
        return source[len('literal:'):]
    if source.startswith('env:'):
        name = source[len('env:'):]
        if not os.environ.get(name):
            sys.exit(f'Environment variable {name} is not set')
        return os.environ[name]
    if source.startswith('file:'):
        return read(os.path.expanduser(source[len('file:'):])).splitlines()[0].strip()
    if source == 'prokey':
        return json.loads(read(os.path.expanduser('~/.vaadin/proKey')))['proKey']
    if source == 'offlinekey':
        return read(os.path.expanduser('~/.vaadin/offlineKey')).strip()
    sys.exit(f"Unknown source '{source}'")


def secret(source):
    return not source.startswith('literal:')


def jenkins(path):
    """GET a Jenkins path with the shared read-only account. None when the job does not exist."""
    creds = json.loads(read(CREDENTIALS) or 'null')
    if not creds:
        raise RuntimeError(f'no Jenkins credentials at {CREDENTIALS}')
    request = urllib.request.Request(JENKINS + path)
    token = base64.b64encode(f"{creds['login']}:{creds['password']}".encode()).decode()
    request.add_header('Authorization', 'Basic ' + token)
    try:
        with urllib.request.urlopen(request, timeout=20) as response:
            return response.read().decode('utf-8', 'replace')
    except urllib.error.HTTPError as e:
        if e.code == 404:
            return None
        raise


def mask(console):
    # The build step runs with sh -x, so every build arg value is printed.
    return re.sub(r"(--build-arg [A-Za-z0-9_.-]+=)[^ ']+", r'\1<masked>', console)


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def http_status(url):
    opener = urllib.request.build_opener(NoRedirect)
    try:
        with opener.open(url, timeout=20) as response:
            return response.status
    except urllib.error.HTTPError as e:
        return e.code
    except OSError:
        return 0


def normalise_git(url):
    url = url.strip().removesuffix('.git')
    m = re.match(r'(?:git@|ssh://git@)([^:/]+)[:/](.+)', url)
    if m:
        return f'{m.group(1)}/{m.group(2)}'.lower()
    return re.sub(r'^https?://', '', url).lower()


def deployments():
    """Every v-herd project: id, git URL, branch, description and last build time, in one request."""
    data = json.loads(jenkins('/api/json?tree=jobs[name,description,lastBuild[timestamp,'
                              'actions[remoteUrls,lastBuiltRevision[branch[name]]]]]') or '{"jobs": []}')
    found = []
    for job in data['jobs']:
        actions = [a for a in (job.get('lastBuild') or {}).get('actions', []) if a]
        urls = [u for a in actions for u in a.get('remoteUrls', [])]
        branches = [b['name'].removeprefix('refs/remotes/origin/') for a in actions if a.get('lastBuiltRevision')
                    for b in a['lastBuiltRevision'].get('branch', [])]
        # Shepherd appends the web page to the description it gives Jenkins.
        description = re.sub(r'\.?\s*Web page:.*$', '', job.get('description') or '', flags=re.S).strip()
        found.append({'id': job['name'], 'git': urls[0] if urls else '', 'branch': branches[0] if branches else '',
                      'description': description})
    return found


def deployed_as(git):
    """The v-herd projects built from this repository."""
    try:
        return [d for d in deployments() if d['git'] and normalise_git(d['git']) == normalise_git(git)]
    except Exception:
        return []


# init

def init(project):
    name, text = build_file(project)
    if 'com.vaadin' not in text:
        sys.exit('Not a Vaadin app: no com.vaadin dependency in pom.xml or build.gradle. Run from the app.')
    if os.path.exists(os.path.join(project, 'vherd.conf')):
        print('vherd.conf already exists: run the doctor instead.')
        return
    code, remote = run('git', 'remote', 'get-url', 'origin', cwd=project)
    if code != 0:
        sys.exit('No git remote "origin": v-herd builds from git, push the app somewhere first.')
    _, branch = run('git', 'branch', '--show-current', cwd=project)
    m = re.search(r'github\.com[:/]([^/]+)/([^/]+?)(?:\.git)?$', remote)
    repo = m.group(2) if m else os.path.basename(remote).removesuffix('.git')
    git = f'https://github.com/{m.group(1)}/{m.group(2)}' if m else remote
    private = False
    if m:
        code, visibility = run('gh', 'repo', 'view', f'{m.group(1)}/{m.group(2)}', '--json', 'visibility', '-q',
                               '.visibility')
        private = code == 0 and visibility != 'PUBLIC'
        if private:
            git = f'git@github.com:{m.group(1)}/{m.group(2)}.git'
    project_id = re.sub(r'[^a-z0-9-]+', '-', repo.lower()).strip('-')
    description = (re.search(r'<description>\s*(.+?)\s*</description>', text) or
                   re.search(r'<name>\s*(.+?)\s*</name>', text.split('<dependencies>')[0]))
    description = description.group(1) if description else repo
    # Already on v-herd: adopt its id, branch and git URL instead of inventing new ones.
    existing = deployed_as(git)
    same_branch = [d for d in existing if d['branch'] == branch]
    adopted = (same_branch or existing or [None])[0]
    if adopted:
        project_id, git, branch = adopted['id'], adopted['git'], adopted['branch'] or branch
        description = adopted['description'] or description
    java = re.search(r'<(?:java\.version|maven\.compiler\.release)>(\d+)<', text)
    java = java.group(1) if java else '21'
    push = sources(project, r'@Push\b')
    uploads = sources(project, r'\bUpload(Handler|Button)?\b')
    commercial = 'artifactId>vaadin<' in text or any(c in text for c in COMMERCIAL)
    production_profile = re.search(r'<id>\s*production\s*</id>', text) is not None
    placeholders = sorted(set(re.findall(r'\$\{([A-Z][A-Z0-9_]*)\}', properties(project))))

    args = {}
    if commercial:
        if os.path.exists(os.path.expanduser('~/.vaadin/proKey')):
            args['proKey'] = 'prokey'
        elif os.path.exists(os.path.expanduser('~/.vaadin/offlineKey')):
            args['offlinekey'] = 'offlinekey'
    if production_profile:
        args['mavenprofiles'] = 'literal:production'
    env = {name: f'env:{name}' for name in placeholders}

    lines = ['# The v-herd deployment of this app, read by vherd.py. Commit it: it names where secrets come',
             '# from, never their values. Sources: literal:VALUE env:NAME file:PATH prokey offlinekey.',
             '', '[project]', f'id = {project_id}',
             f'description = {description}', 'webpage =', f'git = {git}',
             f'branch = {branch or "main"}', 'build.memory = 2048', 'runtime.memory = 512', 'heap.percent = 75',
             'dockerfile = Dockerfile', f'proxy.timeout = {360 if push else 60}', f'max.body = {10 if uploads else 1}',
             'services =', '', '[build-args]'] + [f'{k} = {v}' for k, v in args.items()] + \
            ['', '[env]'] + [f'{k} = {v}' for k, v in env.items()] + ['']
    with open(os.path.join(project, 'vherd.conf'), 'w', encoding='utf-8') as f:
        f.write('\n'.join(lines))
    written = ['vherd.conf']
    if not os.path.exists(os.path.join(project, 'Dockerfile')):
        template = read(SKILL_DOCKERFILE).replace(':21-jdk', f':{java}-jdk').replace(':21-jre', f':{java}-jre')
        with open(os.path.join(project, 'Dockerfile'), 'w', encoding='utf-8') as f:
            f.write(template)
        written.append('Dockerfile')
    if os.path.abspath(__file__) != os.path.join(project, 'vherd.py'):
        shutil.copyfile(os.path.abspath(__file__), os.path.join(project, 'vherd.py'))
        written.append('vherd.py')
    print('Wrote ' + ', '.join(written) + f' for https://v-herd.eu/{project_id}' +
          (' (adopted: already deployed from this repository)' if adopted else ''))
    if len(existing) > 1:
        print('  also deployed from this repository: ' + ', '.join(f'{d["id"]} ({d["branch"]})' for d in existing
                                                                  if d is not adopted))
    if adopted:
        print('Decide: runtime memory, env vars and timeouts are only in the admin form: copy them into '
              'vherd.conf from ' + f'{ADMIN}/project/edit/{project_id}')
    print(f'  git {git} branch {branch}{" (private: needs Martin, see SKILL.md)" if private else ""}')
    print(f'  @Push {"yes" if push else "no"}, uploads {"yes" if uploads else "no"}, '
          f'commercial components {"yes" if commercial else "no"}, java {java}')
    if placeholders:
        print('Decide: these ${VARS} in application properties became env vars read from the shell at '
              'build time: ' + ', '.join(placeholders))
    if commercial and not args.get('proKey') and not args.get('offlinekey'):
        print('Decide: commercial components but no ~/.vaadin/proKey or offlineKey found')


# doctor

def doctor(project):
    # (level, text): 'error' blocks, 'warn' is the app's to fix, 'drift' is v-herd's to change, 'info'
    found = []

    def note(level, text):
        found.append((level, text))

    name, text = build_file(project)
    if 'com.vaadin' not in text:
        return report(found, 'NOT_A_VAADIN_APP', 'Run the skill from the root of a Vaadin app.')
    conf = load(project)
    if conf is None:
        _, remote = run('git', 'remote', 'get-url', 'origin', cwd=project)
        for d in deployed_as(remote) if remote else []:
            note('info', f'already on v-herd as {d["id"]}, branch {d["branch"]}: {PUBLIC}/{d["id"]}/')
        adopt = ' It keeps the existing Dockerfile.' if os.path.exists(os.path.join(project, 'Dockerfile')) else ''
        return report(found, 'NOT_CONFIGURED', f'python3 {SKILL_SCRIPT} init, then run the doctor again.{adopt}')
    pid = conf['id']

    # The skill's way, against the app's
    mine = os.path.join(project, 'vherd.py')
    if not os.path.exists(mine):
        note('warn', f'vherd.py is not in the app: copy {SKILL_SCRIPT}')
    elif os.path.exists(SKILL_SCRIPT) and read(mine) != read(SKILL_SCRIPT):
        note('warn', f'vherd.py differs from the skill\'s: copy {SKILL_SCRIPT} over it')
    dockerfile = read(os.path.join(project, conf['dockerfile']))
    if not dockerfile:
        note('error', f'No {conf["dockerfile"]}: start from {SKILL_DOCKERFILE}')
    else:
        for arg in conf['args']:
            if not re.search(rf'^\s*ARG\s+{re.escape(arg)}\b', dockerfile, re.M):
                note('error', f'build arg {arg} has no "ARG {arg}" in {conf["dockerfile"]}: it does nothing')
        if '--mount=type=secret' in dockerfile and not re.search(r'^\s*ARG\s+(proKey|offlinekey)', dockerfile, re.M):
            note('error', 'the Dockerfile reads the licence from a build secret, which v-herd cannot mount')
        heap = re.search(r'MaxRAMPercentage=(\d+)', dockerfile)
        if not heap:
            note('warn', f'no -XX:MaxRAMPercentage: the heap gets 25 % of {conf["runtime_memory"]} MB. '
                         f'Add ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage={conf["heap_percent"]}"')
        elif int(heap.group(1)) != conf['heap_percent']:
            note('warn', f'the Dockerfile gives the heap {heap.group(1)} %, vherd.conf says {conf["heap_percent"]} %')
        if re.search(r'eclipse-temurin:\d+-jdk(?!-alpine)', dockerfile) and 'libatomic' not in dockerfile:
            note('warn', 'no libatomic1 in the build stage: the Node.js of Vaadin 25.4 needs it on eclipse-temurin')
        java = re.search(r'<(?:java\.version|maven\.compiler\.release)>(\d+)<', text)
        image = re.search(r'eclipse-temurin:(\d+)', dockerfile)
        if java and image and java.group(1) != image.group(1):
            note('error', f'Java {java.group(1)} in the build, eclipse-temurin:{image.group(1)} in the Dockerfile')
    props = properties(project)
    if re.search(r'^\s*server\.servlet\.context-path\s*[=:]', props, re.M):
        note('error', 'server.servlet.context-path is set: v-herd strips the /<id> prefix, the app must run at /')
    port = re.search(r'^\s*server\.port\s*[=:]\s*(\S+)', props, re.M)
    if port and '8080' not in port.group(1):
        note('error', f'server.port is {port.group(1)}: v-herd only routes to 8080')
    if sources(project, r'AuthenticationContext|VaadinSecurityConfigurer|VaadinWebSecurity') and \
            not sources(project, r'logoutSuccessHandler|logoutSuccessUrl|setLogoutSuccessUrl'):
        note('warn', 'Spring Security logout goes to https://v-herd.eu/: add a logout success handler '
                     'that sends the page to "." (vaadin/flow#27490)')
    if sources(project, r'@Push\b') and conf['proxy_timeout'] < 300:
        note('warn', f'@Push with proxy.timeout {conf["proxy_timeout"]}: the websocket drops; use 360')

    # Git: what v-herd can see
    branch = conf['branch']
    code, heads = run('git', 'ls-remote', '--heads', 'origin', branch, cwd=project)
    branch_exists = code == 0 and bool(heads)
    origin_head = heads.split()[0] if branch_exists else ''
    if not branch_exists:
        note('error', f'branch {branch} is not on origin')
    else:
        run('git', 'fetch', '-q', 'origin', branch, cwd=project)
        for f in (conf['dockerfile'], 'vherd.conf', 'vherd.py'):
            if run('git', 'cat-file', '-e', f'origin/{branch}:{f}', cwd=project)[0] != 0:
                note('warn' if f != conf['dockerfile'] else 'error', f'{f} is not on origin/{branch}: commit and push it')
        _, dirty = run('git', 'status', '--porcelain', '--untracked-files=no', '--', conf['dockerfile'], 'vherd.conf',
                       'vherd.py', cwd=project)
        if dirty:
            note('warn', 'uncommitted changes in ' + ', '.join(l.split(maxsplit=1)[1] for l in dirty.splitlines()))
    _, current = run('git', 'branch', '--show-current', cwd=project)
    ahead = 0
    if current == branch and branch_exists:
        _, count = run('git', 'rev-list', '--count', f'origin/{branch}..HEAD', cwd=project)
        ahead = int(count or 0)
    code, archived = run('gh', 'repo', 'view', '--json', 'isArchived', '-q', '.isArchived', cwd=project)
    if archived == 'true':
        note('error', 'the repository is archived')

    # v-herd: Jenkins and the public URL
    try:
        job = jenkins(f'/job/{pid}/api/json?tree=lastBuild[number,result,building,timestamp,duration,'
                      f'actions[lastBuiltRevision[SHA1]]]')
    except Exception as e:
        note('warn', f'Jenkins not readable ({e}): judging from the public URL only')
        job = 'unknown'
    status = http_status(f'{PUBLIC}/{pid}/')
    if job is None:
        for d in deployed_as(conf['git']):
            note('warn', f'this repository is on v-herd as {d["id"]}, branch {d["branch"]}, not as {pid}')
        blocking = [t for level, t in found if level == 'error']
        if not branch_exists or archived == 'true':
            return report(found, 'NOT_DEPLOYED', 'Nothing to deploy from: fix the repository first.')
        if blocking:
            return report(found, 'NOT_READY', 'Fix the errors, push, then deploy.')
        return report(found, 'NOT_DEPLOYED',
                      f'Deploy: python3 vherd.py check, then create the project in {ADMIN} (SKILL.md, step 5).')
    if job == 'unknown':
        state = 'UP' if status in (200, 302) else 'DOWN'
        return report(found, state, f'{PUBLIC}/{pid}/ answers {status}.')

    last = json.loads(job).get('lastBuild') or {}
    built = next((a['lastBuiltRevision']['SHA1'] for a in last.get('actions', []) if a and 'lastBuiltRevision' in a), '')
    when = datetime.datetime.fromtimestamp(last.get('timestamp', 0) / 1000, datetime.timezone.utc)
    age = datetime.datetime.now(datetime.timezone.utc) - when
    state_text = 'BUILDING' if last.get('building') else last.get('result')
    note('info', f'last build #{last.get("number")} {state_text} {when:%Y-%m-%d %H:%M} UTC, '
                 f'{round(last.get("duration", 0) / 1000)} s, commit {built[:7]}; {PUBLIC}/{pid}/ answers {status}')
    console = jenkins(f'/job/{pid}/lastBuild/consoleText') or ''

    # What v-herd was told, against vherd.conf
    drift, recreate = [], []
    fetched = re.search(r'git fetch [^\n]*? -- (\S+)', console)
    if fetched and normalise_git(fetched.group(1)) != normalise_git(conf['git']):
        recreate.append(f'git URL is {fetched.group(1)} on v-herd, {conf["git"]} in vherd.conf')
    built_branch = re.search(r'Checking out Revision \w+ \(refs/remotes/origin/([^)\s]+)\)', console)
    if built_branch and built_branch.group(1) != branch:
        drift.append(f'branch {built_branch.group(1)} on v-herd, {branch} in vherd.conf')
    memory = re.search(r'export BUILD_MEMORY=(\d+)m', console)
    if memory and int(memory.group(1)) != conf['build_memory']:
        drift.append(f'build memory {memory.group(1)} MB on v-herd, {conf["build_memory"]} in vherd.conf')
    passed = set(re.findall(r'--build-arg ([A-Za-z0-9_.-]+)=', console))
    if 'BUILD_ARGS' in console:
        for arg in sorted(passed - set(conf['args'])):
            declared = re.search(rf'^\s*ARG\s+{re.escape(arg)}\b', dockerfile, re.M)
            drift.append(f'build arg {arg} is passed by v-herd but not in vherd.conf' +
                         ('' if declared else f': the Dockerfile has no ARG {arg}, remove it from the form'))
        for arg in sorted(set(conf['args']) - passed):
            drift.append(f'build arg {arg} is in vherd.conf but v-herd does not pass it: add it to the form')
    dockerfile_set = re.search(r'export DOCKERFILE=(\S+)', console)
    if (dockerfile_set.group(1) if dockerfile_set else 'Dockerfile') != conf['dockerfile']:
        drift.append(f'Dockerfile {dockerfile_set.group(1) if dockerfile_set else "Dockerfile"} on v-herd, '
                     f'{conf["dockerfile"]} in vherd.conf')
    for d in drift:
        note('drift', d)
    for r in recreate:
        note('error', r)
    note('info', 'not visible from Jenkins: runtime memory, env vars, timeouts. Compare them in the admin '
                 'edit form when changing anything')

    if archived == 'true' or not branch_exists:
        return report(found, 'SHOULD_DELETE', f'Delete it in {ADMIN}/project/overview/{pid} (Delete Project), '
                                              'after the person confirms: nothing can build it any more.')
    if age.days > STALE_DAYS and not (origin_head and origin_head != built):
        return report(found, 'STALE', f'Not built for {age.days} days: Martin removes such projects. Delete it, '
                                      'or push a commit if it should stay.')
    if recreate:
        return report(found, 'RECREATE', 'The git URL cannot be edited: delete the project and create it again.')
    if last.get('building'):
        return report(found, 'BUILDING', 'Wait, then run the doctor again.')
    if last.get('result') != 'SUCCESS':
        print(mask('\n'.join(console.splitlines()[-30:])))
        return report(found, 'BUILD_FAILED', f'Fix what the console above shows, reproduce with python3 vherd.py '
                                             f'check, push. Full log: {JENKINS}/job/{pid}/lastBuild/console')
    if drift:
        return report(found, 'REAPPLY', f'Update the admin form to vherd.conf and Save & Apply: '
                                        f'{ADMIN}/project/edit/{pid}')
    if origin_head and built and origin_head != built:
        _, pushed = run('git', 'log', '-1', '--format=%ct', origin_head, cwd=project)
        minutes = (time.time() - int(pushed or time.time())) / 60
        if minutes < POLL_GRACE_MINUTES:
            return report(found, 'PENDING_BUILD', f'origin/{branch} is ahead of the deployed commit: v-herd '
                                                  f'polls every 5 minutes, wait and run the doctor again.')
        return report(found, 'STUCK', f'origin/{branch} is {round(minutes)} minutes ahead and still not built: '
                                      'Jenkins polling may be stuck, ask Martin on #v-herd.')
    if ahead:
        return report(found, 'NEEDS_PUSH', f'{ahead} local commits on {branch} are not pushed: push to redeploy.')
    finished = when + datetime.timedelta(milliseconds=last.get('duration', 0))
    since = datetime.datetime.now(datetime.timezone.utc) - finished
    if status in (0, 502, 503) and since < datetime.timedelta(minutes=5):
        return report(found, 'STARTING', 'The new container is starting after the build: run the doctor again '
                                         'in a minute.')
    if status not in (200, 302):
        return report(found, 'DOWN', f'Built but {PUBLIC}/{pid}/ answers {status}: read Runtime Logs in '
                                     f'{ADMIN}/project/overview/{pid}, restart only with the person\'s yes.')
    if any(level != 'info' for level, _ in found):
        return report(found, 'UP_NEEDS_FIXES', 'Deployed and up to date; fix the warnings above and push.')
    return report(found, 'UP_TO_DATE', 'Nothing to do.')


def report(found, state, next_step):
    marks = {'error': 'x', 'warn': '!', 'drift': '!', 'info': '-'}
    for level, text in found:
        print(f'{marks[level]} {text}')
    print(f'STATE: {state}')
    # The app's own files come first: the admin and the build read them from git.
    files = [t for level, t in found if level in ('error', 'warn') and
             not t.startswith(('Jenkins not readable', 'this repository is on v-herd'))]
    if files and state in ('REAPPLY', 'UP_NEEDS_FIXES', 'PENDING_BUILD', 'NEEDS_PUSH', 'DOWN', 'BUILD_FAILED'):
        print('NEXT: 1. fix the ! and x lines in the app, commit and push')
        print(f'      2. {next_step}' if state != 'UP_NEEDS_FIXES' else '      2. run the doctor again after the build')
    else:
        print(f'NEXT: {next_step}')
    return 0


# form, status, build, run, check

def form(project, conf):
    print(f'v-herd admin: {ADMIN} (Google login, @vaadin.com)\n')
    rows = [('Project ID', f'{conf["id"]}  -> {PUBLIC}/{conf["id"]}'), ('Description', conf['description']),
            ('WebPage', conf['webpage']), ('GIT Repository URL', f'{conf["git"]}  (cannot be changed later)'),
            ('GIT Repository branch', conf['branch']), ('Build memory MB', conf['build_memory']),
            ('Dockerfile', '' if conf['dockerfile'] == 'Dockerfile' else conf['dockerfile']),
            ('Runtime memory MB', conf['runtime_memory']), ('Max request body size MB', conf['max_body']),
            ('Proxy Read Timeout s', conf['proxy_timeout']), ('Additional services', conf['services'] or 'none')]
    for label, value in rows:
        print(f'{label:.<28} {value}')
    for title, entries in (('Build args', conf['args']), ('Runtime env vars', conf['env'])):
        print(f'{title}:')
        for k, v in entries.items():
            print(f'  {k} = ' + (f'<secret: the person types it, from {v}>' if secret(v) else v[len('literal:'):]))


def status(project, conf):
    pid = conf['id']
    job = jenkins(f'/job/{pid}/api/json?tree=lastBuild[number,result,building,timestamp,duration]')
    if job is None:
        print(f'No v-herd project {pid}.')
    else:
        last = json.loads(job)['lastBuild']
        when = datetime.datetime.fromtimestamp(last['timestamp'] / 1000, datetime.timezone.utc)
        print(f'#{last["number"]} {"BUILDING" if last["building"] else last["result"]} {when:%Y-%m-%d %H:%M} UTC '
              f'{round(last["duration"] / 1000)} s  {JENKINS}/job/{pid}/lastBuild/console')
        print(mask('\n'.join((jenkins(f'/job/{pid}/lastBuild/consoleText') or '').splitlines()[-25:])))
    print(f'{PUBLIC}/{pid}/ answers {http_status(f"{PUBLIC}/{pid}/")}')


def docker_build(project, conf):
    # Only the names go on the command line: docker reads the values from its environment, so they
    # never show in a traceback or in ps.
    args = []
    for k in conf['args']:
        args += ['--build-arg', k]
    print(f'docker build -f {conf["dockerfile"]} -m {conf["build_memory"]}m with {len(conf["args"])} build args')
    if subprocess.run(['docker', 'build', '-f', os.path.join(project, conf['dockerfile']), '-m',
                       f'{conf["build_memory"]}m', *args, '-t', f'vherd-local/{conf["id"]}', project],
                      env=secret_env(conf['args'])).returncode:
        sys.exit('docker build failed')


def secret_env(values):
    return {**os.environ, **{k: resolve(v) for k, v in values.items()}}


def docker_run_args(conf):
    env = []
    for k in conf['env']:
        env += ['-e', k]
    memory = f'{conf["runtime_memory"]}m'
    return ['-p', f'{LOCAL_PORT}:8080', '-m', memory, '--memory-swap', memory, *env]


def check(project, conf):
    docker_build(project, conf)
    name = f'vherd-check-{conf["id"]}'
    subprocess.run(['docker', 'rm', '-f', name], capture_output=True)
    started = subprocess.run(['docker', 'run', '-d', '--name', name, *docker_run_args(conf), f'vherd-local/{conf["id"]}'],
                             env=secret_env(conf['env']), capture_output=True, text=True)
    if started.returncode:
        subprocess.run(['docker', 'rm', '-f', name], capture_output=True)
        sys.exit(f'docker run failed (port {LOCAL_PORT} busy? set VHERD_LOCAL_PORT): {started.stderr.strip()}')
    try:
        for _ in range(90):
            code = http_status(f'http://localhost:{LOCAL_PORT}/')
            if code in (200, 302):
                usage = run('docker', 'stats', '--no-stream', '--format', '{{.MemUsage}}', name)[1]
                print(f'OK: http://localhost:{LOCAL_PORT}/ answers {code}, memory {usage}')
                return 0
            if run('docker', 'inspect', '-f', '{{.State.Running}}', name)[1] != 'true':
                print('FAILED: the container stopped, OOMKilled=' +
                      run('docker', 'inspect', '-f', '{{.State.OOMKilled}}', name)[1])
                print(subprocess.run(['docker', 'logs', '--tail', '40', name], capture_output=True, text=True).stderr)
                return 1
            time.sleep(2)
        print(f'FAILED: no answer on :{LOCAL_PORT} after 3 minutes')
        return 1
    finally:
        subprocess.run(['docker', 'rm', '-f', name], capture_output=True)


def main():
    command = sys.argv[1] if len(sys.argv) > 1 else 'doctor'
    project = root()
    if command == 'doctor':
        return doctor(project)
    if command == 'init':
        return init(project)
    conf = load(project)
    if conf is None:
        sys.exit(f'No vherd.conf: run python3 {SKILL_SCRIPT} init')
    if command == 'form':
        return form(project, conf)
    if command == 'status':
        return status(project, conf)
    if command == 'build':
        return docker_build(project, conf)
    if command == 'run':
        print(f'http://localhost:{LOCAL_PORT}/ under a {conf["runtime_memory"]} MB limit')
        return subprocess.run(['docker', 'run', '--rm', *docker_run_args(conf), f'vherd-local/{conf["id"]}'],
                              env=secret_env(conf['env'])).returncode
    if command == 'check':
        return check(project, conf)
    print(__doc__)
    return 2


if __name__ == '__main__':
    sys.exit(main())
