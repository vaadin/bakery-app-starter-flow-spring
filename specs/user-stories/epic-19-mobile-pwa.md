# Epic 19: Mobile first and an installable application

**Goal:** every screen usable from 320 CSS pixels wide to a desktop, in both orientations, back closing what is open, an installable PWA, and input blocked while the connection is lost.
**Feature spec:** `specs/features/19-mobile-pwa.md`
**Dependencies:** epic 18.

---

### US-19.1: The shell on a phone

**As a** customer on the street **I want** a header that fits and the places I use under my thumb **so that** I can move around the bakery with one hand.

**Tasks:**
- [x] `base/ui/Viewport.java` with `phone()` and `tablet()` signals from `Page.windowSizeSignal()` and the pointer, on `AppLayout`'s own touch optimised breakpoint
- [x] Header on a phone: brand icon, view title with ellipsis, cart badge, one user `MenuBar`
- [x] Theme, dark mode and language as submenus of the user menu on a phone, icons with a tooltip on a desktop
- [x] Bottom bar of icon `RouterLink`s through `addToNavbar(true, ...)`, per role, from the `MenuConfiguration` tree, the drawer opened from the header's toggle, and the current one marked
- [x] Drawer closes after a navigation on a phone
- [x] Safe area padding on the navbar and the bottom bar, `viewport-fit=cover` on `@Viewport`
- [x] Bottom bar hidden wherever `AppLayout` keeps it at the top, under 500 pixels high among them, through `bindVisible(viewport.phone())` and no CSS on the layout

**25.4 APIs:** `Page#windowSizeSignal`, `MenuConfiguration.getMenuEntriesTree`, `AppLayout#addToNavbar(boolean, ...)`.
**Verified by:** `MobileHeaderBrowserlessTest`

---

### US-19.2: Back closes what is open

**As a** person on a phone **I want** the back button to close the dialog in front of me **so that** I do not leave the page I was on.

**Tasks:**
- [x] `base/ui/BackClosable.java` for Dialog, Popover, ConfirmDialog, the Crud editor and the drawer
- [x] Push one entry on open with the state `{overlay: n}`, close the topmost on `popstate`, `history.back()` on a close from the screen
- [x] A client listener that keeps our state from the router, or `BeforeLeaveObserver.postpone()` if it cannot. It is `META-INF/resources/scripts/back-closable.js`, loaded with `Page.addJavaScript` so it reaches the routes outside the shell, and it cooperates with the router rather than stopping it, which it cannot
- [x] Detail to detail navigation replaces the entry, closing a detail goes back to the master
- [x] Full screen overlays and details on a phone, through `setWidth`, `setHeight` and `setOverlaySize` bound to the phone signal in `base/ui/PhoneOverlays.java`
- [x] Rows in `FEEDBACK-25.4.md`: no history integration on overlays, no full screen variant on Dialog, no replace option on navigation

**25.4 APIs:** `Page#getHistory`, `History#replaceState`, `@JsDefinition` with `Element#executeJs(Class)`. `UI.navigate` has no replace option in rc3, which is a row in `FEEDBACK-25.4.md`.
**Verified by:** `BackClosableBrowserlessTest`, `BackClosesOverlayIT`

---

### US-19.3: Nothing spills sideways

**As a** barista at the counter with a phone **I want** the board as cards **so that** I can read an order without scrolling sideways.

**Tasks:**
- [x] `Viewport.narrow()`, under 600 pixels wide with any pointer, for content reflow, so a zoomed desktop reflows too
- [x] Order board: cards on a narrow screen with slot, customer, state chip and total, a tap or the card's button opening the details
- [x] Admin grids: two or three columns on a narrow screen through `Column.bindVisible`, the rest in the row's details, the desktop notice on the product grid, in `base/ui/NarrowGrid.java`
- [x] CSS row grids checked at 320 and fixed with `minmax(0, 1fr)`, `flex-wrap`, `min-width: 0` and `overflow-wrap: anywhere`
- [x] Kitchen as a snapped row of columns, tickets at least 44 pixels
- [x] `ResponsiveBoardBrowserlessTest` written and removed from the gap list in `SpecConsistencyTest`
- [x] `MobileReflowIT` written for MOB-12 to MOB-17, with the rows of US-19.4 written and disabled

**25.4 APIs:** `Column#bindVisible`, `Component#bindVisible`, `Card`, `VirtualList`.
**Verified by:** `ResponsiveBoardBrowserlessTest`, `NarrowGridBrowserlessTest`, `MobileReflowIT`

---

### US-19.4: Forms and dropdowns that fit

**As a** customer checking out on a phone **I want** fields one under another and the button where my thumb is **so that** ordering does not need a computer.

**Tasks:**
- [x] Every form without steps auto responsive, `setColumnWidth("16rem")`, `setLabelsAside` bound to `Viewport.narrow()`, through `base/ui/Forms.java`
- [x] Toolbar selects as wide as their items, counted in Java because `fit-content` gives the default width, a prefix icon instead of a label, `setOverlayWidth` to the items where the overlay is not already, through `base/ui/Toolbars.java`
- [x] Header menus icon only
- [x] Toolbar buttons icon and tooltip under 600 pixels, text from 600 up, the button's own text bound to `Viewport.narrow()`
- [x] Primary action pinned to the bottom in the cart and the checkout
- [x] Every target 44 pixels with a coarse pointer, `styles/base/touch.css`, and the disabled rows of `MobileReflowIT`, MOB-13 and MOB-17, enabled

**25.4 APIs:** `FormLayout#setAutoResponsive`, `FormLayout#setLabelsAside`, `FormLayout#setExpandFields`, `MultiSelectComboBox#setOverlayWidth`.
**Verified by:** `MobileReflowIT`, `CompactControlsBrowserlessTest`

---

### US-19.5: Install the bakery

**As a** regular customer **I want** the bakery on my home screen **so that** it opens like an app and tells me what to do when there is no connection.

**Tasks:**
- [x] `@PWA` with `description`, `display = "standalone"`, the offline image and the icon in `offlineResources`
- [x] A 512 pixel `icon.png` with the hat inside the maskable safe area
- [x] `offline.html` in English and Spanish from `navigator.language`, hours and telephone written in, reload on `online`
- [x] `PwaInstallIT` written and removed from the browser tier list in `SpecConsistencyTest`

**25.4 APIs:** none new, `@PWA` as in 25.3.
**Verified by:** `PwaInstallIT`

---

### US-19.6: Blocked while the connection is lost

**As a** customer placing an order **I want** the screen to stop me while the bakery cannot hear me **so that** I never believe an order went through when it did not.

**Tasks:**
- [x] A layer that takes every pointer event, above every overlay, after a short delay, while the connection is lost or reconnecting. Built as our own modal `<dialog>` in `scripts/connection-scrim.js`, styled in `styles/base/connection.css`, reacting to Flow's public connection state store, rather than CSS on `vaadin-connection-indicator`: the indicator's message has no documented part to restyle, and a modal dialog is above the top layer overlays and blocks by itself
- [x] The status message as a centred card with an icon and a spinner
- [x] The keyboard blocked while the layer shows and released on reconnect, through the modal dialog's inertness instead of `document.body.inert`, which would have made the layer inert too
- [x] `base/ui/ConnectionIndicatorBinding.java`: the three texts from the bundles, set when each UI starts and on locale change
- [x] A row in `FEEDBACK-25.4.md` for the deprecated reconnect dialog texts. Flow does react to the browser's `offline` event, recorded as checked

**25.4 APIs:** `@JsDefinition` instead of `Page#executeJs(String)`, the client's `window.Vaadin.connectionIndicator` and `window.Vaadin.connectionState`.
**Verified by:** `ConnectionTextsBrowserlessTest`, `OfflineOverlayIT`

---

### US-19.7: Zoom, orientation and text size

**As a** person who reads with large text **I want** every screen to work at 200% **so that** I do not have to choose between reading and using it.

**Tasks:**
- [x] Sweep every route as every role at 320 by 568, 360 by 800, 390 by 844, 800 by 360, 768 by 1024, and a desktop at `font-size: 200%`, with the WCAG 1.4.12 text spacing, under Aura at 360 for the 44 pixel sweep, and the tracking and checkout done pages among them
- [x] Fix what breaks: the tracking page's actions and history, the done page's link block and links, the basket's lines at large text, the kitchen on a phone on its side, the select widths under Aura, and the board's cards asking for an odd range
- [x] `MobileReflowIT` asserting no horizontal scroll and 44 pixel targets, at all five phone and tablet sizes, at large text for every role, under Aura (MOB-30) and for the kitchen on its side (MOB-29)
- [x] Loose ends of US-19.2: back closes the kitchen's summary and the counter screen's assistant, and a link followed from an open overlay replaces its entry (MOB-27, MOB-28)

**Verified by:** `MobileReflowIT`, `BackClosesOverlayIT`, `BackClosableBrowserlessTest`

---

### US-19.8: Records

**Tasks:**
- [x] Every workaround of the epic is a row in `FEEDBACK-25.4.md`
- [x] `CHANGELOG-RISK.md` if a preview API comes in. None came in: no feature flag changed in the epic
- [x] `05-theming.md` agrees with the feature document
- [x] `NEXT.md` says where the work stopped

**Verified by:** `SpecConsistencyTest`, `TranslationCompletenessTest`, `NoHardcodedStringsTest`

---

## Left undone

Nothing yet. See **Still open** in the feature document.

## Definition of Done

- [x] Every acceptance criterion in `features/19-mobile-pwa.md` is checked
- [x] Every test case in its table exists, in the tier the table names
- [x] `./mvnw verify` is green on the default profile, and `./mvnw verify -Pit` with the four new ITs
- [x] Every route checked with Playwright at 320, 390 and 800 by 360 and on a desktop, as every role
- [x] Every new user visible string is in both bundles
