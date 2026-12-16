/*
 * Back closes the topmost overlay, and details do not pile up in history.
 * The client half of base/ui/BackClosable.java and base/ui/Details.java.
 *
 * Overlays. Every overlay the server registers adds one history entry at the
 * same URL, marked with its level in the entry's state. The entry is pushed
 * through the router, with the same `vaadin-navigate` event the server's own
 * navigations use, so React Router knows its index. That matters: the router
 * listens to popstate on the window before anything loaded later can, because
 * listeners on the window run in the order they were added, capture or not,
 * so nothing here can stop a popstate before the router sees it. An entry the
 * router did not push has the index of the entry under it, and a back over it
 * is a zero delta, which React Router answers by reloading the page.
 *
 * So the router does its own thing with every traversal, and at the same URL
 * that is cheap: Flow skips the server. Once the traversals settle, the entry
 * we are on is compared with the overlays that are open:
 *
 * 1. Below the topmost: the person pressed back. The server is told which
 *    level is left, through an event on the topmost overlay's own element
 *    (the UI element is inert while a modal dialog is open, so an event there
 *    would be dropped), and it closes the rest.
 * 2. Above what is open: the entry of an overlay that is already closed, left
 *    behind by a navigation, a reload or a forward. Straight back over it.
 *
 * An overlay closed from the screen goes back over its own entry, unless a
 * navigation is under way, in which case the entry is left to rule 2. A link
 * followed with an overlay's entry on top waits until history is back below
 * the overlays, so the link's entry takes their place. A navigation the server
 * starts, from a button in a dialog for instance, cannot be held like that and
 * still leaves the entry to rule 2.
 *
 * Close watchers. On Android the system back button and gesture are a close
 * request before they are a navigation: a CloseWatcher takes them, and the
 * browser does not slide the page away as it does over a history entry, then
 * slide it back and close the overlay, which reads as the overlay coming back.
 * So on Android, where the browser has CloseWatcher, an overlay gets a watcher
 * instead of an entry. Everywhere else the browser's back button is a
 * navigation and never a close request, so the entries stay.
 *
 * Back between views on Android. While there is an entry to go back to and
 * no overlay is open, one more close watcher stands under the overlays' ones,
 * and its close goes back through history.back(): a traversal the page starts
 * is not one the browser animates, so the page does not slide away on the
 * gesture. Chrome limits how many watchers a page makes without a tap in
 * between, so a second back with no tap since may still be the browser's own.
 * On the first entry back leaves, as it should in a browser tab. In the
 * installed application it asks first: one back shows a notice, and a second
 * one within three seconds leaves. The notice's words come from the server, in
 * window.Vaadin.bakeryBackTexts, set by BackClosable.
 *
 * Back between views. A back gesture the browser animates itself, Chrome on
 * Android, slides a picture of the previous view in, then shows the live page
 * again, which still has the view being left until the server has rendered
 * the previous one: that view flashes back for the length of a round trip.
 * When the browser says it animated the traversal, the view is hidden from
 * then until the router has rendered the new one, so it is not seen again.
 *
 * Scroll. A view scrolls inside its own container, not the document, and a
 * view the server renders again starts at the top, while the browser's picture
 * of it, and the person's memory, is where they left it. So every container
 * that scrolls is remembered against the history entry it scrolled in, and
 * put back when a traversal returns to that entry, before the view is shown.
 *
 * Details. Every entry remembers the URL it was pushed from. Closing a detail
 * goes back when that URL is the master's, and replaces the entry otherwise.
 *
 * Loaded through Page.addJavaScript by the first overlay of a UI, or by the
 * shell, rather than as a @JsModule of one view: the kitchen and the counter
 * order screen are routes outside the shell and have overlays too, and a page
 * that needs it gets it whichever route it started on.
 */
(function () {
  if (window.Vaadin && window.Vaadin.bakeryBack) {
    return;
  }
  window.Vaadin = window.Vaadin || {};

  const MARK = 'bakeryOverlay';
  const FROM = 'bakeryFrom';
  const OURS = '__bakeryBack';
  const SETTLE_MS = 120;
  const nativePush = history.pushState.bind(history);
  const nativeReplace = history.replaceState.bind(history);

  /** The live overlays, bottom first: the element the server listens on. */
  let overlays = [];
  /** On Android, one close watcher per overlay instead of a history entry. */
  const WATCH = 'CloseWatcher' in window
      && ((navigator.userAgentData && navigator.userAgentData.platform === 'Android')
          || /Android/i.test(navigator.userAgent));
  let watchers = [];
  /** A traversal of ours is in flight. */
  let busy = false;
  /** Work that waits until the history is still. */
  let queue = [];
  /** A navigation somebody else started has not finished yet. */
  let navigating = false;
  let navigatingTimer = null;
  let settleTimer = null;
  /** The router index where history was last still, to tell back from forward. */
  let stillIdx = indexOf(history.state);
  /** A stale entry is being skipped forward, once, before giving up and going back. */
  let skippingForward = false;

  function indexOf(state) {
    return (state && typeof state.idx === 'number') ? state.idx : null;
  }

  function markOf(state) {
    if (!state) {
      return 0;
    }
    const usr = state.usr;
    if (usr && typeof usr[MARK] === 'number') {
      return usr[MARK];
    }
    return typeof state[MARK] === 'number' ? state[MARK] : 0;
  }

  function pathOf(url) {
    if (!url) {
      return null;
    }
    return new URL(url, document.baseURI).pathname.replace(/\/+$/, '');
  }

  function copy(state) {
    return (state && typeof state === 'object') ? Object.assign({}, state) : {};
  }

  // Every push remembers where it came from, and a replace keeps what the
  // entry it replaces remembered. The router's own calls come through here.
  history.pushState = function (state, title, url) {
    const next = copy(state);
    next[FROM] = location.href;
    nativePush(next, title, url);
    stillIdx = indexOf(next);
  };
  history.replaceState = function (state, title, url) {
    const next = copy(state);
    if (!(FROM in next) && history.state && history.state[FROM]) {
      next[FROM] = history.state[FROM];
    }
    nativeReplace(next, title, url);
    stillIdx = indexOf(next);
  };

  // A reload with an overlay open: the overlay is gone, so is our mark here.
  // The entries under this one still carry theirs, and rule 2 skips them.
  if (markOf(history.state) > 0) {
    const state = copy(history.state);
    if (state.usr) {
      state.usr = Object.assign({}, state.usr);
      delete state.usr[MARK];
    }
    delete state[MARK];
    nativeReplace(state, '', location.href);
  }

  function run() {
    while (!busy && !navigating && queue.length > 0) {
      queue.shift()();
    }
  }

  function later(work) {
    queue.push(work);
    run();
  }

  /** Starts a traversal of ours; the queue waits until history is still. */
  function traverse(delta) {
    busy = true;
    history.go(delta);
    // A traversal that goes nowhere fires no popstate: do not wait for ever.
    clearTimeout(settleTimer);
    settleTimer = setTimeout(settled, SETTLE_MS * 4);
  }

  function navigate(url, replace, state) {
    const event = new CustomEvent('vaadin-navigate', {
      detail: { state: state || null, url, replace, callback: false }
    });
    event[OURS] = true;
    window.dispatchEvent(event);
  }

  /** On Android, the watcher that turns a back between views into history.back(). */
  let navWatcher = null;
  const STANDALONE = matchMedia('(display-mode: standalone)').matches;
  /** The notice is showing, and the next back is let through to leave. */
  let leaving = false;
  const EXIT_MS = 3000;

  function noticeLeaving() {
    const texts = window.Vaadin.bakeryBackTexts || {};
    if (!texts.exit) {
      return;
    }
    const notice = document.createElement('vaadin-notification');
    notice.renderer = (root) => {
      root.textContent = texts.exit;
    };
    notice.duration = EXIT_MS;
    notice.position = 'bottom-center';
    notice.addEventListener('closed', () => notice.remove());
    document.body.append(notice);
    notice.opened = true;
  }

  function watchNavigation() {
    if (!WATCH || !window.navigation) {
      return;
    }
    const wanted = overlays.length === 0 && (window.navigation.canGoBack || (STANDALONE && !leaving));
    if (!wanted && navWatcher) {
      navWatcher.destroy();
      navWatcher = null;
    } else if (wanted && !navWatcher) {
      const watcher = new CloseWatcher();
      watcher.onclose = () => {
        if (navWatcher !== watcher) {
          return;
        }
        navWatcher = null;
        if (window.navigation.canGoBack) {
          history.back();
          return;
        }
        // The first entry of the installed application: ask, and let the
        // next back through for a while.
        leaving = true;
        noticeLeaving();
        setTimeout(() => {
          leaving = false;
          watchNavigation();
        }, EXIT_MS);
      };
      navWatcher = watcher;
    }
  }

  /** Drops the watchers from this level up, so none outlives its overlay. */
  function unwatch(level) {
    const gone = watchers.slice(level);
    watchers = watchers.slice(0, level);
    gone.forEach((watcher) => watcher && watcher.destroy());
  }

  /** Tells the server which level is left, on the topmost overlay's element. */
  function notify(level) {
    const target = overlays[overlays.length - 1];
    overlays = overlays.slice(0, level);
    if (target && target.isConnected) {
      target.dispatchEvent(new CustomEvent('bakery-overlay-back', { detail: { level } }));
    }
  }

  /** History is still: what entry are we on, and what is open? */
  function settled() {
    clearTimeout(settleTimer);
    busy = false;
    const here = markOf(history.state);
    const idx = indexOf(history.state);
    if (here < overlays.length) {
      notify(here);
    } else if (here > overlays.length && !navigating) {
      // Rule 2. Forward past it if that is the way the person was going,
      // back over it otherwise, or when there is nothing further forward.
      const forward = !skippingForward && idx !== null && stillIdx !== null && idx > stillIdx;
      skippingForward = forward;
      traverse(forward ? 1 : overlays.length - here);
      return;
    }
    skippingForward = false;
    stillIdx = idx;
    run();
  }

  window.addEventListener('popstate', () => {
    clearTimeout(settleTimer);
    settleTimer = setTimeout(settled, SETTLE_MS);
  });

  // Somebody else's navigation: a link the router follows, or the server's.
  function startNavigating() {
    navigating = true;
    clearTimeout(navigatingTimer);
    navigatingTimer = setTimeout(stopNavigating, 5000);
  }

  function stopNavigating() {
    clearTimeout(navigatingTimer);
    navigating = false;
    run();
  }

  window.addEventListener('vaadin-navigate', (event) => {
    if (!event[OURS]) {
      startNavigating();
    }
  });
  function routedAnchor(event) {
    const anchor = event.composedPath().find((node) => node instanceof HTMLAnchorElement && node.href);
    return anchor && anchor.href.startsWith(document.baseURI) && !anchor.hasAttribute('router-ignore')
        && (!anchor.target || anchor.target === '_self') ? anchor : null;
  }

  /** A link followed again, once the overlays' entries are gone. */
  let following = null;

  // A link followed while an overlay's entry is on top, a link in the drawer
  // for instance: back over the overlays' entries first, which closes them on
  // the server as a back would, then follow the link from the entry under
  // them. The link's entry replaces theirs rather than sitting on top of
  // entries that only a skip would ever pass again. Capture on the window,
  // so this runs before the router sees the click.
  window.addEventListener('click', (event) => {
    if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey
        || event.altKey) {
      return;
    }
    const anchor = routedAnchor(event);
    if (!anchor || anchor === following) {
      return;
    }
    const here = markOf(history.state);
    if (here === 0 || overlays.length === 0 || busy || navigating) {
      return;
    }
    event.preventDefault();
    event.stopPropagation();
    traverse(-here);
    later(() => {
      if (!anchor.isConnected) {
        return;
      }
      following = anchor;
      try {
        anchor.click();
      } finally {
        following = null;
      }
    });
  }, true);

  window.addEventListener('click', (event) => {
    if (routedAnchor(event)) {
      startNavigating();
    }
  });
  window.addEventListener('vaadin-navigated', () => {
    // After the router's own effects have run.
    setTimeout(stopNavigating, 0);
    setTimeout(watchNavigation, 0);
    // A navigation took overlays with it, and the server forgot them without
    // a close: their watchers would swallow the next back for nothing.
    if (WATCH) {
      const first = overlays.findIndex((element) => !element.isConnected);
      if (first >= 0) {
        overlays = overlays.slice(0, first);
        unwatch(first);
      }
    }
  });

  function push(element, level) {
    if (WATCH) {
      overlays = overlays.slice(0, level - 1);
      overlays.push(element);
      unwatch(level - 1);
      // Never under an overlay's watcher: Chrome puts watchers made without a
      // tap in between into one group, a close request closes the whole
      // group, and a back meant for the overlay went back a view as well. It
      // comes back once the last overlay is closed.
      if (navWatcher) {
        navWatcher.destroy();
        navWatcher = null;
      }
      const watcher = new CloseWatcher();
      watcher.onclose = () => {
        if (watchers[level - 1] === watcher) {
          watchers = watchers.slice(0, level - 1);
          notify(level - 1);
          watchNavigation();
        }
      };
      watchers[level - 1] = watcher;
      return;
    }
    later(() => {
      overlays = overlays.slice(0, level - 1);
      overlays.push(element);
      if (markOf(history.state) === level) {
        return;
      }
      const usr = Object.assign({}, (history.state && history.state.usr) || {});
      usr[MARK] = level;
      navigate(location.href, false, usr);
    });
  }

  function closed(level) {
    if (WATCH) {
      overlays = overlays.slice(0, level - 1);
      unwatch(level - 1);
      watchNavigation();
      return;
    }
    // Closed from the screen, so already gone on the server. Checked after
    // the rest of the response has run: a navigation in it wins.
    setTimeout(() => later(() => {
      if (overlays.length >= level) {
        overlays = overlays.slice(0, level - 1);
      }
      const here = markOf(history.state);
      if (here >= level) {
        traverse(level - 1 - here);
      }
    }), 0);
  }

  function closeDetail(master) {
    setTimeout(() => later(() => {
      const from = history.state && history.state[FROM];
      if (pathOf(from) === pathOf(master)) {
        // The master is the entry under the detail: back to it. The server is
        // already showing it and does not render it again.
        traverse(-1);
      } else {
        navigate(master, true, null);
      }
    }), 0);
  }

  const HIDDEN = 'bakery-ua-back';
  let hiddenTimer = null;
  function reveal() {
    clearTimeout(hiddenTimer);
    document.documentElement.removeAttribute(HIDDEN);
  }

  /** Scroll positions by history entry key: [{ sel, idx, top }]. */
  const scrolls = new Map();
  /** The entry a traversal is returning to, until its view is rendered. */
  let returningTo = null;

  // Recorded as it happens rather than when leaving: the server renders the
  // next view before the router changes the URL, so by the time a navigation
  // is announced the view being left is already gone.
  document.addEventListener('scroll', (event) => {
    const element = event.target;
    const entry = window.navigation && window.navigation.currentEntry;
    if (!entry || returningTo !== null || !(element instanceof Element) || element.classList.length === 0) {
      return;
    }
    const sel = element.localName + '.' + [...element.classList].map((name) => CSS.escape(name)).join('.');
    const idx = [...document.querySelectorAll(sel)].indexOf(element);
    const places = scrolls.get(entry.key) || [];
    const others = places.filter((place) => place.sel !== sel || place.idx !== idx);
    scrolls.set(entry.key, element.scrollTop > 0 ? [...others, { sel, idx, top: element.scrollTop }] : others);
  }, { capture: true, passive: true });

  /** Puts the positions back once the content is tall enough, a few frames at most. */
  function restore(saved, done, frames = 20) {
    const left = saved.filter((place) => {
      const element = document.querySelectorAll(place.sel)[place.idx];
      if (element && element.scrollHeight - element.clientHeight >= place.top) {
        element.scrollTop = place.top;
        return false;
      }
      return true;
    });
    if (left.length > 0 && frames > 0) {
      requestAnimationFrame(() => restore(left, done, frames - 1));
    } else {
      done();
    }
  }

  if (window.navigation) {
    window.navigation.addEventListener('navigate', (event) => {
      if (pathOf(event.destination.url) === pathOf(location.href)) {
        return;
      }
      if (event.navigationType !== 'traverse') {
        returningTo = null;
        return;
      }
      returningTo = event.destination.key;
      if (event.hasUAVisualTransition) {
        document.documentElement.setAttribute(HIDDEN, '');
        // Shown again whatever happens: a navigation the server refuses
        // renders nothing new and fires no vaadin-navigated.
        clearTimeout(hiddenTimer);
        hiddenTimer = setTimeout(reveal, 2000);
      }
    });
  }
  window.addEventListener('vaadin-navigated', () => {
    const saved = returningTo && scrolls.get(returningTo);
    returningTo = null;
    requestAnimationFrame(() => (saved && saved.length > 0 ? restore(saved, reveal) : reveal()));
  });

  // The first entry has no vaadin-navigated of its own to start from.
  setTimeout(watchNavigation, 0);

  window.Vaadin.bakeryBack = {
    push,
    closed,
    closeDetail,
    /** For the tests: how many overlays are open. */
    depth: () => overlays.length,
    /** For the tests: how many close watchers stand in for entries. */
    watching: () => watchers.length,
    /** For the tests: whether a back between views is being watched. */
    watchingNavigation: () => navWatcher !== null,
    /** For the tests: the scroll positions remembered, by history entry. */
    scrolls: () => Object.fromEntries(scrolls)
  };
})();
