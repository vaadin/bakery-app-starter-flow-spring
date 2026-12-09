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
  });

  function push(element, level) {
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

  window.Vaadin.bakeryBack = {
    push,
    closed,
    closeDetail,
    /** For the tests: how many overlays are open. */
    depth: () => overlays.length
  };
})();
