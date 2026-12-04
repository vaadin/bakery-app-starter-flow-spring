# Feature 17: Upgrade to Vaadin 25.4.0-rc1

## Overview

The application moves from 25.3.0-beta1 to 25.4.0-rc1 with no change of behaviour. Everything a visitor, a barista, a baker or an admin can do today they can still do, on the same screens, with the same words. What changes is the platform underneath, the names of the AI classes, the feature flags, the deprecated calls, and every workaround that 25.4 makes unnecessary. New behaviour that 25.4 makes possible is feature 18, which starts only when this one is green.

The jump is larger than one minor. The application was pinned to 25.3.0-beta1, never to 25.3 final, so this move also skips 25.3.0-beta2 and the whole 25.3.x line up to 25.3.7. Every "recheck at GA" row in `CHANGELOG-RISK.md` comes due at once, and every open row in `FEEDBACK-25.3.md` is retested here rather than assumed.

The facts below were checked against the 25.4.0-rc1 artifacts on Maven Central, not only against the documentation, which is indexed from 25.4.0-beta3 and lags rc1 in at least two places.

## Behaviour

### Versions

| Thing | From | To | Source |
| --- | --- | --- | --- |
| `vaadin.version` | 25.3.0-beta1 | 25.4.0-rc1 | `vaadin-bom` on Maven Central |
| Spring Boot parent | 4.0.7 | 4.2.0 | `flow-project-25.4.0-rc1.pom` sets `spring.boot.version` 4.2.0, and the rc1 release notes say 4.2 is the supported version. The upgrade guide still says 4.1 or later |
| Java | 21 | 21 | Unchanged |
| Node.js | 24 | 26 | Downloaded into `~/.vaadin` when the installed one is older. The Dockerfile already installs `libatomic1`, which the Node build needs on a slim image |
| browserless test | 1.2.0-beta1, versioned on its own | 25.4.0-rc1, versioned with the platform | Still managed by the BOM, still never hand pinned |
| Observability Kit | 5.0.0-beta1 | 25.4.0-rc1 | `observability.kit.starter.version` in the BOM |
| Kotlin | 2.1.20 | Unchanged unless the Copilot Kotlin editing of 25.4 asks for a newer compiler. Checked when the Kotlin panels of the diagnostics page are first edited through Copilot, not guessed | |

The `vaadin-prereleases` repository stays, because rc1 is a prerelease and the AI and PDF artifacts are resolved through it during the transition.

### The build

- `flow-maven-plugin` in `pom.xml` is removed. It was there because `vaadin-maven-plugin` 25.3.0-beta1 did not expose `install-dev-cli`. The 25.4.0-rc1 plugin descriptor lists `install-dev-cli` among its goals, so `mvn vaadin:install-dev-cli` is the command again, and `CLAUDE.md` and `10-dev-loop.md` say so.
- `vaadin-spring` no longer pulls in Spring MVC, Spring WebSocket or Hibernate Validator. This application depends on `vaadin-spring-boot-starter`, which still adds all three, so nothing is added. A startup without the WebSocket starter would fall back to long polling and log a warning: the smoke test checks the log has no such warning.
- `vaadin-bom` no longer manages Spring Framework, Micrometer or Tomcat. Spring Boot does, so the `observability` profile is built once to prove Micrometer still resolves.
- No `@JsModule` in this application uses a runtime URL, so the change to how those load does not apply. Recorded so that nobody has to look again.

### Feature flags

`src/main/resources/vaadin-featureflags.properties`, `base/RequiredFeatures.java` and the startup report in `base/StartupReport.java` move together, because the startup report refuses to boot with a required flag missing.

| Flag | 25.3.0-beta1 | 25.4.0-rc1 | Action |
| --- | --- | --- | --- |
| `breadcrumbsComponent` | Preview | Stable, the flag is gone | Removed from all three places |
| `switchComponent` | Preview | Stable, the flag is gone | Removed from all three places |
| `aiComponents` | Preview | Gone. The upgrade guide, indexed from beta3, still names it, but in rc1 no module contributes the flag and nothing in the AI jars reads it. Browserless refuses it as unknown | Removed from all three places. Found by the build, not by the documentation |
| `copilotExperimentalFeatures` | Experimental | Still experimental, now also gates Copilot optimistic updates | Stays |
| `pdfViewerComponent` | Did not exist | Preview | Not added here. Feature 18 adds it with the component that needs it |

That leaves `copilotExperimentalFeatures` as the only flag the application sets, and it is now the one `RequiredFeatures` names, so the startup report and its tests still have a flag to watch. `StartupReportTest` restores the properties file byte for byte after it runs, which is a workaround in its own right, and it keeps doing so.

### AI class renames

25.4 renames the AI types from `AI` and `LLM` to `Ai` and `Llm`. Packages and method names do not move. Every occurrence in `assistant/`, `assistant/ui/`, `ordering/ui/DashboardView.java`, `base/CommercialLicence.java` and `src/ai/java/` is renamed, and so is every test that names them.

| 25.3 | 25.4 |
| --- | --- |
| `AIOrchestrator` | `AiOrchestrator` |
| `AIController` | `AiController` |
| `LLMProvider`, `LLMProvider.LLMRequest` | `LlmProvider`, `LlmProvider.LlmRequest` |
| `SpringAILLMProvider` | `SpringAiLlmProvider` |
| `DatabaseProvider` | `QueryExecutor` |
| `FormAIController`, `GridAIController`, `ChartAIController` | `FormAiController`, `GridAiController`, `ChartAiController` |

`BakeryDatabase` implements `QueryExecutor` instead of `DatabaseProvider`, and its guard rails do not change: three views, one statement, `SELECT` only, 500 rows, five seconds, refusals through `ToolException`. `QueryPage`, which lets the grid assistant page through a `QueryExecutor`, is new in 25.4 and belongs to feature 18 if it is taken at all.

Our own class names follow the platform's spelling only where they wrap a platform type by name: `LLMProviderFactory` becomes `LlmProviderFactory`, and `SpringAIAssistantConfiguration` becomes `SpringAiAssistantConfiguration`. Names that are ours alone stay as they are.

One change did not break the build and mattered more: since 25.3.0-beta3, which this application skipped, the form controller walks into composites, so it offered the model the order line and pickup fields that only our tools, with their checks, had written. They are ignored now; see `FEEDBACK-25.4.md`.

Two changes the upgrade guide does not mention broke the build. `AiController.onRequest()` takes a `RequestListener.RequestEvent` now, so `Controllers` passes it on. And `FormAiController.restoreFieldSource` is gone with nothing in its place, removed before 25.3 went final after our own report, so this application only met it by jumping from 25.3.0-beta1, so the code that marked the order lines and the pickup slot as the assistant's work, and the two tests that described it, are deleted; both are rows in `FEEDBACK-25.4.md`.

`AiOrchestrator.Builder#withTools(Object...)` and `LlmProvider.LlmRequest#tools()` are deprecated in 25.4. If the orchestrator wiring uses them, the replacement is named in the epic, or the deprecation is a row in `FEEDBACK-25.4.md` when there is none.

### Deprecations and changed behaviour that touch this code

| Change | Where it lands here | Action |
| --- | --- | --- |
| `GridContextMenu.setDynamicContentHandler` deprecated | `base/ui/ColumnChooser.java` | `setDynamicContentProvider`. The provider also receives the clicked column, which feature 18 may use |
| Two way signal bindings throw without a write callback on `Grid.asSingleSelect().bindValue`, `asMultiSelect().bindValue`, `Checkbox.bindIndeterminate`, `AppLayout.bindDrawerOpened` | None of these is called. The only `bindValue` calls are on fields in `StorefrontView` and all pass a setter | Nothing, and a grep in the epic proves it |
| Grid body cells rendered with Lit: no generated `id` on body cells, out of view lazy columns removed from the DOM | `SmokeIT`, `OrderDetailsBandIT` read the grid | Retested. A selector that relied on a cell `id` moves to the row and column |
| Date Picker calendar: focus and `aria` attributes moved to an inner `.date-button`, `[part~='date']:focus` becomes the `focused` part | `SlotPicker` metadata parts, and any stylesheet that targets a date cell | Retested, and the date part CSS in `styles/` is checked against the new parts |
| Form Layout: labels beside fields without a `FormItem`, a field without a label still reserves the column, buttons start at the label column, the Lumo label column is 128 pixels rather than 112 | Every form built on `FormLayout`: `CheckoutContactView`, `NewOrderView`, `PhoneOrderView`, `ProductEditor`, `UserAdminView`, `ClosureAdminView`, `StorefrontView` | Each screen is looked at in both themes and at 390 and 1280 pixels. A button that moved into the label column is wrapped in a `FormItem`. Nothing is redesigned here: side labels as a choice are feature 18 |
| Custom Field and Date Time Picker: helper and error spacing now match Text Field, the `whitespace` variant does nothing | `SlotPicker` | Any CSS that compensated for the old spacing is deleted |
| `UploadTester` with auto upload off leaves files pending until `startUpload()`, `test(uploadButton)` returns `UploadButtonTester` | No test drives an upload today | Nothing now. `08-testing.md` records the new semantics for the first test that does |
| `DownloadEvent#setFileName` and `AbstractDownloadHandler#inline()` deprecated | `billing/ui/InvoiceListView.java` CSV export | Moved to `DownloadEvent.fileName` or `attachment`, whichever the javadoc names as the replacement |
| `LoginI18n.createDefault` was deprecated in 25.3 and built by hand | `base/ui/LoginView.java` | Rechecked: if 25.4 offers a replacement, the hand built one goes |

### Workarounds, rechecked one by one

Every open workaround is retested on rc1. A workaround that 25.4 makes unnecessary is deleted, and its row in `FEEDBACK-25.3.md` or `FEEDBACK-PLATFORM.md` is marked fixed in 25.4.0-rc1, never deleted. One that is still needed stays, and its row says it was rechecked on rc1. One that a new 25.4 API replaces is replaced in feature 18, which is named.

| Workaround | Where it lives | On 25.4.0-rc1 |
| --- | --- | --- |
| `flow-maven-plugin` for `install-dev-cli` | `pom.xml` | **Removed.** `mvn vaadin:install-dev-cli` installed the 25.4 loop |
| Badge text not shown, web-components#12663 | `styles/base/components.css`, guarded by `BadgeTextIT` | **Removed.** The rule is deleted and `BadgeTextIT` passes on rc1 |
| No `BadgeVariant` for Lumo's primary badge | `base/ui/MainLayout.java` | Retest |
| Camera capture through `setProperty("capture", ...)` | `assistant/ui/PhoneOrderView.java` | Replaced by `Upload#setCapture`, feature 18 |
| `maxFiles(1)` upload button latches | `assistant/ui/PhoneOrderView.java` | Retest |
| `Upload` succeeded listener deprecated, own `UploadHandler.inMemory` | `assistant/ui/PhoneOrderView.java` | Stays: the handler is the documented way, not a workaround of ours |
| Orchestrator takes one controller and no tools of its own, delegating `AIController` record | `assistant/Controllers.java` | Retest after the rename. If 25.4 still takes one controller, the record stays as `AiController` |
| `fill_form` deadlocks on the UI thread, worker plus `UI.access` | `assistant/UiWork.java` | Retest |
| Response listener called without the session lock | `assistant/ui/TurnMeter.java` | Retest |
| Orchestrator `MessageList` renders markdown as text, `setMarkdown(true)` | `assistant/ui/AskPanel.java`, `PhoneOrderView.java` | Retest. The call is harmless if it is fixed, so it stays either way and the row records the answer |
| Invalid tool JSON schema silently dropped | `assistant/PickupSlotTool.java` | Retest |
| Form discovery skips `Composite`, own tools | `assistant/PickupSlotTool.java`, `OrderLineTool.java` | Retest |
| AI source tracking never filled by any model | `assistant/ui/PhoneOrderView.java` | Retest with the live assistant, `live-ai` tag |
| `restoreFieldSource` remembers but shows no marker | `FormFillingGuardrailsBrowserlessTest` | **Gone with the method.** 25.4 removed `restoreFieldSource`, so the code and the tests that used it are deleted |
| `FormAIController` constructor makes a blocking licence call | `base/CommercialLicence.java` | Retest: whether the commercial check still blocks five minutes in the constructor |
| No Spring AI `ChatModel` to `LLMProvider` auto configuration | `src/ai/java/.../SpringAIAssistantConfiguration.java`, `assistant/LLMProviderFactory.java` | Retest |
| `GridAIController` fails on a SQL `TIME` column | `schema-h2.sql`, `schema-postgresql.sql` | Retest |
| `peek()` throws on a computed signal, untracked accessors | `ordering/CartSignals.java`, `CheckoutState.java` | Retest |
| A signal binding cannot be rebound, bind once flag | `base/i18n/Translations.java` | Retest |
| `SignalOperation.result()` never completes in browserless, `@DirtiesContext` | The classes that write to shared signals | Retest, then feature 18 tries `roundTrip()` |
| Browserless navigation takes no query parameters | `CatalogueUrlStateBrowserlessTest`, `TrackingBrowserlessTest` | Retest |
| `@WithMockUser` unreliable, `@BeforeEach` login | `TestLogin.java` | Retest |
| `@VaadinSessionScope` cannot be injected into tests | `CartBrowserlessTest.java` | Retest |
| Browserless menu is the anonymous one | moved to `SmokeIT.java` | Retest |
| Markdown invisible to browserless | `InvoicePrintBrowserlessTest.java` | Gone: the print page and its test were removed |
| Context menu items cannot be exercised browserless | `base/ui/ColumnChooser.java` | Retest with the 25.4 testers |
| Header component outside the browserless tree | `ColumnVisibilityBrowserlessTest.java` | Retest |
| `Query` with null sort orders throws | `BoardFilteringBrowserlessTest.java` | Retest |
| `FeatureFlags.setEnabled` rewrites the properties file | `StartupReportTest.java` | Retest |
| TestBench proxy hides CDP | `InvoicePrintIT.java` | Gone: the print page and its test were removed |
| No absolute route URL, built from `VaadinServletRequest` | `ordering/ui/CheckoutDoneView.java` | Retest. `RouteConfiguration#getUrl` with query parameters is new, but it still answers a relative URL, so the absolute part probably stays |
| `EmailField` swallows the validation message | `base/ui/Fields.java` | Retest |
| Runtime stylesheet order is unstable | `styles/themes/bakery.css` | Retest |
| Remove and re add of the same stylesheet URL is lost | `base/ui/MainLayout.java`, `ThemeBinding.java` | Retest |
| A runtime theme does not reach shadow roots | `ordering/ui/OrderBoardView.java` | Retest |
| Header cells can only be joined on the top row | `catalogue/ui/ProductAdminView.java` | Retest |
| `getPageHeader` passes no route parameters | `catalogue/ui/ProductPageTitle.java` | Retest |
| A `PageTitleGenerator` bean takes over the whole application | `catalogue/ui/ProductPageTitle.java` | Retest |
| Charts ignore the theme, `setStyledMode(true)` | `ordering/ui/DashboardView.java` | Retest |
| Static CSS `@import` blocked by security, `/styles/**` permitted | `base/security/SecurityConfiguration.java` | Retest |
| Deprecated `VaadinIcon.MOON_O`, `MOON` used | `base/ui/AppearanceSettings.java` | Nothing to retest, recorded |
| `CrudI18n.createDefault()` deprecated | `ordering/ui/ClosureAdminView.java`, `people/ui/UserAdminView.java` | **Replaced** by a fresh `CrudI18n` with the delete confirmation built by hand. Checked in the browser: the confirmation shows our texts |
| No `Grid.bindItems`, an effect calls `setItems` | the boards | Retest |
| `AppLayout` content shifts on cold load | `KitchenSummaryOverlayIT.java`, `BrowserIT.java` | Retest |
| CSS grid inside `VerticalLayout` collapses | `styles/` | Retest |
| Hibernate Validator messages are English | `ValidationMessages.properties` | Retest |
| `DownloadHandler` runs unlocked | `billing/ui/InvoiceListView.java` | Retest |
| Stale service worker | manual clearing | Retest with the redesigned offline page |
| Dev loop compiles Java only, Kotlin needs a restart | `RunningPanels.kt` | Retest, and the timing table in `10-dev-loop.md` is measured again |
| Dev loop compiles without `-parameters` | `./mvnw clean verify` after a session | Retest |
| Dev loop does not find the JBR under `~/.vaadin/jdk` | Tooling | Retest |
| A new bean hot swaps as stable but is not registered | Restart | Retest |
| A runtime stylesheet is not pushed by the dev loop | Reload | Retest |

### References to 25.3 outside the specifications

- The version string moves in `CLAUDE.md` (stack table), `README.md`, `REPORT.md` and `DEMO.md`. Comments that say "in 25.3" about behaviour that 25.4 still has stay true and are left alone. Comments that point at a `FEEDBACK-25.3.md` row stay, because the row is still where the finding lives.
- Agent instructions that pin documentation queries to `vaadin_version: "25.3"`, in `CLAUDE.md` and `.claude/commands/story/implement.md`, move to `"25.4"`.
- The application keeps its name, Bakery 25.3. It is the name of the hackathon this was built for, not a version claim, and the diagnostics page reads the real version from `Version.getFullVersion()`.
- The dev loop skill files under `.agents/skills/vaadin-devloop/` and `.claude/skills/vaadin-devloop/` are written by the install goal. They are regenerated with the 25.4 install rather than edited by hand.

## Edge cases

| Scenario | Behaviour |
| --- | --- |
| A machine without Node 26 | The first build downloads it into `~/.vaadin` and says so. Nothing is installed globally |
| The v-herd image | Builds with Node 26 downloaded by the plugin. `libatomic1` is already installed in the build stage, which is what Node needs there |
| A flag removed in 25.4 still present in the properties file | Harmless for the platform, but the startup report lists every flag it reads, so it would show a flag that no longer exists. It is removed rather than left |
| A workaround whose retest is inconclusive | It stays, and the row says what was tried |
| A 25.4 behaviour change makes a screen look different although nothing was meant to change | It is fixed back to how it looked, unless the new look is what the platform intends, in which case the screen follows the platform and the change is recorded here |

## Acceptance criteria

### AC1: The build is on 25.4.0-rc1
- [x] `vaadin.version` is 25.4.0-rc1 and the Spring Boot parent is 4.2.0
- [x] `flow-maven-plugin` is gone and `mvn vaadin:install-dev-cli` installs the dev loop
- [x] `./mvnw verify` is green on the default profile with no licence, no OpenAI key and no network. Run with an empty `user.home` for the tests, so no key file was found, no `OPENAI_API_KEY`, and Maven offline: 387 tests, 8 skipped by design because they need the commercial controller
- [x] `./mvnw verify -Pit` is green
- [x] The `observability`, `postgres` and `production` profiles build

### AC2: Flags and names follow the platform
- [x] `breadcrumbsComponent` and `switchComponent` are gone from the properties file, `RequiredFeatures` and the startup report
- [x] No class in the application names an `AI` or `LLM` platform type
- [x] `BakeryDatabase` is a `QueryExecutor` and keeps every guard rail it had

### AC3: Nothing a user sees has changed
- [ ] Every screen renders in Aura and Lumo, light and dark, at 390 and 1280 pixels, with no new overflow and no control moved into the label column
- [ ] Every `FormLayout` screen keeps its labels where they were

### AC4: Every workaround has an answer
- [ ] Every row of the recheck table above says removed, still needed, or replaced in feature 18
- [ ] Every row of `FEEDBACK-25.3.md` and `FEEDBACK-PLATFORM.md` that 25.4 fixes is marked fixed in 25.4.0-rc1, not deleted
- [x] Every new finding is a row in `FEEDBACK-25.4.md`

### AC5: The deployment still works
- [ ] `python3 vherd.py check` builds and starts the image under 512 MB
- [ ] After the push, v-herd serves the application with product photographs, and logout returns to the application root

### Still open

Epic 17 is built. What is not done:

- AC3 was walked at 1280 pixels on the counter order, the user editor with its delete confirmation and the product editor, and at 390 on the closures and the counter order with no overflow. Not in both themes, and not on the checkout contact form.
- AC4: the rows marked in bold in the recheck table have their answer. Every other row is still in place and was not retested on rc1, only carried by the suite passing.
- UPG-02, the push fallback warning, is not asserted. UPG-04 is covered by `SmokeIT` passing, which does not measure the label column.
- The dev loop timings in `10-dev-loop.md` were not measured again.
- `OrderDetailsBandIT` failed on rc1 for a reason that was ours: it counted order lines, and the date shifted dataset put an order with one line first. It now counts every box in the band.

## Test cases

The existing suite is the test of this feature: a migration that changes no behaviour is proven by every test that already exists passing unchanged. The rows below are the ones that check the migration itself.

| Id | Given | When | Then | Tier | Verified by |
| --- | --- | --- | --- | --- | --- |
| UPG-01 | The application on 25.4.0-rc1 | Starting it | The startup report lists `aiComponents` and `copilotExperimentalFeatures` and no flag that 25.4 removed | browserless | `StartupReportTest` |
| UPG-02 | The application on 25.4.0-rc1 | Starting it | No warning about push falling back to long polling | browserless | `StartupReportTest` |
| UPG-03 | The badge text rule deleted from `components.css` | Rendering the cart badge | The count is visible | testbench | `BadgeTextIT` |
| UPG-04 | Every screen with a `FormLayout` | Rendering at 390 and 1280 pixels | No button sits in the label column and nothing overflows | testbench | `SmokeIT` |
| UPG-05 | The order board with row details | Opening a row | The details band renders with Lit rendered cells | testbench | `OrderDetailsBandIT` |
| UPG-06 | The specifications | Building | Every test class a feature document names exists | browserless | `SpecConsistencyTest` |
