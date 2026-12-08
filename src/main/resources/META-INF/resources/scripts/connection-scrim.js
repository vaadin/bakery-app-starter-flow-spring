/*
 * A blocking layer while the running application has lost the server.
 * The client half of base/ui/ConnectionIndicatorBinding.java.
 *
 * Flow's connection indicator reports a lost connection with a thin bar at
 * the top of the page and leaves every control under it working: a click
 * queues a request that the server may never see, and a person who just
 * pressed "Place order" believes the order went through. This puts a native
 * modal <dialog> of our own over the page while the connection is lost or
 * being re-established, and takes it away when the connection is back.
 *
 * Why a modal dialog. showModal() puts the element in the top layer, above
 * every Vaadin overlay that is already open, and makes the whole rest of the
 * document inert: a pointer lands on the dialog's backdrop and nowhere else,
 * Tab cannot leave it, and Enter has nothing to press. That is the browser's
 * own blocking, so there is no z-index race and no listener to keep in step.
 * Closing it gives focus back to the element that had it.
 *
 * What it listens to is public API: `window.Vaadin.connectionState`, the
 * ConnectionStateStore of @vaadin/common-frontend, with its documented states
 * and addStateChangeListener. The texts are the connection indicator's own
 * public properties, offlineText and reconnectingText, which the server sets
 * from the translation bundles, so the indicator and this layer say the same.
 *
 * Loaded on every UI through Page.addJavaScript by ConnectionIndicatorBinding.
 */
(function () {
  if (window.Vaadin && window.Vaadin.bakeryConnection) {
    return;
  }
  window.Vaadin = window.Vaadin || {};

  /** A blip shorter than this never shows the layer. */
  const DELAY_MS = 700;
  const LOST = 'connection-lost';
  const RECONNECTING = 'reconnecting';
  const SVG = 'http://www.w3.org/2000/svg';

  let dialog = null;
  let text = null;
  let timer = 0;

  function store() {
    return window.Vaadin.connectionState;
  }

  function state() {
    const s = store();
    return s ? s.state : null;
  }

  function blocked() {
    const s = state();
    return s === LOST || s === RECONNECTING;
  }

  /** The words for the state, from the indicator's own public properties. */
  function message() {
    const indicator = window.Vaadin.connectionIndicator;
    if (!indicator) {
      return '';
    }
    return state() === RECONNECTING ? indicator.reconnectingText : indicator.offlineText;
  }

  /** A "no signal" glyph, drawn here so the page needs nothing from the server. */
  function icon() {
    const svg = document.createElementNS(SVG, 'svg');
    svg.setAttribute('viewBox', '0 0 24 24');
    svg.setAttribute('aria-hidden', 'true');
    svg.classList.add('connection-scrim__icon');
    for (const d of ['M2 8.5a15 15 0 0 1 20 0', 'M5.5 12a10 10 0 0 1 13 0', 'M9 15.5a5 5 0 0 1 6 0', 'M3 3l18 18']) {
      const path = document.createElementNS(SVG, 'path');
      path.setAttribute('d', d);
      svg.appendChild(path);
    }
    const dot = document.createElementNS(SVG, 'circle');
    dot.setAttribute('cx', '12');
    dot.setAttribute('cy', '19');
    dot.setAttribute('r', '1.3');
    svg.appendChild(dot);
    return svg;
  }

  function build() {
    dialog = document.createElement('dialog');
    dialog.className = 'connection-scrim';
    dialog.setAttribute('aria-labelledby', 'connection-scrim-text');

    const card = document.createElement('div');
    card.className = 'connection-scrim__card';
    const spinner = document.createElement('span');
    spinner.className = 'connection-scrim__spinner';
    spinner.setAttribute('aria-hidden', 'true');
    text = document.createElement('p');
    text.id = 'connection-scrim-text';
    text.className = 'connection-scrim__text';
    text.setAttribute('role', 'status');
    card.append(icon(), spinner, text);
    dialog.appendChild(card);

    // Escape would close a modal dialog. Not this one: it goes when the
    // connection does. A browser may still close it on a second Escape
    // without a user activation in between, so it comes straight back.
    dialog.addEventListener('cancel', (event) => event.preventDefault());
    dialog.addEventListener('close', () => {
      if (blocked()) {
        show();
      }
    });
    document.body.appendChild(dialog);
  }

  function show() {
    if (!dialog || !dialog.isConnected) {
      build();
    }
    update();
    if (!dialog.open) {
      dialog.showModal();
    }
  }

  function hide() {
    if (dialog && dialog.open) {
      dialog.close();
    }
  }

  /** The words and the look follow the state while the layer is up. */
  function update() {
    if (!dialog) {
      return;
    }
    dialog.toggleAttribute('reconnecting', state() === RECONNECTING);
    text.textContent = message();
  }

  function changed() {
    if (blocked()) {
      update();
      if (!timer && !(dialog && dialog.open)) {
        timer = setTimeout(() => {
          timer = 0;
          if (blocked()) {
            show();
          }
        }, DELAY_MS);
      }
    } else {
      clearTimeout(timer);
      timer = 0;
      hide();
    }
  }

  function start() {
    const s = store();
    if (!s) {
      // The store is created by Flow's bootstrap, which runs before any
      // script the server adds. Should that ever change, wait for it.
      setTimeout(start, 200);
      return;
    }
    s.addStateChangeListener(changed);
    changed();
  }

  window.Vaadin.bakeryConnection = {
    /** Whether the layer is up, for the tests. */
    shown: () => !!(dialog && dialog.open),
    delay: DELAY_MS
  };
  start();
})();
