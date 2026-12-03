# Preview and beta API register

Everything in this application that depends on an API that is preview, experimental, beta, third party, or otherwise likely to move. The application is moving from 25.3.0-beta1 to 25.4.0-rc1 in epic 17, so the register is kept on 25.4.0-rc1, and the 25.3 column says where each row came from. When 25.4 goes final, this is the checklist.

| API | Status in 25.3.0-beta1 | Status in 25.4.0-rc1 | Used in | What to recheck at 25.4 final |
| --- | --- | --- | --- | --- |
| Breadcrumbs | Preview, flag `breadcrumbsComponent` | Stable, no flag | Epic 05 checkout trail, epic 06 order detail | Nothing. The flag is removed in epic 17 |
| Switch | Preview, flag `switchComponent` | Stable, no flag | Epic 07 product and user grids | Nothing. The flag is removed in epic 17 |
| AI components | Flag `aiComponents`. Core free, controllers commercial, and the commercial half validated its licence in its constructor with a five minute blocking call, so `base/CommercialLicence.java` asks first | No flag: rc1 no longer has `aiComponents`, although the beta3 documentation still names it. Every type renamed from `AI` and `LLM` to `Ai` and `Llm`, `DatabaseProvider` renamed to `QueryExecutor`, `withTools(Object...)` deprecated | Epic 12, renamed in epic 17 | Flag removal, whether the licence check still blocks, the replacement for `withTools` |
| PDF Viewer | Did not exist | Preview, flag `pdfViewerComponent`, commercial, `vaadin-pdf-viewer-flow` | Epic 18 invoices, with OpenPDF 3.0.7 writing the PDF | Flag removal, i18n keys, whether `worker-src` is documented for the CSP |
| Content Security Policy | Did not exist | `warn` stable enough to log, `strict` preview. Spring property `vaadin.content-security-policy` | Epic 18, `warn` only | Whether `strict` leaves preview, and what the `warn` walk through found |
| WebSpeech for Vaadin | Not used | Third party, `org.parttio:web-speech` 3.0.0, built against 25.3.5, renamed from `voice-engine` 2.x with a rewritten API. Loads its module with string `executeJs` | Epic 18 counter order dictation | That it still starts on 25.4 final, whether its tooltips become translatable (https://github.com/parttio/web-speech/issues/4), whether it moves off string JavaScript (https://github.com/parttio/web-speech/issues/5) |
| `defaultAutoResponsiveFormLayout` | Not used | Experimental flag | Epic 18 decides whether to take it | Flag removal if it is taken |
| Table, TableRow, TableCell | New in 25.3, replaces NativeTable | Stable | Epic 08 summaries, epic 10 print view | Nothing |
| Date metadata provider | New in 25.3 | Stable. The calendar DOM moved focus and `aria` to an inner `.date-button` | Epic 04 | The date part CSS, rechecked in epic 17 |
| ComboBox partial match mode | Verified in beta1 | Unchanged | Epic 07 | Nothing |
| Data provider count and fetch events on the service event bus | Verified in beta1 | Unchanged, plus `getDuration()` on the ended events | Epic 13, epic 18 | Nothing |
| Observability Kit | 5.0.0-beta1, versioned on its own | 25.4.0-rc1, versioned with the platform. `ComponentResolver` removed | Epic 13 | Property names under `vaadin.observability`, endpoint paths |
| browserless test | 1.2.0-beta1, versioned on its own | 25.4.0-rc1, versioned with the platform. Kotlin extension functions removed, `UploadTester` semantics changed | Every browserless test | Never hand pin. Let the BOM manage it |
| Dev loop CLI | `install-dev-cli` hidden by `vaadin-maven-plugin`, `flow-maven-plugin` workaround | `install-dev-cli` is a `vaadin-maven-plugin` goal again | Tooling | Nothing once epic 17 removes the workaround |
| Dev loop CLI, Kotlin | Compiles Java only | Rechecked in epic 17 | Epic 14 diagnostics panels, `RunningPanels.kt` | Whether Kotlin support arrived |
| `bindChildren` on a container | Present and working | Unchanged | Every list rendering | Nothing |
| `Crud` and `Dashboard` | Stable commercial components | Unchanged | Feature 15 | Nothing |
| Dev loop CLI, JBR discovery | Does not search `~/.vaadin/jdk` | Rechecked in epic 17 | Tooling | Whether `~/.vaadin/jdk` was added |

## Rules that follow from this table

1. One pinned `vaadin.version` property, and every Vaadin artifact, including browserless test and the Observability Kit, managed by the BOM. A signature change is found by the compiler on the day the property moves.
2. Preview APIs are used directly, not through adapters. The rule used to say "a thin adapter in `base`" and "a free fallback behind a factory", and the code never did either: Breadcrumbs and Switch were used directly, and both went stable without a line changing. What protects the build is the startup report, which refuses to boot when a required flag is missing, and the test suite.
3. A third party add on is in this table with the platform version it was built against, because nobody else will tell us when it breaks.
4. The jump to a new release is its own epic with no behaviour change, so that a regression is the platform's or the migration's and never a feature's.

## Project risks

| Risk | Mitigation |
| --- | --- |
| rc1 APIs change before 25.4 final | One pinned `vaadin.version`, the compiler, and this table as the checklist |
| A third party add on does not work on 25.4 | It is added first in its story and the application started with it before anything is built on it |
| Commercial licensing blocks a machine | Development and the whole test suite run with no licence, because the licence is enforced in the browser and in the production frontend build. A production build needs a Pro subscription, deliberately, see Licensing in `00-overview.md` |
| The assistant is not deterministic | The default run has no model at all, so nothing in it depends on one. Live tests are tagged and excluded from CI |
| No network at the demo | Seeded data, no CDN dependency, dictation simulated in tests, invoice PDFs written in the JVM |
| Browserless and TestBench balance drifts | The IT list in `08-testing.md` changes only by editing that document |
| The dataset stops being reviewable | Regenerated by a committed script, never hand edited |
| Specifications and code drift apart | `SpecConsistencyTest` fails the build when a feature document names a test class that does not exist |
