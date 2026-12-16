# 05 Theming, responsive and PWA

The old app used `@Theme("bakery")`, a `themes/` folder, eight per component CSS files and a `shared-styles.js` imported by every Lit element. None of that survives.

## Prose inside a panel

Help text in a panel runs in one column and each paragraph takes the panel's width. No reading measure, and no columns.

The measure is the right instinct in a document and the wrong one here: a `max-width` of 60 characters in a panel that spans the row wraps every line at half of it, which reads as text that was truncated rather than text that was set. Flowing the same paragraphs into two columns uses the width and reads as a magazine, which is worse in the middle of a panel of numbers. Both were tried on the diagnostics screen, in that order, before landing on the plain answer.

Commands are the exception. They sit in a `pre` that scrolls rather than wraps and selects whole on one click, because a command with a line break pasted into the middle of it is a broken command.

## Four variants, chosen at runtime

The theme selector in the header offers each theme twice:

| Variant | What loads |
| --- | --- |
| Bakery (Aura) | Aura plus `styles/themes/bakery.css` |
| Bakery (Lumo) | Lumo plus `styles/themes/bakery.css`, the default |
| Default (Aura) | `Aura.STYLESHEET` and nothing else |
| Default (Lumo) | `Lumo.STYLESHEET` and nothing else |

The label names the palette first and the theme in brackets, because the palette is the thing being chosen and the theme is which one it sits on. The default variants exist so each theme can be seen as itself. An application that paints over both is an application that cannot answer "which theme do we prefer", which is the question worth asking during a hackathon on the release that introduced the second one.

- No theme is declared on the application shell. The shell loads exactly one at runtime, so neither theme leaks into the other.
- Only the two bakery variants add the palette, and that stylesheet sets colour and nothing else.
- The choice, and the light or dark scheme, live in a `@VaadinSessionScope` bean. In the layout they were lost on every navigation, which is not a preference.
- Remembered in two places, and the order matters: a signed in person's row wins, because it follows them to another machine, and the browser's `localStorage` answers for everybody else. Without the browser half, logging out destroyed the session and the page jumped back to the factory theme, and a visitor who never signs in could not keep a choice at all. Reading the browser is a round trip, so the first paint is the default and the stored value arrives just after.
- The selector is single choice. A checkable menu item does not clear its siblings, so the handler does it: without that it reads as a set of checkboxes and lets somebody appear to pick two themes at once.

Application stylesheets are written against the shared `--vaadin-*` tokens rather than either theme's own names, which is why the same CSS looks right under both. The one exception is the accent colour, which has no shared name and therefore lives only in the palette.

## How styles are loaded

- No `themes/` folder, no `@CssImport`, no `@Theme`.
- `Application` declares the Lumo stylesheets plus `@StyleSheet("styles.css")`.
- CSS lives under `src/main/resources/META-INF/resources/`. `styles.css` contains nothing but `@import` lines, one per view or component file.
- Files: `base/layout.css`, `base/typography.css`, then `views/<view-name>.css` and `components/<component-name>.css`.
- Every view sets its own class name and its stylesheet scopes everything under it, so no rule leaks.
- A stylesheet styles only our own elements, or a Vaadin component through its documented public surface: the theme properties (`--vaadin-*`, `--lumo-*`, `--aura-*`) its styling page lists, and its documented parts and state attributes. Never an undocumented internal custom property, and never `!important` against a component's own styles or the inline size it writes. Where a component has a Java API for the thing, its size, its overlay size, its editor position, the API is used, bound to a signal when it depends on the device. Anything that cannot be done that way is a row in `FEEDBACK-25.4.md`, not a rule.

## The palette

The bakery identity is declared once as `--bakery-*` tokens and mapped onto both themes, so the caramel accent and the warm paper survive a theme switch. Customisation is done with style properties, not with selectors into shadow parts.

```css
html {
  --aura-accent-color-light: #b4541f;
  --aura-accent-color-dark: #f0a06a;
  --aura-background-color-light: #fbf7f2;
  --aura-background-color-dark: #16130f;
  --aura-base-radius: 8;
  --aura-base-size: 20;
  --aura-contrast-level: 2;
  --aura-font-family: var(--aura-font-family-system);
}
```

Rules that keep light and dark honest:

- Customise with the `-light` and `-dark` suffixed properties. Apply with the unsuffixed one.
- Any colour that is not an Aura property uses `light-dark()`, never a hard coded pair.
- Dark mode goes through `Page.setColorScheme`, not a theme attribute. Aura follows the CSS colour scheme, and so does every `light-dark()` value in our own stylesheets, which is why one call is enough here: setting `theme="dark"` on the body, which is what the Lumo era examples show, changes nothing under Aura and fails silently.
- Plain Lumo is the other way round, measured rather than assumed: `theme="dark"` darkens it, background `rgb(35, 51, 72)`, and the colour scheme alone moves the text colour and leaves the background where it was. Our Lumo variants look right because our own stylesheets paint the page from `light-dark()` values, not because Lumo followed the scheme. An application that ships plain Lumo and only sets the scheme gets light text on a white page. Both mechanisms exist, they are not equivalent, and that is one of the reports this build produced, linked from `README.md`.
- Prefer built in component variants before writing CSS. Aura ships more of them than Lumo did, including the theme neutral `ERROR` and `SUCCESS` variants on ProgressBar and the reverse variant on Checkbox.

The palette is a bakery: warm off white paper, a burnt caramel accent, deep brown ink. Dark mode is not a colour inversion, it is a night bakery: near black background, warmer accent, lower contrast on large surfaces.

## Building blocks

Three classes carry most of the layout, defined once in `base/layout.css`:

| Class | What it is |
| --- | --- |
| `.page-block` | Full width. A `VerticalLayout` aligns its children to the start, so a plain block shrinks to its content and leaves the page looking half empty. Saying it once beats every view rediscovering it |
| `.panel` | One card: surface, radius, hairline, shadow, and table styling inside it |
| `.page-grid` | As many columns as fit, never narrower than the content needs |

Before these, five views had each defined their own panel with five slightly different shadows, and two pages were bare tables stacked in a column.

## Layout and motion

- Layout is CSS grid and flex with Aura spacing properties. Utility classes from `LumoUtility` are used for one off spacing, never for a whole layout.
- The storefront is a responsive card grid: four columns wide, two on a tablet, one on a phone, driven by CSS, not by Java.
- Structural changes that CSS cannot express react to `Page.windowSizeSignal()`. That is how the order board switches from a table to stacked cards, and how the checkout stepper collapses.
- Motion is limited to state transitions that a user caused: a card lifting on hover, a row flashing when a shared signal updates it, a badge counting up. Everything respects `prefers-reduced-motion`.

## Mobile

The bakery is used on a phone at the counter and by customers on the street. Every screen works from 320 CSS pixels wide, a phone at 200% zoom, up to a desktop, in portrait and landscape. `features/19-mobile-pwa.md` is the full behaviour and owns the breakpoints. A phone is `AppLayout`'s own touch optimised condition, `(pointer: coarse) and (max-width: 800px) and (min-height: 500px)`, the one under which it moves the bottom bar to the bottom, so the bar, the compact header and the full screen overlays switch together and the application never overrides the layout. A tablet is up to 1024 wide when it is not a phone. Content reflows on the width alone, whatever the pointer: narrow is under 600 pixels, so a desktop zoomed to 400% gets the board's cards as a phone does. `base/ui/Viewport.java` turns the window size and the pointer into the `phone()`, `narrow()` and `tablet()` signals every view binds to, the shell to `phone()` and the content to `narrow()`, and the stylesheets write the phone's media query out. CSS layouts of our own answer to their container's width instead, through container queries.

| Surface | Behaviour on a small screen |
| --- | --- |
| Shell | Brand icon, view title, cart badge and one user menu that holds theme, dark mode and language. A drawer toggle at the start of the header, and a bottom bar of up to four icon destinations per role, gone when the height drops under 500 pixels, an open keyboard or a phone on its side, because `AppLayout` keeps it at the top there. Safe areas respected |
| Overlays | Full screen, through `Dialog.setWidth` and `setHeight` and `MasterDetailLayout.setOverlaySize` bound to the phone signal. Back closes the topmost one, and moving between details replaces the history entry |
| Storefront | Single column cards, a filter bar that scrolls away with the list on a phone and sticks on a wider screen, filter selects sized to their items with a prefix icon instead of a long label |
| Cart and checkout | Full width steps, auto responsive forms with labels above the fields, the primary action pinned to the bottom. A basket line becomes three lines under 44rem of basket, a container query, so large text reflows it as a narrow screen does |
| Order board | Cards instead of a grid on a narrow screen, each card showing slot, customer, state and total |
| Kitchen board | One column per state becomes a horizontally scrolled, snapped row of columns, touch targets at least 44 pixels. Under 500 pixels high, a phone on its side, the three columns share one row at the full height there is |
| Admin | Two or three columns per grid on a narrow screen, the rest in the row's details. Read and simple edits work, and the product grid, the one edited in place, says that editing many rows is a desktop feature |
| Toolbars | Icon buttons with a tooltip, text from tablet width up |

Touch targets never go below 44 pixels, in Lumo and in Aura. Nothing depends on hover to be discoverable. Large text, the root at 200% with the WCAG 1.4.12 text spacing on top, pushes nothing past the window. Zoom is never limited and the orientation is never locked. The page never scrolls sideways, except inside a data table and the kitchen row.

A multiple choice from a short list, the storefront's allergen filter, opens its list on the first tap of a touch screen, not the keyboard: the field carries the `list-first` class, whose toggle button covers the field while the list is closed. A second tap on the input, with the list open, is how somebody types. Scoped to `(pointer: coarse)`. The component has no option for it; the styling is Jouni Koivuviita's suggestion in vaadin/web-components#13708.

## PWA

- `@PWA(name = "Bakery", shortName = "Bakery", description = ..., display = "standalone", offlinePath = "offline.html", offlineResources = { "images/products/sourdough-loaf.webp", "icons/icon.png" })` on the application shell. `startPath` stays empty: the landing page sends each role to its own screen.
- `@Viewport("width=device-width, initial-scale=1, viewport-fit=cover")`, so the safe area insets are real on a phone with a notch.
- Icons generated from one 512 pixel source, with the hat inside the maskable safe area so a round launcher does not crop it. The manifest cannot declare it maskable yet: `@PWA` has no way to say so, a row in `FEEDBACK-25.4.md`.
- The source is `META-INF/resources/icons/icon.png`: the previous starter's chef's hat, white on the accent, `#b4541f`, rather than its blue. The manifest's `background_color` and `theme_color` are that accent too, so the splash screen and the system bar of an installed app match the icon. The icon's background is that colour flat, with no gradient or highlight: on the splash screen the icon sits on the manifest's colour, and any shade of difference shows as a square.
- The same icon sits beside the application's name at the top of the drawer, 28 pixels square with rounded corners, from the `icons/icon-96x96.png` Vaadin generates, named relatively so it is found under a proxy prefix. It is hidden from screen readers: the name beside it says the same.
- The offline page is self contained: inline CSS, one image, the opening hours, the phone number, its text in English and Spanish chosen from the browser's language, and a listener that reloads when the connection returns. The hours and the number are written into the page, because a page served when the server is unreachable cannot ask it.
- While the application is running, a lost connection covers the screen with a layer that blocks pointer and keyboard, with a translated message, and lifts by itself on reconnect. The layer is our own native modal `<dialog>`, opened from Flow's public connection state store; the connection indicator itself is not restyled. The old application's layer let clicks through.
- `PwaInstallIT` verifies the manifest, the service worker registration in production mode, the precache and the offline page. The last two need a production server: `./mvnw verify -Pit -Dit.production=true -Dit.test=PwaInstallIT -Dtest=NoSuchTest -Dsurefire.failIfNoSpecifiedTests=false`; in an ordinary `-Pit` run they are skipped with that message. `OfflineOverlayIT` verifies the blocking layer.

## Accessibility

Not a separate epic, a rule everywhere.

- Every grid sets `GridI18n` so selection checkboxes and sorters are announced properly.
- Dialog, Popover, Badge and Card use `HasAriaRole`. Fields use `HasAriaDescription` for their helper text. Tooltips choose between label and description with `AriaLinkMode`.
- Login and Accordion set an explicit heading level so the page outline is sane.
- Colour never carries meaning alone. Order states pair a colour with a label and an icon.
- Contrast is checked in both schemes with the Aura contrast level, and the checklist in `08-testing.md` includes an axe pass per view.

## Product photographs

Forty eight photographs, 640 by 480, WebP, all opaque: none of them carries an alpha channel, and none is letterboxed. Five were shot on a white or near white background, one of them pure 255, and on a white card those had no edge at all and read as though the image had failed to load.

So a photo is not flush with the card edge. It sits inside a tinted frame, inset by a quarter of the gap unit and rounded, which gives every photograph a boundary whatever it was shot against. It costs a few pixels of image and it is the difference between a catalogue and a list of floating shapes.
