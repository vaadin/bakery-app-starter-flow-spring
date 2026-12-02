# Epic 18: What 25.4 adds

**Goal:** the 25.4 arrivals that fit a real screen, in place, and the workarounds they replace gone.
**Feature spec:** `specs/features/18-adopt-25-4.md`
**Dependencies:** epic 17.

---

### US-18.1: Menu from the route tree

**As a** member of staff **I want** the menu to stay the same **so that** nothing moves under my hands, while the code stops guessing groups from paths.

**Tasks:**
- [x] `@Menu(parent = StorefrontView.class)` on the views under the storefront
- [x] `MainLayout` builds from `MenuConfiguration.getMenuEntriesTree(Locale)`
- [x] Operations and Administration stay as labels, fed from the tree, and the missing group concept is a row in `FEEDBACK-25.4.md`

**25.4 APIs:** `Menu#parent`, `MenuConfiguration.getMenuEntriesTree`, `MenuEntry#children`.
**Verified by:** `NavigationTreeBrowserlessTest`

---

### US-18.2: Small replacements

**Tasks:**
- [x] `Upload#setCapture` on the counter order photograph
- [x] Column chooser offers the clicked column first
- [x] CSV export as a `Button` through `Download.onClick`. The printable invoice stays a link: it is a page, not a download

**25.4 APIs:** `UploadCapture`, `GridContextMenu.DynamicContentContext`, `Button#setDownloadHandler`, `Download.onClick`, `DownloadTarget`.
**Verified by:** `PhoneOrderBrowserlessTest`, `ColumnVisibilityBrowserlessTest`, `InvoiceExportBrowserlessTest`, `InvoiceCsvExportIT`

---

### US-18.3: Friction

**Tasks:**
- [x] Select all on the storefront allergen filter, with the four i18n texts in both bundles
- [x] `DisableOnClickMode.UNTIL_RESPONSE` on Place order, Fill the form, Save and Mark paid. Place order through a temporary `Signal.effect`, flow-components#10752
- [x] A decision on side labels and `defaultAutoResponsiveFormLayout`: neither, the editors are two column forms
- [x] `setSelectOnItemClick(true)` on the order board: decided against, a row click keeps opening the details
- [x] `MessageInput#setSubmitDisabled` while an assistant turn runs: the orchestrator already does it

**25.4 APIs:** `setSelectAllButtonVisible`, `MultiSelectComboBoxI18n`, `DisableOnClickMode`, `LABEL_ASIDE`, `GridMultiSelectionModel#setSelectOnItemClick`, `MessageInput#setSubmitDisabled`.
**Verified by:** `CatalogueBrowserlessTest`, `CheckoutBrowserlessTest`, `SideLabelsIT`, `BulkActionsBrowserlessTest`, `PhoneOrderBrowserlessTest`

---

### US-18.4: Each role lands where it works

**Tasks:**
- [x] `successUrlResolver` with the role table, relative URLs only
- [x] A saved request still wins

**25.4 APIs:** `VaadinSecurityConfigurer.successUrlResolver`.
**Verified by:** `RoleLandingTest`

---

### US-18.5: Diagnostics on the lifecycle events

**Tasks:**
- [x] Navigation started and ended with outcome, per route
- [x] Request started and ended, with durations
- [x] Durations from the `getDuration()` getters
- [ ] `ComponentResolver` replaced if anything still names it

**25.4 APIs:** `NavigationStartedEvent`, `NavigationEndedEvent`, `RequestStartedEvent`, `RequestEndedEvent`, `getDuration()`.
**Verified by:** `DiagnosticsBrowserlessTest`

---

### US-18.6: Dictation on the counter order

**As a** barista **I want** to speak the order while the customer talks **so that** I do not have to type and listen at the same time.

**Tasks:**
- [x] Add `org.parttio:web-speech` 3.0.0 and start the application on 25.4.0-rc1 with it
- [x] `DictationButton` on the counter order text area, appending, toggle, in the UI language
- [x] Hidden when `SpeechRecognition.getSupport()` is `UNSUPPORTED`
- [x] Labels and tooltips from the bundles, and the tooltip workaround recorded if the add on still hard codes them
- [x] `RecognitionEngine.PREFER_ON_DEVICE`
- [x] Browserless tests through `SimulatedSpeech`

**Verified by:** `DictationBrowserlessTest`

---

### US-18.7: Invoices in the PDF viewer

**Tasks:**
- [x] `vaadin-pdf-viewer-flow`, the `pdfViewerComponent` flag in the properties file and `RequiredFeatures`
- [x] `InvoicePdf` writes the invoice with OpenPDF 3.0.7, the same content as the printable page
- [x] A "View the invoice" action on every invoice row opens it in a dialog
- [x] `PdfViewerI18n` from the bundles
- [x] Conversation attachments link to themselves: the URL and type were swapped

**25.4 APIs:** `PdfViewer`, `PdfViewerI18n`.
**Verified by:** `InvoiceListBrowserlessTest`, `ConversationMultiUserBrowserlessTest`, `PdfViewerIT`, `StartupReportTest`

---

### US-18.8: Content Security Policy in warn mode

**Tasks:**
- [x] `vaadin.content-security-policy=warn`
- [x] Walk every screen as every role, collect the violations, write them into the feature document
- [x] `04-security.md` says no Spring Security `contentSecurityPolicy()`

**25.4 APIs:** `ContentSecurityPolicyMode`, `ContentSecurityPolicyViolationException`.
**Verified by:** `ContentSecurityPolicyTest`

---

### US-18.9: Tests on the 25.4 testing API

**Tasks:**
- [x] `roundTrip()` instead of `@DirtiesContext` on the shared signal tests, if it completes `SignalOperation.result()`
- [ ] `reload()` in `KitchenBoardReloadTest`
- [ ] Test ids in `SmokeIT`

**Verified by:** `KitchenBoardReloadTest`, `KitchenBoardMultiUserBrowserlessTest`, `SmokeIT`

---

## Left undone

See **Still open** in the feature document: select on row click waits for the people at the counter, `PdfViewerIT`, `reload()` and test ids are not written, and the attachment download link has no access rule.

## Definition of Done

- [ ] Every acceptance criterion in `features/18-adopt-25-4.md` is checked
- [ ] Every new user visible string is in both bundles
- [ ] Every replaced workaround's row is marked fixed in 25.4.0-rc1
