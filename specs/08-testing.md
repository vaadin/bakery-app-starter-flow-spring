# 08 Testing

The old app had seven unit tests about date formatting and five TestBench classes. This one treats tests as the definition of done: every acceptance criterion in a feature document is a real test, and every feature document names the class that proves it.

One pass is exempt, by design rather than by drift. During a vibe coding step no test is run and none is written, as **How the work is scheduled** in `00-overview.md` sets out: the screens are still moving, and an assertion argued about while the layout changes is written twice. The suite is expected to be red at the end of such a step, and the unattended pass that follows it repairs the assertions, writes what the new behaviour needs, and puts the gate back to green before anything else is claimed. Definition of done is measured at the end of that pass, never inside the interactive one.

## Tiers

| Tier | Artifact | Suffix | Runs with | Owns |
| --- | --- | --- | --- | --- |
| Unit | JUnit 6 | `*Test` | `mvn test` | Money and VAT arithmetic, state machine, slot computation, invoice numbering, sanitization, the mock provider |
| Browserless | `browserless-test-junit6`, version from the BOM | `*BrowserlessTest` | `mvn test` | Everything reachable through the component API: routing, security, binder and validation, signals, grid contents, multi user state |
| End to end | TestBench, profile `it` | `*IT` | `mvn verify -Pit` | Only what needs a real browser. The profile starts the application on port 8081, runs every `*IT` against a local Chrome and stops it again. Surefire never sees these, because `*IT` does not match its default includes, so the ordinary gate needs no browser |
| Live model | JUnit tag `live-ai` | `*Test` | `mvn test -Pai -Dsurefire.excludedGroups=` | The one test that leaves the machine. `LiveAssistantTest` proves the assistant really reaches OpenAI, which no mock can. Excluded from every default run |

Browserless testing is free since 25.1 and needs neither a browser nor a servlet container, which is why it carries the bulk of the suite. `browserless-test` was versioned independently of the platform up to 25.3 and is versioned with it from 25.4. Either way it is never hand pinned.

What 25.4 changed for the tests:

- `roundTrip()` runs pending `UI.access` tasks, and `reload()` simulates a browser reload. Epic 18 uses them where they replace a workaround.
- Upload has testers of its own: `UploadButtonTester`, `UploadDropZoneTester`, `UploadFileListTester`. `test(uploadButton)` returns an `UploadButtonTester`, so a `ButtonTester<Button>` variable does not compile. With auto upload off, `upload()` leaves a file pending until `startUpload()`, and `removeFile(String)` removes the most recent file with that name.
- The Kotlin extension functions are gone. The about view's test calls the helpers as plain functions.
- TestBench finds elements by test id with `withTestId()` and `testId()`. A new IT uses them rather than an attribute selector.
- `SelectElement.getItems()` no longer opens the popup: `openPopup()` first.

## What an assertion has to prove

A test that passes for the wrong reason is worse than no test. Two rules, both learnt the hard way here.

A grid assertion on columns alone proves nothing. `grid.getColumns()` answers after `addColumn`, whether or not any data was ever fetched, so a test that counts columns passes against a grid that renders nothing. Assert through the data view: the item count, and the value of a cell.

A component that another component holds is not in the tree the finder walks, so an empty `find()` is not evidence that the component is missing. Check `specs/issues/projects/14-browserless-find.zip` before believing one.

## The boundary

Browserless owns routing, security annotations, form validation, signal propagation, service and data logic, grid contents through the data view, dialogs, and multi user or multi window state.

TestBench owns, and this list is closed at about ten classes:

| IT class | Why it needs a browser |
| --- | --- |
| `UploadDropZoneIT` | Real drop events on the drop zone |
| `ClipboardPasteIT` | Real clipboard paste of an image |
| `GridProEditIT` | Cell editing behaviour |
| `DatePickerMetadataIT` | Rendering of disabled days and custom part names in the calendar overlay |
| `PwaInstallIT` | The manifest, service worker registration in production mode, the precache and the offline page with the network off |
| `ChartsRenderIT` | Charts actually draw |
| `AuraDarkModeIT` | Both colour schemes render and contrast holds |
| `KitchenBoardPushIT` | Two real browsers watching one shared signal |
| `PageTitleIT` | That the tab and the breadcrumb trail read the route's own title. A `PageTitleGenerator` bean overrides every route, and the browserless tier cannot see it: it resolved the right titles while the browser showed the application name on every page |
| `SmokeIT` | Login, storefront, order, board, in one pass |
| `KitchenSummaryOverlayIT` | Whether opening the production summary takes width from the board. Only a real layout can answer it |
| `OrderDetailsBandIT` | Whether the item tiles in an expanded row reflow to the width of the table rather than the window. A layout question, not a component one |
| `ColdLoginThemeIT` | Whether the first page anybody sees has a theme. The stylesheet is added at runtime, so only a cold load in a browser can answer it |
| `InvoiceCsvExportIT` | Whether a file is actually downloaded, which is a response the server never sees the end of |
| `DashboardLayoutIT` | Whether a widget spans the columns it should, and stops spanning when the screen narrows |
| `DiagnosticsLayoutIT` | Whether panels share a row and a height |
| `UserAvatarIT` | Whether the header shows the person. The avatar sits inside a MenuBar item, where browserless `find` cannot see it |
| `MobileReflowIT` | Whether any route, as any role, spills sideways at the five phone and tablet sizes of the sweep, or at 200% text with the WCAG text spacing, whether every target is 44 pixels in Lumo and in Aura, and whether the kitchen keeps its columns tall on a phone on its side. Only a real layout has a scroll width and a bounding box |
| `BackClosesOverlayIT` | Whether the browser's back button closes an overlay and leaves the URL alone, whether details replace rather than push, and whether a link followed from the open drawer takes the drawer's entry. The history lives in the browser |
| `OfflineOverlayIT` | Whether the layer over a lost connection really eats clicks and keys. The network is turned off through CDP |

Fifteen of the twenty in this table are written. Five that are not are `ClipboardPasteIT`, `DatePickerMetadataIT`, `GridProEditIT`, `KitchenBoardPushIT` and `UploadDropZoneIT`, and they need a gesture rather than an assertion: a real drop, a real paste, a double click that a synthesised event does not reproduce, and a second browser. Of the two that arrive with epic 19, `MobileReflowIT` is written, with the two rows that belong to US-19.4 disabled until that story, and so is `OfflineOverlayIT`, which turns the network off through CDP; the epic also wrote `BackClosesOverlayIT` and `PwaInstallIT`. Two of `PwaInstallIT`'s three tests need the service worker, which exists only in production mode, so they are skipped with a message unless the run says `-Dit.production=true`, which starts the same application from the production bundle the ordinary build makes. `SpecConsistencyTest` holds the unwritten ones by name and insists every other named class exists.

If a proposed IT is not on this list, it belongs in the browserless tier or the list changes deliberately in this document.

None of them is written. The list is a design decision about where the boundary sits, and it has held: everything else landed in the browserless tier, which is why that tier carries 218 tests. What is missing is the profile and the twelve classes, and until they exist the boundary is a claim rather than a result. `SpecConsistencyTest` knows this and keeps the list honest, so a class named here cannot be quietly forgotten.

## Multi user tests

The kitchen board and the order conversation are the reason `BrowserlessApplicationContext` exists. The pattern, from the showcase:

```java
try (BrowserlessApplicationContext app = SpringBrowserlessApplicationContext.createSecured(ctx, "com.vaadin.bakery");
     BrowserlessUserContext ana = app.newUser("ana@bakery.test", "BAKER");
     BrowserlessUserContext luis = app.newUser("luis@bakery.test", "BAKER");
     BrowserlessUIContext anaWindow = ana.newWindow();
     BrowserlessUIContext luisWindow = luis.newWindow()) {
    ...
}
```

Two rules learned the hard way: close windows before users and users before the application context, and call `runPendingSignalsTasks()` after mutating a shared signal from another session before asserting on the observing side.

## Determinism

| Source of flakiness | Rule |
| --- | --- |
| Wall clock | A `Clock` bean everywhere. `demo.shift-dates=false` and a fixed `demo.today` in the test profile |
| Random data | The dataset is seeded and static. Tests never generate their own orders unless the test owns them |
| The assistant | There is one provider and it is real, so every default run has no model at all. What the default run asserts is the half that needs none: the policy, the meter, the tools and their guardrails, the read only database. The turns that need a model are tagged `live-ai` and excluded |
| Sleeps | Forbidden. No `Thread.sleep` anywhere in the suite |
| Test order | Each test creates and cleans its own data. `@DirtiesContext` only where a shared signal makes it necessary |

## Natural language test cases

Every feature document ends with a table in this shape, and it is the contract between the specification and the code:

| Id | Given | When | Then | Tier | Verified by |
| --- | --- | --- | --- | --- | --- |
| CART-03 | A cart with two croissants | The visitor sets the quantity to zero | The line disappears and the badge shows the remaining count | browserless | `CartBrowserlessTest` |

The `Verified by` column names a real class. A CI check parses every feature document and fails the build when a named class does not exist. That single check is what keeps agent written code and specifications from drifting apart.

## Coverage

The interesting number is that every acceptance criterion has a test, and that is what `SpecConsistencyTest` enforces: every class named in a feature document exists, and the ones that do not are listed by name rather than passed over.

JaCoCo holds a floor rather than a vanity number: 70 percent of lines, failing the build, measured over everything except `**/ui/**`. The views are excluded because a view is exercised by a browser, and counting them would measure how much of the application has a browser test, which is the question the `IT` list answers. The suite sits at 77 percent.

## Tests that cannot run everywhere

Three gates, and each one names itself in the test report rather than being silently absent.

| Gate | What it protects | How it is written |
| --- | --- | --- |
| `live-ai` tag plus `OPENAI_API_KEY` | Tests that really call a model | `@Tag("live-ai")` and `@EnabledIfEnvironmentVariable`, excluded by `surefire.excludedGroups` |
| A commercial key on the machine | Tests that assert on a commercial component | `@EnabledIf("com.vaadin.bakery.base.CommercialLicence#isPresent")`, on the class or on the one method |
| A browser | The `IT` tier | The `it` profile, which is not the default |

The live tests run in a second job of the same workflow, after the gate and only if the gate passed, with both secrets and one rerun of a failing test. That rerun is not there to hide flakiness: it separates a model that was unlucky from a schema description that is wrong, and the second kind fails twice. The gate job never reruns anything.

In CI the commercial key comes from the `TB_LICENSE` secret, which the workflow writes into `~/.vaadin/proKey` before the build. Without the secret, on a fork for instance, the step is skipped and the run still passes with those tests reporting themselves as skipped.

The commercial gate is not a preference. `FormAIController` validates its licence inside its own constructor, over HTTP, and with no key that call blocks for five minutes and then throws, so a view that builds one fails and every test that opens that view fails with it. `CommercialLicence` answers the cheap half of the question from a file, the view skips the controller when there is no key, and the tests that need it skip themselves. Without that, `./mvnw verify` on a machine with no key takes over an hour and fails.

## What we run when

| Command | Contents |
| --- | --- |
| `./mvnw verify` | Unit plus browserless, default profile, no licence, no browser, no network. This is the gate for every story |
| `./mvnw test -Pai -Dtest=LiveAssistantTest -Dsurefire.excludedGroups=` | The live model check, run by hand before a demo |
| `./mvnw verify -Pit` | Not available yet, the profile is not written |
| CI on push | The first command only. The licence free path is the one CI protects |
| CI nightly | Not written yet. It was to run the first command against the newest 25.3 prerelease, to catch API drift |

## A test that cannot be rolled back

A browserless test that places a real order cannot be undone by a test transaction, because the work happens in the application's own transactions. Those classes carry `@DirtiesContext`, which rebuilds the context and the in memory database, and that only works because the schema is idempotent: `schema-h2.sql` creates and `data-h2.sql` inserts, both from scratch, every time.

Two consequences worth knowing. `spring.jpa.defer-datasource-initialization=true` and `ddl-auto=validate` are silently incompatible, because validation runs before the scripts, so the schema has to exist before Hibernate looks. And a class that rebuilds the context makes every later class pay for a fresh one, which is why only the classes that really write carry the annotation.
