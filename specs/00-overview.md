# 00 Overview

## What we are building

Bakery 25.3 is a rewrite of the classic Vaadin Bakery starter for Vaadin 25.3. It is a working bakery: an anonymous visitor browses the catalogue and orders online, counter staff take orders and drive them through the kitchen, bakers watch a shared production board, and an administrator manages the catalogue, the people, the invoices and the metrics.

The rewrite exists for two reasons. First, the original starter is a museum: seven Lit templates with `@Id` injection, a presenter layer, an add on data provider, display DTOs full of preformatted strings, a runtime generator that fabricates 20k orders on every boot, no images, no i18n, seven trivial tests. Second, Vaadin 25.3 ships a large batch of new APIs that are best judged inside a real application rather than in isolated snippets.

Every feature here exists because a real bakery would want it. Where a 25.3 API fits that need, the specification names the API. Where it does not, we do not force it.

## Hard rules

1. Nothing is copied from the old Bakery. It is read for behaviour only. No file, no class, no CSS rule is carried over.
2. No Lit or Polymer templates. Every view is Java. The only client side files are the ones Vaadin generates.
3. Signals first. Cross component state is a signal, not a listener chain and not a mutable field read from three places.
4. Every string a user can read comes from a translation bundle. English and Spanish, switchable at runtime.
5. This is the full featured version and it expects a Vaadin Pro subscription. See Licensing below. The test suite still runs with no licence and no OpenAI key, because neither the browser nor a production build is involved in it.
6. A feature is done when its acceptance criteria are checked, `./mvnw verify` is green, and the test cases named in its feature document exist as real tests.
7. No hacks. Where a platform API leaves no reasonable way to do something, the workaround is written plainly, kept small, and reported so it can be deleted when the platform is fixed. A workaround nobody wrote down is a hack.
8. Every workaround is recorded. A missing API, an awkward one, a bug routed around, or something that turned out to be impossible goes into `specs/FEEDBACK-25.3.md`, or into `specs/FEEDBACK-PLATFORM.md` when it is older than this release. Finding these is half the reason this application exists.

## How the work is committed

The specifications are written once, before any implementation, and they land as one commit. Judging them is easier when they arrive whole: a feature document that appears next to the code that implements it is a description, not a specification.

After that, each epic ends in a single commit carrying everything it changed. The implementation, whatever it had to change in shared code, the shell, the theme, the domain, and its tests, all together. An epic split across three commits, one of which leaves the application broken until the next arrives, is not three readable commits: it is one commit with two gaps in it.

What never travels with an epic is the record of the work rather than the product: the build report, the findings for the Vaadin teams, the note for whoever opens the next session. Those are written as things are discovered and committed on their own at the end, so that reading the history of the application is not the same as reading the diary of building it.

## How the work is scheduled

Four passes, and what may happen in each is part of the specification because mixing them is what produces a codebase nobody can review.

| Pass | What happens | What does not |
| --- | --- | --- |
| Specification | These documents, written and validated whole, in one commit | No implementation |
| Implementation | One unattended session per epic order, each epic ending in one commit, tests written with the code | No interactive polish |
| Polish, step one: vibe coding | Interactive, with the dev loop running and a browser open. Behaviour and appearance are argued out view by view and changed in seconds | No tests are run and none are written, even at the cost of a red suite. Stopping to fix a test assertion at this tempo costs more than it saves, and the assertions are argued about while the screen is still moving |
| Polish, step two | Unattended. The specifications are brought up to what the screens now do, the tests are written or repaired, and the gate is green again | No new behaviour |

Observability lands at the end, after the polish passes, because it instruments screens rather than shaping them and instrumenting a screen that is still being redesigned is work done twice.

## Licensing

This is the full featured version and it expects a Vaadin Pro subscription. There is a licence, so a commercial component is the default choice wherever it is the right tool, and choosing a core component in its place needs a reason. What that comes to, so the claim is checkable: `GridPro` edits the catalogue in place, `Crud` owns people and closures, `Dashboard` lays the metrics out, `Charts` draws them, the AI extensions fill the counter order form and answer from the board and the dashboard, and Observability Kit is the production half of epic 13.

Three commercial components are still out, and this is the reason in each case rather than an oversight. Spreadsheet has nothing to do in a bakery that no grid does better. Rich Text Editor loses to Markdown here, because a product description is stored, diffed and rendered as text on a public page, and the specification asks for a live preview of exactly that. Collaboration Kit is replaced by shared signals, which are free, are native to 25.3 and are one of the things this application exists to exercise.

No code here checks a licence, degrades, hides a feature or offers a substitute for one. Vaadin enforces its own terms and does it better than we could: a production frontend build without a licence fails, and development marks what is unlicensed. Our own check would be a second, worse copy of that, in a place with no API to do it properly, and it would double the paths a reader has to hold in their head to understand one screen.

A core only version is the option after the hackathon rather than part of it, and when it is written it will be **a separate branch that replaces classes**, not a profile in this one. That keeps both versions readable: each branch is a whole application that compiles, rather than one codebase with a source root, a factory and an interface for every commercial component. It is not written yet, and nothing in this branch is shaped in advance to accommodate it.

What this rules out, so it is not proposed again: licence probes at runtime, a `commercial` Maven profile in this branch, free fallbacks standing next to commercial components, and any conditional that asks what the machine is allowed to run.

## Actors

| Actor | Authenticated | What they do |
| --- | --- | --- |
| Visitor | no | Browses the catalogue, reads product pages, fills a cart, orders as a guest |
| Customer | no account, holds a tracking link | Follows the order, talks to the bakery, cancels while it is still new, reorders, prints the invoice |
| Barista | role `BARISTA` | Takes orders by telephone, by email and at the counter, edits them, moves them through their states, answers customers |
| Baker | role `BAKER` | Works the kitchen board, claims tickets, marks them ready, watches today at a glance |
| Admin | role `ADMIN` | Manages catalogue, users, locations, closures and invoices, and reads the metrics |

## Phases and epics

Phase 1 is a complete application on its own and fully replaces the old Bakery. Phase 2 epics are independent of each other and can be dropped from the bottom of the priority order without breaking anything.

| Phase | Epic | Size |
| --- | --- | --- |
| 1 | 01 Foundation and build | M |
| 1 | 02 Domain, persistence and dataset | M |
| 1 | 03 Public storefront and catalogue | L |
| 1 | 04 Cart and pickup slots | M |
| 1 | 05 Checkout and order lifecycle | L |
| 1 | 06 Staff order board | L |
| 1 | 07 Admin CRUD | L |
| 2 | 08 Kitchen board and live collaboration | M |
| 2 | 09 Order conversation and attachments | M |
| 2 | 10 Invoicing and printable documents | M |
| 2 | 11 Dashboard and analytics | M |
| 2 | 12 AI | L |
| 2 | 13 Observability and platform events | M |
| 2 | 14 Tests, i18n sweep, docs and demo polish | M |

If time runs out, cut phase 2 from the bottom of this order: 12, 08, 11, 09, 13, 10, 14.

Features 15 and 16 were the two polish passes. Phase 3 moves the application to the next release:

| Phase | Epic | Size |
| --- | --- | --- |
| 3 | 17 Upgrade to Vaadin 25.4.0-rc1, no behaviour change | M |
| 3 | 18 What 25.4 adds, where it earns its place | L |
| 3 | 19 Mobile first and an installable application | L |

Epic 17 is not optional and comes first: epic 18 is built on it. Inside epic 18 the stories are independent, and if time runs out they are cut in this order: CSP, PDF attachments, dictation, diagnostics, the rest.

Epic 19 is built on epic 18 and makes every screen usable on a phone from 320 CSS pixels wide, back close what is open, the application installable, and input blocked while the connection is lost. Its feature document, `features/19-mobile-pwa.md`, shares V15 with feature 03: feature 03 owns the storefront, feature 19 the install, the offline page and the blocking layer.

## Use cases

These are the acceptance tests, written in the language of the actor. Each one is expanded in the feature document that owns it.

### Visitor

| # | Use case |
| --- | --- |
| V1 | Browse the storefront: product cards with photo, price and allergen chips |
| V2 | Search products by name and filter by category |
| V3 | Exclude allergens with a multi select and watch the catalogue narrow |
| V4 | Open a product page and read its markdown description |
| V5 | Add a product to the cart from a card or from the product page |
| V6 | See a cart badge with the item count and the running total on every view |
| V7 | Change quantities and remove lines in the cart |
| V8 | Choose a pickup location |
| V9 | Choose a pickup date, where closed weekdays, holidays and full days are disabled with a visible reason |
| V10 | See which days are closed, and why, inside the calendar |
| V11 | Choose a pickup time inside the opening hours, prefilled with the first of the day |
| V12 | Enter contact details and place the order as a guest |
| V13 | Land on a confirmation page with the order reference and a tracking link |
| V14 | Switch the interface between English and Spanish without losing the cart |
| V15 | Install the application, see a branded offline page when it cannot load, and be stopped by a blocking notice while the connection is lost |
| V16 | Read opening hours and the closure calendar |
| V17 | Log in as staff |

### Customer

| # | Use case |
| --- | --- |
| C1 | Watch the order state change live, without reloading |
| C2 | Message the bakery about the order |
| C3 | Attach a reference photo, by upload or by pasting an image from the clipboard |
| C4 | Cancel the order while it is still new |
| C5 | Reorder the same basket in one click |
| C6 | Open and print the invoice |

### Barista

| # | Use case |
| --- | --- |
| B1 | See today's board grouped by pickup slot |
| B2 | Take an order by pasting what the customer said, or by photographing the note scribbled while they talked, and letting the assistant fill the form |
| B3 | See which fields the assistant filled, with source and confidence, and override any of them |
| B4 | Find an existing customer by typing part of a name, an email or a phone number |
| B5 | Create a customer inline when there is no match |
| B6 | Confirm an order and see the remaining capacity of the chosen slot |
| B7 | Mark an order picked up, which issues the invoice |
| B8 | Mark an invoice as paid |
| B9 | Flag an order as a problem, with the reason recorded in the history |
| B10 | Reply to a customer message |
| B11 | Open the printable invoice |

### Baker

| # | Use case |
| --- | --- |
| K1 | See the kitchen board for today and tomorrow, grouped by slot, updating live for everyone |
| K2 | Claim a ticket or assign it to another baker |
| K3 | Advance a ticket and watch it move on every other screen instantly |
| K4 | Expand a row to read item comments and allergen warnings without changing the selection |
| K5 | See a production summary: units per product for a chosen day |
| K6 | Adjust today's stock per product inline in the grid |
| K7 | Get nudged when a ticket has sat in preparation too long |
| K8 | Ask the assistant which orders on screen are at risk of being late |

### Admin

| # | Use case |
| --- | --- |
| A1 | Manage products, including price, VAT rate, category and allergens |
| A2 | Upload a product photo by drag and drop, by button, or by pasting from the clipboard |
| A3 | Toggle availability and featured with a switch, in the grid and in the editor |
| A4 | Write a markdown description and see a live preview |
| A5 | Manage categories and allergens |
| A6 | Manage pickup locations with their opening hours, one period or two |
| A7 | Declare a closure and see the storefront date picker reflect it |
| A8 | Manage staff users, assign roles, lock and unlock accounts |
| A9 | Browse all orders with a column chooser and multi column sort |
| A10 | Select many orders and confirm or cancel them in bulk |
| A11 | Search invoices, mark them paid, export the result as CSV |
| A12 | Read the dashboard: revenue by day, orders by state, top products, slot utilisation |
| A13 | Ask the assistant a question about the dashboard data and get a chart back |
| A14 | Open a diagnostics view showing session lock contention, RPC traffic and data provider queries |
| A15 | Read Prometheus metrics, Interaction Insights, UI state size, per view JDBC and Web Vitals |
| A16 | Switch between light and dark, and between Lumo and Aura |
| A17 | Open a page listing the running version and every enabled 25.3 feature: the about page, merged into the diagnostics page on 2026-12-03 |

## Glossary

| Term | Meaning |
| --- | --- |
| Order | A basket of products, promised for a date, a time and a pickup location, owned by a customer |
| Order state | `NEW`, `CONFIRMED`, `IN_PREPARATION`, `READY`, `PICKED_UP`, `PROBLEM`, `CANCELLED` |
| Pickup time | When the customer will collect, inside the location's opening hours, every 15 minutes. It tells the bakery when to have the order ready; there is no capacity behind it |
| Lead time | Days a product needs between ordering and pickup. The slowest product in a cart sets the earliest date |
| Closure | A date on which a location does not serve, either a holiday or maintenance |
| Invoice | An immutable snapshot of a picked up order, numbered per year, with VAT broken out |
| Channel | Where an order came from: `ONLINE` when the customer ordered it themselves, and `PHONE`, `EMAIL` or `COUNTER` when a member of staff took it |

## What we deliberately leave out

Ingredients and stock depletion, staff shifts, delivery and routing, payment gateways, customer accounts with login, loyalty and coupons, multi tenancy. Each is a large modelling exercise that adds almost no Vaadin 25.3 surface. See the rejection table in `01-domain-model.md` for the reasoning per item.

Also out of scope: Tailwind (it competes with the Aura work in epic 12), Spreadsheet, Rich Text Editor, Collaboration Kit (shared signals cover it natively and cheaper), Hilla, and native image builds. The reasoning for the three commercial ones is under Licensing. `Crud` was on this list and is not any more: people and closures are built with it.

## 25.3 feature coverage

Every feature lands in exactly one epic. If an epic is cut, this table says what coverage is lost.

| 25.3 feature | Epic |
| --- | --- |
| Aura theme properties, light and dark | 01 |
| URL scheme validation, X-Frame-Options | 01 |
| Coding agent dev loop, `vaadin:install-dev-cli`, `flow-devloop-daemon` | 01 |
| `Element.whenAttached` and `Component.whenAttached` | 01 |
| JSR 303 validation groups in `BeanValidationBinder` | 05, declared in 02 |
| Markdown component with signal binding | 03 |
| Html sanitization with a jsoup Safelist | 03 |
| `Image` as `HtmlComponent` | 03 |
| MultiSelectComboBox change event semantics | 03 |
| PWA | 03 |
| DatePicker disabled dates and weekdays | 04 |
| Date Metadata Provider and `refreshDateMetadata` | 04 |
| DateTimePicker default time | 04 |
| Breadcrumbs, `@RouteParent`, `@DynamicPageTitle` | 05 |
| `UI.triggerAfter` | 05 |
| Grid hidden columns skip data | 06 |
| Grid i18n API | 06 |
| Row details decoupled from `activeItem` | 06 |
| Switch | 07 |
| GridPro inline editing | 07 |
| Modular Upload: `UploadManager`, `UploadButton`, `UploadDropZone`, `UploadFileList` | 07 |
| Clipboard paste of files and images | 07 |
| ComboBox partial match mode | 07 |
| Table, TableRow, TableCell with `bindChildren` | 08, 10 |
| Shared signals with Jackson `TypeReference` | 08 |
| MessageList bubble and one to one variants, attachments | 09 |
| Charts with a free fallback | 11 |
| AI orchestrator, request interception, response metadata, `ToolException`, background execution, per turn session context | 12 |
| Form AI controller, field marker, source tracking, confidence | 12 |
| Grid AI controller, orchestrator reading grid state | 12 |
| VaadinService event bus: session lock, RPC, data provider count and fetch queries | 13 |
| `UI.getLastUpdateSentTimestamp`, undelivered invocation warnings | 13 |
| Observability Kit 5, Interaction Insights, UI state size, per view JDBC, Web Vitals | 13 |
| Browserless multi user and multi window testing | 14 |
| Copilot Kotlin support | 14, the what is running panels of the diagnostics page are written in Kotlin |
| Copilot Test Recorder, FormLayout editor, All Components view | 14, documented in the demo script |

What of that list did not land, as of this pass:

| Feature | State |
| --- | --- |
| Charts with a free fallback | Built the other way round to the plan. `vaadin-charts-flow` is a dependency and the dashboard draws with it, so the free fallback is what is now unused. One Charts bug is reproduced in `specs/issues/` |
| Form AI controller, field marker, source tracking, confidence | Built. The controller fills the counter order form and the marker carries our own popover content. Two of the four do not work and neither is our doing: no model has ever reported a source, and the marker's badge does not open its popover. Both are rows in `FEEDBACK-25.3.md` and both criteria are left unticked |
| Grid AI controller | Built. The board assistant fills a grid of its own from a query over the three guarded views |
| `ToolException` and background execution | Used. Every tool of ours refuses through `ToolException`, and those refusals are what the model corrects itself from: a product the catalogue does not sell, a quantity out of range, a closed or full slot, a pickup the form would not take |
| Clipboard paste | The component is wired into the product editor and the conversation. Proving it needs a real paste event, so it waits on `ClipboardPasteIT` |
| Observability Kit 5 | The profile exists and nothing runs it. Scheduled rather than missing: observability lands after the polish passes, as **How the work is scheduled** says. The diagnostics view is fed by the free service event bus instead, which is the more interesting half and is built |
| X-Frame-Options and URL scheme validation | Never configured explicitly. Whatever Spring Security defaults to is what this application does |
| MessageList attachments | Withdrawn. The composer's upload did not work, so it is removed rather than left on the screen, and `09-conversation.md` records the criterion as not done |

Everything else on the list is in the application and covered. The one arrival since the table was written is the live assistant: `SpringAILLMProvider` ships inside `vaadin-ai-core-flow`, which is free, and epic 12 now wires it.

### 25.3 arrivals no epic claims

The brief asks for all of 25.3, so what is not claimed has to be named, with a decision. Checked against the documentation server's own list of what 25.3 and 25.2 introduced, and against the code, so each row is a fact rather than an impression. An API left out for a reason is a finding; one left out because nobody looked is a gap, and these are the ones nobody had looked at.

| Arrival | Decision |
| --- | --- |
| `RpcInvocationStartedEvent` and its family | Adopted while writing this. The diagnostics view listened on the deprecated `RpcInvocationEvent`, and now counts the started event instead. `NativeTable` was already the new `Table` family everywhere |
| AI `addFieldValueChangeListener` | Taken. A line under the button says which fields the assistant wrote, built from the controller's own events rather than from the model's account of itself, so it survives the first keystroke where the per field marker does not |
| AI conversation history and session persistence | Taken. `AssistantHistory`, one session scoped bean, keyed by the prompt a panel runs: every panel hands its history back at the end of each turn through `getHistory()` and asks for it again through `withHistory()` when it is rebuilt, so leaving a screen and coming back no longer loses the exchange. Text only, because keeping an eight megabyte photograph per turn in the session for the sake of a thumbnail is a trade nobody asked for |
| Grid and chart query validation hooks | Already taken, and the row as first written was wrong. The controllers validate every query they are about to run, and the documented way to opt into the refusal reaching the model is to throw `ToolException` from `DatabaseProvider.executeQuery`, which `BakeryDatabase` has always done. What that class adds on top, three views and nothing else, one statement, `SELECT` only, 500 rows, five seconds, is not something the platform offers |
| `DataFetchObserver` | Measured, and not needed. It exists so that a query a component runs outside a data provider can be reported on the same bus, and every query this application makes already goes through one: resetting the counters and filtering the lazy customer lookup moved them by itself. What the measurement did find was ours: the per caller breakdown attributed every fetch in the application to `PlatformEventRecorder`, because it walked the stack for the first `com.vaadin.bakery` frame and a listener runs inside the listener. The fetch events carry the component, which is why they take one, so the column now reads `Grid` and `ComboBox (filtered)` |
| `DateRange`, DateTimePicker initial position, Grid programmatic scrolling, checkbox style variants, Text Field value change modes | Not needed by any screen as specified. Recorded so that nobody claims coverage of them |
| `InputMode`, `HasAriaRole` | Taken. Every telephone field asks for a telephone keypad and the catalogue's search box for a search keyboard, which is the whole of the difference on a phone at the counter. A product card is an `article`, so a screen reader can offer to skip from one product to the next. `HasAriaDescription` is not taken: nothing here has a description to point a field at that its own helper text does not already carry |
| `SplitLayout` splitter position and its i18n | Out. There is no split layout in the application: the panels are `MasterDetailLayout`, which is the better fit for a board with a detail |
| LangChain4j provider | Out. One provider, the real one, is the rule in `06-ai.md`, and a second wiring proves nothing this application is asking |
| `TemporaryFileUploadHandler` | Out. Both uploads here are in memory by design: a product photo goes to the database and a note photograph goes to the model. Nothing needs a file on disk |
| Geolocation, Fullscreen, Wake Lock, Web Share, Page Visibility, Screen Orientation | Out, and this is the one place where the brief and the application disagree on purpose. A bakery has no use for any of them, and the last line of **What we are building** stands: where a 25.3 API does not fit a real need, we do not force it. Clipboard is the exception and is used |
| Load testing with Playwright | Out of this branch. It is a test tier of its own and the suite already has four |

## 25.4 feature coverage

The application moved to 25.4.0-rc1 in phase 3. The same rule as for 25.3: every 25.4 arrival is either claimed by one epic or named below with a decision. The list was checked against the documentation server's list of what 25.4 introduced, the rc1 release notes, and the rc1 artifacts on Maven Central.

| 25.4 feature | Epic |
| --- | --- |
| Spring Boot 4.2, Node 26, the dependency changes in `vaadin-spring` and `vaadin-bom` | 17 |
| Breadcrumbs and Switch stable, their flags removed | 17 |
| AI classes renamed to `Ai` and `Llm`, `DatabaseProvider` to `QueryExecutor` | 17 |
| `vaadin:install-dev-cli` under the `vaadin` prefix | 17 |
| Grid body cells rendered with Lit, Date Picker calendar DOM, Form Layout labels aside by default | 17, retested |
| `GridContextMenu.setDynamicContentProvider` and `DynamicContentContext` | 17, then 18 |
| Hierarchical menu: `@Menu(parent)`, `MenuConfiguration.getMenuEntriesTree` | 18 |
| `Upload#setCapture` | 18 |
| Multi Select Combo Box select all button and its i18n | 18 |
| `Button#setDisableOnClick(DisableOnClickMode.UNTIL_RESPONSE)` | 18 |
| `LABEL_ASIDE` and Form Layout side labels | 18 |
| `GridMultiSelectionModel#setSelectOnItemClick` | 18 |
| `Button#setDownloadHandler`, `Download.onClick`, `DownloadTarget` | 18 |
| `VaadinSecurityConfigurer.successUrlResolver` | 18 |
| Navigation and request lifecycle events, `getDuration()` on RPC and data events | 18 |
| `MessageInput#setSubmitDisabled` | 18 |
| Browserless `roundTrip()`, `reload()`, upload testers, TestBench test ids | 18 |
| PDF Viewer | 18 |
| Content Security Policy, `warn` mode | 18 |
| `Page#windowSizeSignal`, the window size as a signal, behind the phone, narrow and tablet signals | 19 |
| Declared JavaScript: `@JsDefinition`, `@JsExpression`, `Element#executeJs(Class)`, for the back button, the pointer query and the connection layer | 19 |
| `Column#bindVisible` and `Component#bindVisible`, the admin grids' columns and the board's cards bound to the narrow signal | 19 |

### 25.4 arrivals no epic claims

| Arrival | Decision |
| --- | --- |
| Content Security Policy, `strict` mode | Out for now. It is preview, and it refuses string JavaScript on the server, which the dictation add on uses. Epic 18 runs `warn` and lists what `strict` would refuse, which is what a decision needs |
| `DomEventData`, `DomEventFilter`, `addEventDataPath` | Not needed. No component of ours listens to DOM events directly |
| `Element#addJsInitializer`, `Page#addDynamicImport`, `@JavaScript(type = MODULE)`, `@StyleSheet(layer)` | Not needed. One stylesheet, and the two scripts of feature 19 load through `Page.addJavaScript`, which reaches the routes outside the shell too |
| `ExtendedClientDetails#getZoneId` | Not needed. Pickup times are the shop's local time, which is the time the customer has to be at the shop, whatever their browser says |
| `RouteConfiguration#getUrl` with query parameters, `RouterLink` target and new tab | Not needed by any screen. The absolute tracking URL workaround is about the host, which this does not answer |
| `NativeForm`, `Video`, `Audio`, `Source`, `Input#setAutocomplete` | Out. The login is Vaadin's own form and there is no media in a bakery |
| Null safe converters on `Binder` | Taken only where a form converts by hand today. If none does, nothing is changed and this row says so |
| `HasTextSelection`, `TabSheet#findTabContaining`, `Notification#getText`, heading levels on Dialog, Confirm Dialog and Card | Not needed by any screen as specified |
| `QueryPage` for the grid assistant | Not needed. The grid assistant answers with one page of at most 500 rows by design |
| Keycloak role mapping, `KeycloakOidcUserMapper`, session management through `expiredSessionStrategy` | Out. There is no identity provider; staff log in with the application's own users |
| `failureHandler` on `VaadinSecurityConfigurer` | Not needed. The login view already says what went wrong |
| HTTP range requests on download handlers | Not needed. The largest download is an invoice CSV |
| Charts `ChartFunction` formatters | Not needed. The dashboard sets no formatter. If `strict` is ever taken, this is where a formatter would go |
| LangChain4j provider | Out, as in 25.3: one provider, the real one |
| Copilot: Kotlin view editing, browserless test generation, Component Gallery, optimistic updates | Documented in the demo script, as the 25.3 Copilot features are. `RunningPanels.kt`, the what is running panels of the diagnostics page, is still the Kotlin file that Kotlin editing is tried on |
| Quarkus extension and CDI add on in the Flow repository, Java module path support, Hilla generator in Java | Out. A Spring Boot application with Flow views only |
