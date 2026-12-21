# Feature 19: Mobile first and an installable application

## Overview

The application works on a desktop. On a phone it does not: the header row of five controls overflows, the order board and the admin grids spill out sideways, the selects are wider than their items, dialogs float in the middle of a small screen and back does not close them, and nothing happens when the server or the network goes away. This feature makes every screen usable from 320 CSS pixels wide up to a desktop, in portrait and in landscape, makes the application an installable PWA, and blocks input while the connection is lost.

320 CSS pixels is not an exotic phone. It is a 640 pixel phone at 200% zoom, or any phone with large text switched on, and it is the width WCAG 2.2 measures reflow at.

### What the old Bakery did

The previous starter, https://bakery-flow.demo.vaadin.com/, branch `v25`, is read for behaviour only, as hard rule 1 says. On a phone it had:

- Bottom icon tabs in a navbar tuned for touch.
- Full screen dialogs under 600 pixels wide or 600 pixels high.
- Cards that stack instead of a table.
- A navbar that hid while the keyboard was open, through `max-height: 600px`.
- Dialogs bound to routes, so back closed them.
- A PWA offline page.
- A full screen layer over the reconnect dialog. It had `pointer-events: none`, so it looked blocking and was not.

Everything on that list returns here except the last one, which returns as a layer that actually blocks.

### Best practices adopted

- **WCAG 2.2.** 1.4.10 Reflow: 320 CSS pixels wide with no horizontal scroll of the page, except inside a data table. 1.4.4 Resize text: 200%. 1.4.12 Text spacing. 2.5.8 Target size: the application uses 44 pixels, above the 24 the criterion asks for. 1.3.4 Orientation: never locked.
- **Viewport.** `width=device-width, initial-scale=1, viewport-fit=cover`. Never `maximum-scale` and never `user-scalable=no`: zoom is the user's, not ours.
- **Sizing.** `rem` and `em`, `min()` and `clamp()`, never a fixed pixel height on a container of text. `dvh` instead of `vh`, so the browser's own toolbars are not counted as page. `env(safe-area-inset-*)` for the notch and the home bar.
- **Queries.** Container queries for components, because the drawer changes the width a view has without changing the window. Media queries only for the shell.
- **Navigation.** On a phone, a bottom bar of at most five icon destinations, each with its label as tooltip and as `aria-label`. The drawer stays for everything else. Icons over text wherever the icon is unambiguous, always with an `aria-label`.
- **Overlays.** Full screen on a phone. Back closes the topmost overlay. Moving from one detail to another replaces the history entry instead of pushing one, so back never walks through ten orders.
- **Dropdowns.** They size to their content, `fit-content` with a minimum. The label is shorter than the longest item, or moves into a prefix icon with the label kept as `aria-label`. The overlay is as wide as its items.
- **Hover and gestures.** Nothing depends on hover, and no gesture exists without a button that does the same.
- **Offline.** The service worker serves the offline page when the application cannot load. While the application is running, a lost connection shows a blocking layer that takes every pointer and key event, with a translated message, and goes away by itself on reconnect.

### Breakpoints

| Name | Signal | Condition | Drives |
| --- | --- | --- | --- |
| phone | `Viewport.phone()` | a coarse pointer, up to 800 pixels wide and at least 500 high: `(pointer: coarse) and (max-width: 800px) and (min-height: 500px)` | The shell: the bottom bar, the compact header, the drawer toggle, and full screen overlays |
| narrow | `Viewport.narrow()` | under 600 pixels wide, with any pointer | The content: the order board's cards instead of its grid, the admin grids' reduced columns and row details, and the desktop notice |
| tablet | `Viewport.tablet()` | up to 1024 pixels wide, when not a phone | Nothing binds it yet |
| desktop | none | over 1024 pixels wide | As it is today |
| a component's own width | a container query | the width the component has, which the drawer and an open detail change without the window changing | The CSS row grids: the kitchen's columns, the board's toolbar, the order editor's lines, the diagnostics panels |

The shell and the content answer to different questions. The shell follows the pointer, because that is what `AppLayout` follows and the bar must be where the layout put it. The content follows the width, because a table that does not fit 320 pixels does not fit them with a mouse either: a desktop zoomed to 400% is 320 CSS pixels wide with a fine pointer, which is not a phone to `AppLayout` and is exactly the case WCAG 1.4.10 measures. So a narrow window with a mouse keeps the desktop header and gets the board as cards, and a phone on its side, 800 by 360, keeps the grid.

The phone row is not ours: it is the condition under which `AppLayout` moves a touch optimised navbar item to the bottom, read from its own stylesheet in 25.4.0-rc1, and the application accepts it rather than overriding it. Where the condition does not hold, `AppLayout` keeps that item in the top navbar, so the bottom bar is shown exactly when the condition holds and hidden otherwise, and the compact header and the full screen overlays switch with it. The consequences are deliberate: a narrow desktop window driven by a mouse is not a phone, a phone on its side, under 500 pixels high, is not a phone either, and an open keyboard that leaves less than 500 pixels takes the bar away by the same rule. The drawer goes to overlay mode on its own, wider breakpoint, `(max-width: 800px), (max-height: 600px)`, which the application does not touch either.

One Java helper, `base/ui/Viewport.java`, exposes `Signal<Boolean> phone()`, `narrow()` and `tablet()`, derived from `UI.getPage().windowSizeSignal()` and, for the phone, from `matchMedia('(pointer: coarse)')`, asked once per UI through a `@JsDefinition`. Views bind column visibility and layout switches to it while they are built for their UI, as the shell does, or inside `whenAttached`, with `Column.bindVisible`, `bindDrawerOpened` and their kind. CSS writes the same media query out, so a view never disagrees with its own stylesheet, or with `AppLayout`, about which device it is on. No view reads the window size any other way.

## Behaviour

### The shell, the header and the bottom bar

`base/ui/MainLayout.java` and `styles/base/layout.css`.

- **The header on a phone** has four things: the brand icon, the view title, cut with an ellipsis, the cart badge, and one avatar `MenuBar`. Theme, dark mode and language move into that user menu as submenus, each with an icon and its label. For a visitor who is not signed in, the same menu has a person icon instead of an avatar and holds the same three submenus plus Log in.
- **The header on a desktop** keeps theme, dark mode and language inline, as icons with a tooltip and an `aria-label`, not as text.
- **The bottom bar on a phone** is a `HorizontalLayout` of icon `RouterLink`s, added with `addToNavbar(true, ...)`, so `AppLayout` puts it at the bottom on its own breakpoint. Its visibility is bound to `Viewport.phone()`, which is that breakpoint, so it is never shown in the top navbar. The drawer toggle stays at the start of the header on a phone too, and opens the drawer there. It is built from the same `MenuConfiguration` tree as the drawer, with each icon taken from the view's `@Menu(icon = ...)`, so a destination the person may not open is never offered. The cart is the one destination that is not in the tree: it is a public route the drawer deliberately leaves out, so the bar resolves it by its path. The destinations depend on the role:

  | Who | Destinations, in this order |
  | --- | --- |
  | Visitor | Shop, Hours, Cart |
  | Barista | Orders, Counter order, Dashboard |
  | Baker | Orders, Kitchen, Shop, Hours |
  | Admin | Orders, Counter order, Kitchen, Products, Dashboard |

  A person with two roles gets the first row that matches, in the order admin, barista, baker, as the landing page does in feature 18. The drawer is opened from the toggle at the start of the header, on a phone as everywhere: an Android user looks for it there, and the bar holds destinations only. The destination the person is on is marked, visually and with `aria-current="page"`.
- **The drawer on a phone** closes after a navigation, and back closes it, like any other overlay.
- **Safe areas.** The navbar and the bottom bar pad themselves with `env(safe-area-inset-*)`. `Application` declares `viewport-fit=cover` on its `@Viewport`, which is what makes those insets non zero.
- **An open keyboard.** A keyboard that leaves less than 500 pixels of height takes the window out of `AppLayout`'s breakpoint, so the bottom bar goes, as the old application's `max-height` rule made it go. A field and its keyboard get the whole height. Nothing of ours does this: it is the same rule as the phone row.

### Overlays and back

A new helper, `base/ui/BackClosable.java`, serves Dialog, Popover, ConfirmDialog, the Crud editor and the drawer.

- When an overlay opens, it pushes one history entry with the same URL and the state `{overlay: n}`. The entry is pushed through the router, with the same `vaadin-navigate` event the server's own navigations use and `callback: false`, so React Router knows its index and Flow does not ask the server. An entry pushed behind the router's back carries the index of the one under it, and React Router answers a back over it, a zero delta, by reloading the page.
- A back that lands below the topmost overlay's entry closes the overlays above it and does not route. The router cannot be stopped from seeing the popstate, because listeners on `window` run in the order they were added, capture or not, and its listener was added first; at the same URL it skips the server, so the client listener waits until history settles and then tells the server which level is left, through a DOM event on the topmost overlay's own element. The UI element is inert while a modal dialog is open, so an event there would be dropped.
- Closing an overlay from its own button, from Escape or from outside goes back over its entry when the entry on top is still ours, so entries never pile up. When a navigation is under way, a link in the drawer for instance, the entry is left behind and skipped: a back or a forward that lands on the entry of an overlay that is no longer open goes on in the same direction.
- The client listener is `META-INF/resources/scripts/back-closable.js`, loaded with `Page.addJavaScript` by the shell and by the first overlay of any UI, so it also reaches the kitchen and the counter order screen, which are routes outside the shell. The server calls it through `BackClosable.ClientJs`, a `@JsDefinition`, not through JavaScript strings. `BeforeLeaveObserver.postpone()` was not needed. A dialog has no history integration of its own, which is a row in `FEEDBACK-25.4.md`.

Master and detail views, the order board and the shop's product, already put the detail in the route. The kitchen's summary and the counter order screen's assistant are details that are not routes, and the counter order screen is itself a route under the board.

- Opening a detail from another detail replaces the history entry, so one back from any detail lands on the master. `UI.navigate` has no option to replace rather than push in 25.4.0-rc3, and `History.replaceState(state, location, true)` routes only through the browser, so a browserless test would see no navigation. `base/ui/Details.java` renders the detail through `Router.navigate` with the programmatic trigger, which pushes nothing, and then replaces the URL with `History.replaceState`. Both are rows in `FEEDBACK-25.4.md`.
- Closing a detail goes back when the previous entry is the master, and replaces otherwise, so the close button and the back button end in the same place. Every entry records the URL it was pushed from, which is how the client knows the master is under the detail. The server renders the master first, and the back that follows, a history navigation to the view the server already shows, is not rendered a second time.

On a phone, dialogs, confirmations, the Crud's dialog and the master detail layout's detail fill the screen. Through the components' own API where there is one: `base/ui/PhoneOverlays.java` sets a `Dialog`'s and a `ConfirmDialog`'s width and height to 100%, and a `MasterDetailLayout`'s overlay size to 100%, while `Viewport.phone()` holds, and gives back the size the view asked for when it stops holding. Every dialog and confirmation gets it by registering with `BackClosable`, and the four master detail layouts register themselves. The stylesheet only removes the theme's frame, through the documented `--vaadin-overlay-viewport-inset` and `--aura-master-detail-layout-detail-inset` and the documented `::part(overlay)`, and sizes the Crud's `::part(overlay)`, because Crud has no Java API for its dialog's size. The overlay host keeps clear of the notch and the home bar by itself, and keeps the theme's 8 pixel gap at the bottom, which no documented property removes. The old application did the same under 600 pixels; Dialog has no full screen variant to ask for it, which is a row in `FEEDBACK-25.4.md`.

### The order board

`ordering/ui/OrderBoardView.java`. On a narrow screen the grid becomes a `VirtualList` of `Card`s, fetched page by page under the same filter and in the same order as the grid. Each card has the customer as its title, the pickup slot as its subtitle, the state chip the grid's state column draws in its header, and the reference, the total and an open button in its footer. A tap anywhere on the card opens the order's panel exactly as the pencil does on a row, through `Details.open`, and the open button is the same thing for a keyboard: it has no listener of its own, so its click is the card's click and the panel cannot open twice. The switch is `bindVisible` on `Viewport.narrow()` and its negation, not a CSS trick: the hidden one is not rendered and fetches nothing, and the grid keeps its selection, its sort and its band while the cards show. The bulk actions are hidden with the grid, because a card has nothing to tick. This is what BOARD-08 in `06-order-board.md` asked for and the board never did.

The filters keep their behaviour from POL2-14: on a row under the buttons, and the search field still a field.

### Admin grids

Products, the `GridPro`, and people, locations, closures and invoices, on a narrow screen, through one helper, `base/ui/NarrowGrid.java`:

- Two or three columns stay: the one that identifies the row and an action icon, and a third where it carries the decision, the state of an invoice. Products keep the actions and the name, people the email and the edit button, locations the name and the edit button, closures the date and the edit button, invoices the number, the status and the actions. The rest are hidden through `Column.bindVisible` on the negation of `Viewport.narrow()`, so a hidden column is not rendered.
- The hidden values move into the row's details, opened by a tap: `setItemDetailsRenderer` and `setDetailsVisibleOnClick`, both switched off again on a wide screen, where every value has its column. A switch that was a column, a product's availability or an account's lock, is the same switch in the details, so that simple edit still works.
- The product grid, the one edited in place, shows a notice that editing many rows at once is a desktop feature, which `05-theming.md` has always asked for: its two inline edited columns are among the hidden ones. The Crud grids and the invoices edit one row at a time through their editor, so they have nothing to say. The product name's column starts at 8rem instead of 14rem there, so the two columns fit 320 pixels.

### CSS row grids

Cart lines, order lines, the checkout review, the kitchen columns, the dashboard and the diagnostics panels are CSS grids and flex rows rather than `Grid`. Each is checked at 320 pixels for `scrollWidth > clientWidth` and fixed with `minmax(0, 1fr)` tracks, `flex-wrap`, `min-width: 0` on flex children and `overflow-wrap: anywhere` on text that can be one long word, such as an email address or a reference.

The page itself never scrolls in this application, because `AppLayout` scrolls its content inside its own area, so `scrollingElement.scrollWidth` alone proves nothing. The sweep, by hand at first and now `MobileReflowIT`, also looks for any element of the page whose right edge is past the window, outside a data table and outside something that scrolls sideways on purpose. At 320, 360 and 800 by 360, as every role, two things spilled: the diagnostics tables, wider than their panel, now break a long word and scroll inside the panel, and the kitchen tickets, which the snapped row below replaced. The cart, the checkout steps, the order panel with its lines, the counter order screens, the dashboard, the storefront and the opening hours were already inside the width.

### The kitchen

As `05-theming.md` says: on a phone, one column per state becomes a horizontally scrolled row of columns with scroll snap, one column per screen width, and each ticket is at least 44 pixels high. That row is the one place, besides a data table, where horizontal scroll is the design.

The breakpoint is a container query on the board's own width, `kitchen` under 40rem, not a media query on the window: the summary and the drawer both change the board's width. Between 40 and 68rem the board has two columns. Each column keeps the full height and scrolls its own tickets, `scroll-snap-type: x mandatory` with `scroll-snap-stop: always` on the row, so a swipe moves one whole state. The tickets' rows are `max-content`: with auto rows, the 44 pixel minimum became each row's height in a full column and the text ran over the next ticket.

### Forms and dropdowns

- **Forms.** Every `FormLayout` without steps, the checkout contact, the Crud editors of people, locations and closures, the new order and the counter order, goes through `base/ui/Forms.java`: `setAutoResponsive(true)` with `setColumnWidth("16rem")`, columns and fields expanded, and `setLabelsAside` bound to the negation of `Viewport.narrow()`. The labels sit beside the fields wherever the layout finds room for both, and above them under 600 pixels whatever the form's width. This revisits the side labels decision in feature 18, which rejected them because the editors were fixed two column forms: an auto responsive form chooses its own columns, so the conflict that decision named does not arise. The two forms with responsive steps of their own keep them: the storefront's filter bar, below, and the product editor.
- **Dropdowns.** The Select fields of the storefront filters, the dashboard, the invoices and the slot picker are as wide as their longest item, through `base/ui/Toolbars.java`. `width: fit-content` does not do it: the value does not count towards the field's own size, so it gives the field's default 12em. The width is counted in Java from the texts the field can show, at 0.62em a character plus the room of the icon, the toggle and the padding, again on every locale change; a label above the field can make it as wide as the label and never wider. A toolbar dropdown has no label: an icon in its prefix says what it is, and the label is its `aria-label` and its tooltip. The slot picker is a form and keeps its labels, with an icon in each field as well. A Select's overlay is already as wide as its items; the storefront's allergen filter, a `MultiSelectComboBox`, gets `setOverlayWidth` from its longest allergen, and has no icon because the component has no prefix. All of it is a row in `FEEDBACK-25.4.md`.
- **The storefront's filters** keep their responsive steps from 600 pixels up. Under 600 the fields leave the form for a row that wraps, with their icons and without their labels: the search on a line of its own, the rest as wide as their items. A form item keeps the room of a hidden label, which is why the fields move rather than the labels hide.
- **Header menus** are icons: the language is its flag, the person is their avatar, with the name as its tooltip.
- **Toolbar buttons** are an icon with a tooltip and an `aria-label` under 600 pixels, and show their text as well from 600 pixels up, through `Toolbars.labelledIcon`, which sets the button's own text from `Viewport.narrow()`. The invoices' export and settings, the kitchen's reload and summary, the product admin's new product and the three Crud new buttons. The order board's buttons were icons already. A button whose icon is ambiguous keeps its text at every width: the diagnostics panels' actions, the checkout's Back and Continue.
- **The primary action** is pinned to the bottom of the screen in the cart and in the checkout steps, under 600 pixels: the row of actions sticks to the bottom of the content, at the bottom of the screen even when the page is short, above the bottom bar and clear of the home bar's safe area.
- **Touch targets.** With a coarse pointer every button, field, checkbox, menu button, navigation item and link of ours is at least 44 by 44 pixels, from `styles/base/touch.css`: the documented `--vaadin-button-height` and `--vaadin-input-field-height`, and a minimum size on the documented root elements and the navigation item's documented link part where the theme has no property for it. A link inside a paragraph is text, which WCAG 2.5.8 exempts.

### The installable application and the offline page

`Application.java`, `META-INF/resources/offline.html`, `META-INF/resources/icons/`.

- `@PWA` gains a `description` and `display = "standalone"`. `startPath` stays empty: the landing page already sends each role to its screen.
- `offlineResources` lists the image the offline page shows, today `images/products/sourdough-loaf.webp`, and the icon, `icons/icon.png`, so both are precached.
- `icons/icon.png` is 512 pixels square and keeps the chef's hat inside the maskable safe area, the inner circle of 80%, so a launcher that crops it to a circle does not cut the hat.
- `offline.html` is self contained: inline CSS, the one image, the opening hours, the telephone number, and the existing listener that reloads when `online` fires. A `<base href=".">` lets the photo resolve from any address the service worker serves the page for, since it rewrites that base to its scope. It carries its text in English and in Spanish and picks one from `navigator.language`. The hours and the number are written into the page, not generated from `BakeryDetails`: the page is served by a service worker when the server cannot be reached, so it cannot ask the server, and a build step to stamp them in is more machinery than two lines that change once a year. Changing either means changing this file too. The hours are those of the seeded Bakery pickup location, Monday to Saturday 08:00 to 14:00 and 17:00 to 20:30, and the number is the one in the invoice footer.
- Flow serves the same page as `offline-stub.html`, the page `Flow.js` shows in an iframe when a server view cannot be reached, so both paths show this page.

### A blocking layer while the connection is lost

New `scripts/connection-scrim.js`, `styles/base/connection.css` and `base/ui/ConnectionIndicatorBinding.java`.

- **The layer.** Our own element, not a restyled Vaadin one: a native `<dialog class="connection-scrim">` that the client script creates and opens with `showModal()` while Flow's connection state, the public `window.Vaadin.connectionState` store, is `connection-lost` or `reconnecting`. A modal dialog sits in the top layer, above every Vaadin overlay already open, and the browser makes the rest of the document inert: a click anywhere lands on the dialog and nowhere else. The dialog fills the viewport and is the scrim.
- **The message.** A centred card inside the dialog, with a "no signal" icon, a spinner while Flow is still reconnecting, and the indicator's own text for the state.
- **No flash.** The layer appears 700 milliseconds after the state leaves `connected`, and not at all when it comes back sooner.
- **The keyboard.** The modal dialog blocks it too: Tab cannot leave the dialog and Enter has nothing to press. Escape is cancelled, and if the browser closes the dialog anyway the script opens it again while the connection is still lost. Closing it on reconnect gives the focus back to where it was. No `inert` attribute is set by hand.
- **Texts.** `offlineText`, `reconnectingText` and `onlineText` are public properties of `window.Vaadin.connectionIndicator`. They come from the bundles, keys `connection.*`, and are set when a UI starts and again on every locale change, through `Translations.onLocale` on the UI and a `@JsDefinition` call, because `Page.executeJs(String)` is deprecated in 25.4 and the content security policy is on. The layer reads the same properties, so the indicator and the layer say the same thing. `ConnectionIndicatorBinding` is a `VaadinServiceInitListener` that does this for every UI, so the kitchen, the counter order screen and the login page have it too. The texts of `ReconnectDialogConfiguration` are deprecated on the client and are not used, which is a row in `FEEDBACK-25.4.md`.
- **The browser going offline.** Flow's connection state goes to `connection-lost` on the browser's `offline` event, and back through `reconnecting` on `online`. `OfflineOverlayIT` confirms it. A stopped server is noticed on the next request, which puts the state in `reconnecting`.

The old application's layer had `pointer-events: none` and only looked blocking. This one blocks: an order placed into a dead connection is an order the person believes was placed.

### Zoom, orientation and text size

Every route is swept at these sizes, as visitor, barista, baker and admin, and whatever breaks is fixed:

| Size | Stands for |
| --- | --- |
| 320 by 568 | A 640 pixel phone at 200% zoom |
| 360 by 800 | A common Android phone |
| 390 by 844 | A common iPhone |
| 800 by 360 | A phone in landscape |
| 768 by 1024 | A tablet in portrait |
| Desktop with `font-size: 200%` on the root | Large text on a computer |

The orientation is never locked: the manifest does not set one, and no view asks for one.

Large text is the root font at 200% with the text spacing of WCAG 1.4.12 on top, the values of its bookmarklet: line height 1.5, letters .12em apart, words .16em and 2em after a paragraph. The 44 pixel sweep runs again under Aura at 360, because Aura pads, sizes and sets its fields in a face of its own. The tracking page and the checkout's done page are part of the sweep: the tracking page through a seeded order and its token, the done page by placing an order through the checkout.

What the sweep found, and how each was fixed:

| Where | What broke | Fix |
| --- | --- | --- |
| Tracking page | The three customer buttons ran 300 pixels past a phone and past a desktop at 200% text; the history rows did not wrap | The actions and the history rows wrap, the time column is `min(9rem, 100%)`, and a line's comment goes on a line of its own |
| Checkout done page | The copy button ran past 320 pixels, and the two links were 18 and 26 pixels high | The address and its button wrap, the field at `flex: 1 1 12rem`, and both links are 44 pixels high |
| Basket | At 200% text a line's quantity, price and bin ran 400 pixels past a 1400 pixel window, and the product link was 26 pixels high on a phone | The line answers to the basket's width in rem, a container query at 44rem in place of a 700 pixel media query, and the link is 44 pixels high |
| Kitchen | On a phone on its side the columns came in two rows, each under a hundred pixels, a ticket cut in half | Under 500 pixels high the three columns share one row at the full height |
| Storefront, invoices | Under Aura the sort, category and status selects cut their value by up to 27 pixels | The width estimate follows the session's theme, with Aura's rates |
| Order board, cards | A virtual list asking for a range at an odd offset got a whole page back and failed with "exceeds the limit specified by the query" | The page is trimmed to the range asked for |

## Edge cases

| Scenario | Behaviour |
| --- | --- |
| A phone in landscape, 800 by 360 | Not a phone: under 500 pixels high, `AppLayout` keeps the bar at the top, so it is hidden, the drawer toggle is in the header and overlays keep their own size. The height is what is scarce, and a bar would take it |
| A desktop window 360 pixels wide, with a mouse | Not a phone: the pointer is fine, `AppLayout` keeps the bar at the top, so it is hidden and the header is the desktop one. It is narrow, though: the board is cards and the admin grids keep two or three columns |
| A desktop zoomed to 400%, 320 CSS pixels wide | The same as the narrow window above: the content reflows, the shell stays the desktop one |
| The window is resized across 600 pixels with the board open | The board switches between cards and grid in place. The selection and the open detail survive |
| A detail is open on a phone and the person presses back | The detail closes and the master shows. The URL is the master's |
| Three details opened one from another | One back lands on the master, not on the second detail |
| A dialog is open and the person navigates from the bottom bar | The dialog closes and its history entry is replaced by the navigation, not left behind |
| An overlay closed with its own button | `history.back()` removes our entry. A second back leaves the view as it normally would |
| Two overlays, a ConfirmDialog over a Dialog | Back closes the ConfirmDialog only |
| The person reloads with an overlay open | The page loads without the overlay, at the same URL. The stale state in the history entry is ignored |
| The connection drops for less than the delay | No layer appears |
| The connection drops while a dialog is open | The layer is above the dialog and blocks it too |
| The connection comes back | The layer goes, the page is no longer inert, the focus returns to where it was |
| The language changes while offline | Not possible: the switch is blocked. The next attach sets the texts of the current language |
| The server is down on a cold load, in an installed application | The service worker serves `offline.html` in the browser's language |
| The `it` profile runs development mode, where Vaadin registers no service worker | `PwaInstallIT` asserts the manifest in any mode, and the service worker and the precache only against a production build, and says in its report which it ran |
| A person with two roles | The bottom bar of the first matching row, in the order admin, barista, baker |
| A select whose longest item is longer than the screen | The overlay is as wide as the screen and the item wraps |

## Acceptance criteria

### AC1: The shell on a phone
- [x] The header on a phone shows the brand icon, the view title, the cart badge and the user menu, and nothing else
- [x] Theme, dark mode and language are submenus of the user menu on a phone, and icons with a tooltip on a desktop
- [x] The bottom bar shows the destinations of the role, from the menu tree, followed by the rest of the drawer when everything fits in five slots. Where the bar then holds the whole drawer, a visitor's or a baker's, there is no drawer toggle on a phone; otherwise it stays at the start of the header
- [x] On a phone the counter order screen opens with the form, and Ask the assistant opens the panel over it; beside the form, on a wider screen, the panel arrives open
- [x] The kitchen tickets' actions, assign, confirm, start baking, mark ready and mark picked up, are icons on a phone, with their words as accessible name and tooltip, and icon and words where there is room
- [x] Where the bottom bar has the cart, the header does not show it as well, and the bottom bar's cart shows the number of items over its icon, from the same signal as the header's
- [x] The active destination is marked, visually and with `aria-current`
- [x] The drawer closes after a navigation on a phone
- [x] The navbar and the bottom bar respect the safe areas, and `@Viewport` declares `viewport-fit=cover`
- [x] The bottom bar is hidden under 500 pixels high, where `AppLayout` keeps it at the top

### AC2: Overlays and back
- [x] Back closes the topmost Dialog, Popover, ConfirmDialog, Crud editor or drawer, and the URL does not change
- [x] On Android, back closes an overlay without the browser sliding the page away first: a `CloseWatcher` per overlay instead of a history entry. Elsewhere the entries stay, because the browser's back button is never a close request
- [x] Back to another view, with a back gesture the browser animates, does not flash the view being left, and the view comes back scrolled where it was
- [x] On Android, back between views does not slide the page either: while there is an entry to go back to, a close watcher turns the gesture into `history.back()`, which the browser does not animate. On the first entry of the installed application back asks first, with a notice, and a second back within three seconds leaves
- [x] The storefront's filter bar scrolls away with the list on a phone
- [x] On a phone, a screen's one creating action, new order on the board and new product, user, location or closure in the admin, is a floating action button over the bottom right corner, above the bottom bar, with its words as accessible name and tooltip. The content runs on under it, and the rows keep their actions on the left on a phone, the Crud screens' edit button included, so nothing that can be tapped is under the button
- [x] The product grid on a phone has its two filters in a bar above it, no header, and rows as tall as their buttons
- [x] Back closes an open dropdown too: the list of a Select, ComboBox or MultiSelectComboBox, the calendar of a DatePicker, the times of a TimePicker, and a ContextMenu. Choosing an item goes back over its entry, so none is left behind
- [x] Closing an overlay from the screen leaves no history entry behind
- [x] One back from any detail lands on the master, however many details were opened in a row
- [x] Overlays and details fill the screen on a phone
- [x] The approach taken, and the missing history integration, are rows in `FEEDBACK-25.4.md`

### AC3: Nothing spills
- [x] The order board shows cards on a narrow screen and a grid otherwise, and a card opens the order's details
- [x] The admin grids keep two or three columns on a narrow screen, with the rest in the row's details and the desktop banner shown
- [x] No route scrolls the page horizontally at 320, 360 or 800 by 360, except inside a data table and the kitchen row
- [x] The kitchen is a snapped row of columns on a phone, with tickets at least 44 pixels high

### AC4: Forms and dropdowns
- [x] Every form without steps is auto responsive, with labels aside where they fit and above under 600 pixels
- [x] Toolbar selects size to their content, and on a phone a long label is a prefix icon with the label as `aria-label`
- [x] Toolbar buttons are icon and tooltip on a phone, with text from tablet width up
- [x] The primary action is pinned to the bottom in the cart and the checkout
- [x] Every visible button, link and field is at least 44 pixels in both directions

### AC5: The installable application
- [x] The manifest is linked and has the name, a description, icons of 192 and 512 pixels and `standalone` display
- [x] The service worker registers in production mode and precaches `offline.html`, its image and the icon
- [x] The offline page renders when the server cannot be reached, in English or Spanish from the browser's language, and reloads on `online`
- [x] The icon keeps the hat inside the maskable safe area

### AC6: Blocking while the connection is lost
- [x] While the connection is lost or reconnecting, a layer covers everything, including open overlays, and a click does nothing
- [x] The keyboard is blocked too, through the inertness of a modal dialog, and released on reconnect
- [x] The layer does not appear for a blip shorter than the delay
- [x] Its texts come from the bundles and follow the locale
- [x] The layer goes away by itself when the connection returns

### AC7: Zoom, orientation and text size
- [x] Every route has been looked at in the six sizes of the sweep, as every role, and what broke is fixed
- [x] Nothing locks the orientation, and the viewport never limits zoom

### AC8: Records
- [x] Every workaround of this feature is a row in `FEEDBACK-25.4.md`
- [x] Any preview API this feature brings in is a row in `CHANGELOG-RISK.md`. It brings in none: `vaadin-featureflags.properties` did not change in this feature, and nothing it uses needs a flag to start
- [x] `05-theming.md` agrees with this document
- [x] Both bundles have the same keys and no new literal reaches the user

### Still open

- Done in US-19.7: the kitchen's production summary and the counter order screen's assistant, master detail details that are not routes, are tracked through `BackClosable.track`. The summary at every width, because it is an overlay at every width; the assistant only where it covers the form, on a phone or under 600 pixels, since beside the form it is part of the page. The assistant opens on arrival when there is a model, so on a phone the first back closes it and the second leaves the screen.
- Crud's own delete confirmation lives inside the web component and is not tracked: back over it closes the editor under it as well.
- Done in US-19.7 for links: a link followed while an overlay's entry is on top, a link in the drawer for instance, waits until history is back below the overlays, and its entry replaces theirs, MOB-28. A navigation the server starts while an overlay is open, from a button inside a dialog, cannot be held like that and still leaves the entry behind, skipped in the direction of travel.
- There is no modal Popover in the application, so `BackClosable.popover` has no caller and no test.
- The tracking page is in `MobileReflowIT`, through a seeded order and its token. The checkout's done page was swept by hand, at 320, at 800 by 360 and on a desktop at 200% text, by placing an order through the checkout; it is not in the test, which would have to place an order on every run.
- At 200% text on a desktop the admin grids keep every column and cut each with an ellipsis, inside the grid, which the spill check allows. `AppLayout` keeps its drawer beside the content at twice the width, and `Viewport.narrow()` counts pixels, so neither moves with the root font. Browser zoom does reflow both. A row in `FEEDBACK-25.4.md`.
- With the WCAG 1.4.12 letter spacing, a toolbar select's value can be cut with an ellipsis: its width is counted from characters and cannot know the spacing. The full text is in the overlay and in the field's accessible name. Part of the select width row in `FEEDBACK-25.4.md`.
- An extra small avatar's initials are clipped by the same letter spacing. Its name is its tooltip and its accessible name.
- A dropdown's width is an estimate from its characters: a value of wide capitals could be cut with an ellipsis in the field, never in the overlay. No item of the application is.
- The allergen filter has no icon: `MultiSelectComboBox` has no prefix.
- The product grid's category filter lives in its column's header, so it goes with the column on a narrow screen. The name search stays.
- The icon is drawn for a maskable launcher, but the manifest does not say so: `@PWA` has no `purpose`. A launcher that masks icons shrinks it onto a plate until Flow can declare it.
- Coming back after a longer loss can take Flow tens of seconds of reconnect attempts, and in one browser run of nine the product editor that was open under the layer was gone afterwards. Not investigated: whether the server resynchronised the UI or the dialog closed for another reason. The layer did its job either way, since nothing typed under it reached the field.
- A server that is stopped is noticed on the next request, not at once: with push over a websocket and nothing being clicked, the layer appears when the next heartbeat or request fails.
- The offline page's hours and telephone are written in, see above, and the manifest's description is English only: `@PWA` takes literals and the manifest is one file.

## Test cases

| Id | Given | When | Then | Tier | Verified by |
| --- | --- | --- | --- | --- | --- |
| MOB-01 | The narrow signal set, by a phone or by a zoomed desktop | Opening the order board | Cards render, one per order, and no grid | browserless | `ResponsiveBoardBrowserlessTest` |
| MOB-02 | The narrow signal cleared, a desktop or a phone on its side | Opening the order board | The grid renders and no cards | browserless | `ResponsiveBoardBrowserlessTest` |
| MOB-03 | The board as cards | Tapping a card | The order's details open, as a row click does | browserless | `ResponsiveBoardBrowserlessTest` |
| MOB-04 | The grid with an order selected, then the board as cards | Clearing the narrow signal | The grid renders with the same order selected | browserless | `ResponsiveBoardBrowserlessTest` |
| MOB-05 | A visitor on a phone | Building the shell | The bottom bar has Shop, Hours and Cart, and the header no cart | browserless | `MobileHeaderBrowserlessTest` |
| MOB-06 | A barista, a baker and an admin on a phone | Building the shell for each | Each bottom bar has the destinations of its row in the table | browserless | `MobileHeaderBrowserlessTest` |
| MOB-07 | Anyone on a phone | Building the header | Theme, dark mode and language are submenus of the user menu, and not in the header row | browserless | `MobileHeaderBrowserlessTest` |
| MOB-08 | A barista on the order board, on a phone | Reading the bottom bar | Orders is marked current | browserless | `MobileHeaderBrowserlessTest` |
| MOB-21 | A narrow window with a fine pointer, and a phone on its side | Building the shell for each | No bottom bar, and the drawer toggle is in the header | browserless | `MobileHeaderBrowserlessTest` |
| MOB-22 | A dialog with its own width, on a phone | Opening it, then leaving the phone breakpoint | 100% wide and high on the phone, its own width again after | browserless | `MobileHeaderBrowserlessTest` |
| MOB-09 | A view with a dialog | Opening the dialog, then simulating back | One entry was pushed, the dialog is closed, the route did not change | browserless | `BackClosableBrowserlessTest` |
| MOB-10 | An open dialog | Closing it from its own button | `history.back()` is called once and no entry is left | browserless | `BackClosableBrowserlessTest` |
| MOB-11 | A ConfirmDialog over a Dialog | Simulating back | Only the ConfirmDialog closes | browserless | `BackClosableBrowserlessTest` |
| MOB-31 | The storefront's category Select | Opening it, simulating back, then opening it and choosing from it | One entry was pushed and back closed it with the route unchanged; closed by a choice, it went back over its own entry once | browserless | `BackClosableBrowserlessTest` |
| MOB-27 | The kitchen with its production summary open | Simulating back, then opening and closing it from the screen | Back closes it and the route stays; closed from the screen, it goes back over its own entry once | browserless | `BackClosableBrowserlessTest` |
| MOB-12 | Every route, as every role, the tracking page among them | Loading it at 320, 360, 800 by 360, 390 by 844 and 768 by 1024 | `document.scrollingElement.scrollWidth` is not larger than `innerWidth` | testbench | `MobileReflowIT` |
| MOB-13 | Every route, as every role, at 360 | Measuring every visible button, link and field | Each bounding box is at least 44 pixels in both directions | testbench | `MobileReflowIT` |
| MOB-14 | A desktop window, 1400 by 900, with `font-size: 200%` on the root and the WCAG 1.4.12 text spacing | Loading every route, as every role | No horizontal scroll of the page | testbench | `MobileReflowIT` |
| MOB-15 | The product grid at 360 | Loading it | Two or three columns show, and the desktop banner is visible | testbench | `MobileReflowIT` |
| MOB-16 | A dialog at 360, with a coarse pointer | Opening it | Its overlay is as wide as the viewport and as high less the theme's bottom gap | testbench | `MobileReflowIT` |
| MOB-17 | The storefront at 360 | Reading the filter selects | Each is no wider than its widest item and its prefix | testbench | `MobileReflowIT` |
| MOB-29 | The kitchen at 800 by 360, with a finger | Loading it | The three columns are in one row, each at least half the screen high | testbench | `MobileReflowIT` |
| MOB-30 | Every route, as every role, at 360, under Aura | Measuring every visible button, link and field | Each bounding box is at least 44 pixels in both directions | testbench | `MobileReflowIT` |
| MOB-23 | A form without steps, wide then narrow | Building it, then crossing 600 pixels | Auto responsive with a 16rem column, labels aside when wide and above when narrow | browserless | `CompactControlsBrowserlessTest` |
| MOB-24 | A toolbar button, wide then narrow | Crossing 600 pixels | Its text shows when wide; when narrow it is an icon with the text as tooltip and `aria-label` | browserless | `CompactControlsBrowserlessTest` |
| MOB-25 | A toolbar select | Building it | No label, an icon in its prefix, the label as `aria-label`, and a width counted from its longest item | browserless | `CompactControlsBrowserlessTest` |
| MOB-26 | The storefront, wide then narrow | Crossing 600 pixels | The labelled form with its three steps when wide; the fields in a row of their own, with icons, when narrow | browserless | `CompactControlsBrowserlessTest` |
| MOB-18 | A dialog open in a browser | `driver.navigate().back()` | The dialog is gone and the URL is unchanged | testbench | `BackClosesOverlayIT` |
| MOB-19 | The board, with three details opened one from another | One back | The master is showing, with no detail open | testbench | `BackClosesOverlayIT` |
| MOB-20 | The drawer open on a phone | One back | The drawer is closed and the view did not change | testbench | `BackClosesOverlayIT` |
| MOB-28 | The drawer open on a phone | Following a link in it, then one back | The history is as long as it was with the drawer open, and back lands on the page the drawer was opened over | testbench | `BackClosesOverlayIT` |
| PWA-01 | The application in a browser | Reading the page head and the manifest | The manifest is linked and has the name, a description, icons of 192 and 512 and `standalone` display | testbench | `PwaInstallIT` |
| PWA-02 | A production build | Loading the application | A service worker is registered and its cache holds `offline.html`, its image and the icon | testbench | `PwaInstallIT` |
| PWA-03 | A production build, loaded once, with the network then turned off | Navigating | The offline page renders, in the browser's language | testbench | `PwaInstallIT` |
| PWA-04 | The UI in Spanish | Attaching the shell | The connection indicator's three texts are the Spanish ones | browserless | `ConnectionTextsBrowserlessTest` |
| PWA-05 | The UI in English with the texts set | Switching to Spanish | The three texts are set again, in Spanish | browserless | `ConnectionTextsBrowserlessTest` |
| PWA-06 | A running application | Turning the network off through CDP | The layer is visible, and a click on a button changes nothing | testbench | `OfflineOverlayIT` |
| PWA-07 | The layer showing | Turning the network back on | The layer goes away and the button works again | testbench | `OfflineOverlayIT` |
| PWA-08 | The layer showing | Pressing Tab and Enter | Focus does not move into the page and nothing is triggered | testbench | `OfflineOverlayIT` |
