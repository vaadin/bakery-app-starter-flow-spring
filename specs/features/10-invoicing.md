# Feature 10: Invoicing and printable documents

## Overview

Money leaving the building. An invoice is issued when an order is picked up, it is immutable, its numbering has no gaps, and it prints on paper that an accountant will accept.

Covers B7, B8, B11, C6, A11.

## Behaviour

### Issuing

Marking an order picked up issues its invoice in the same transaction, from whichever screen did it: the order panel, the kitchen's hand-over button or a bulk action on the board. The order service announces the hand-over and billing issues the invoice inside that transaction, so a refusal undoes both. The invoice snapshots the billing name, email, address and VAT id, and copies every line with its own price and VAT rate. Nothing in it refers to a live product row.

Numbering is `YYYY-NNNNNN`, sequential per year, allocated by a transactional counter. Gaps are a defect, and the integrity test asserts there are none.

The `Billing` validation group applies here: a business customer without a complete billing address cannot be invoiced, and the barista is told which field is missing.

### Invoice list, route `/admin/invoices`

Grid of number, date, customer, net, VAT, gross, status. Filters by status, date range and customer. Mark as paid is a single action with an undo window. CSV export exports exactly what the filter shows, with a header row and locale independent numbers.

### The invoice document, a PDF

- One document: bakery letterhead, with a logo when the letterhead links one (see `16-polish-02.md`), billing block, a line table, a VAT summary per rate, totals, payment terms and the due date. `InvoicePdf` writes it with OpenPDF.
- It opens from its row in the 25.4 PDF Viewer, in a dialog over the list. The viewer's own download saves the same bytes.
- Printing is the print icon in the viewer's toolbar. The viewer has no print button of its own, and printing the page would print the application around the dialog, so the icon opens the same bytes inline in a new tab, where the browser's own PDF viewer prints them.
- This replaced a printable HTML page at `/invoices/{number}/print` with a print stylesheet. Two documents for one invoice could disagree, and the page was reachable only from the list, so it went.

### VAT rates

The kinds of VAT rate are fixed, the four the EU VAT Directive allows: standard, reduced, super-reduced and zero. A product carries a kind. What each kind is worth is a setting, edited as three fields on one line under the letterhead in the "Invoice settings" dialog, because it is the country's and not the bakery's. No VAT is not among them: it is nought by definition. The seed is Spain's: 21, 10 and 4, with bread at 4.

A change applies to what is charged from then on: the cart, the order editor and every order placed afterwards. An order line copies the percentage when the order is placed, and an invoice line copies it from the order line, so nothing already placed or invoiced moves. The product editor shows each kind with what it is worth today.

### The language of an invoice

An invoice keeps the language it was issued in, for good. It is a document of record: two people opening the same invoice see the same words, and the copy filed in January still reads in January's language whatever the reader has selected today. This is the one screen in the application that does not follow the language selector, and the exception is deliberate.

### Voiding

Admin only, requires a reason, records it in the order history, and never reuses the number. A voided invoice prints with a void watermark.

### The export runs outside the session

A download is its own request. It arrives without the session lock, which the download documentation mentions in passing and nothing in the API prevents, so the export reads no UI state at all: the filter and the locale are copied into a snapshot by the same effect that reloads the grid, and the request reads that. Reading the signals from there was a race with whoever was typing in the filter.

And it cannot fail silently. A download has no screen to fail on, so an exception left to propagate reaches the browser as whatever the container makes of it and reaches the person as nothing, which is what "the application crashed" looks like from the outside. The callback catches, logs the filter that produced the failure, and answers `DownloadResponse.error(500, ...)` with a sentence.

## Edge cases

| Scenario | Behaviour |
| --- | --- |
| A picked up order is reopened by an admin | The invoice is voided automatically and the reason names the reopening |
| A business customer has no billing address | Issuing is refused, naming the missing fields |
| Two pickups happen at the same instant | Both get numbers, both sequential, no duplicate |
| An invoice is printed on a narrow screen | The print stylesheet still produces an A4 document |
| A CSV export in Spanish | Numbers use a fixed machine format, not the locale's decimal comma |

## Acceptance criteria

### AC1: Issuing is correct
- [x] Picking up an order issues exactly one invoice with correct snapshots and totals
- [x] Gross equals net plus VAT for every invoice in the dataset
- [x] Numbers are sequential per year with no gaps

### AC2: The list is useful
- [ ] Filters by status, date range and customer work together
- [ ] Mark as paid records who and when, and can be undone within the window
- [x] The CSV contains exactly the filtered rows

### AC3: The invoice is a printable PDF
- [x] The PDF carries the number, the letterhead and the total, in the reader's language
- [x] With no letterhead written, it carries the bakery's name
- [x] The viewer's print icon opens the PDF inline in a new tab
- [ ] A VAT summary per rate is present and adds up

### AC4: Voiding is controlled
- [ ] Only an admin can void, and a reason is required
- [ ] A voided invoice prints with a watermark and its number is never reused


### Still open

- An invoice does not remember the language it was issued in. INV-09 asks that an invoice issued in Spanish still reads Spanish when the reader has English selected, and there is nowhere to put that: the entity has no locale column, so the document is rendered in whoever is looking at it. `InvoiceLocaleBrowserlessTest` stays named and unwritten rather than testing something else.

- The three filters are exercised one at a time through the export test. Nothing asserts them working together, which is where a filter bug would actually live.
- Mark as paid, and undoing it inside the window, has no test.
- Only bread was moved to the super-reduced rate. Drinks are seeded at the standard 21, and Spain probably charges 10 for non alcoholic drinks and for coffee served at a counter; that was not checked against the tax office's table.
- Nothing tests that the browser's own viewer prints the tab the icon opens. That is the browser's, and it was checked by hand in Chrome.
- The VAT summary per rate is in the PDF and no test reads it back.
- Voiding has no test of its own. That a voided number is never reused is covered by `InvoiceNumberingTest`; that only an admin may void, that a reason is required, and that the watermark prints are not.

## Changed by the second polish pass

Open and Mark as paid are icons with a tooltip and an accessible name each; print moved into the PDF viewer when the HTML page was removed. The bakery's own details are a stored setting, written once in markdown from the invoice list by an administrator, and printed at the top of every invoice; with none written the document prints the bakery's name, which is what it always printed. The domain gained one entity for it, `BakeryDetails`, and `InvoiceService` reads and writes it. See `16-polish-02.md`.

## Test cases

| Id | Given | When | Then | Tier | Verified by |
| --- | --- | --- | --- | --- | --- |
| INV-01 | A ready order | Marking it picked up | One invoice issued with matching totals | browserless | `OrderDetailBrowserlessTest` |
| INV-02 | A business customer with no address | Marking picked up | Refused, naming the missing fields | browserless | `OrderDetailBrowserlessTest` |
| INV-03 | The seeded invoices | Checking arithmetic | Gross equals net plus VAT everywhere | unit | `DatasetIntegrityTest` |
| INV-04 | The last invoice of a year | Issuing two more concurrently | Two distinct sequential numbers | unit | `InvoiceNumberingTest` |
| INV-05 | The invoice list filtered by month | Exporting CSV | The file has exactly those rows with machine formatted numbers | browserless | `InvoiceListBrowserlessTest` |
| INV-06 | An issued invoice open in the PDF viewer | Looking at the toolbar | A print link opens the PDF inline in a new tab | browserless | `InvoiceListBrowserlessTest` |
| INV-07 | An issued invoice | Voiding it as an admin with a reason | Status void, reason in the order history, number not reused | browserless | `OrderDetailBrowserlessTest` |
| INV-08 | A picked up order | Reopening it as an admin | The invoice is voided automatically | browserless | `OrderDetailBrowserlessTest` |
| INV-09 | An invoice issued in Spanish | Opening it with English selected | It still reads Spanish, labels and formatted amounts alike | browserless | `InvoiceLocaleBrowserlessTest` |
| INV-10 | The seeded VAT rates | Changing the reduced rate in the invoice settings | The new percentage is what is charged from now on, and no order line already placed changes | browserless | `InvoiceListBrowserlessTest` |
| INV-11 | A ready order | Handing it over from the kitchen | It has its invoice, as from any screen | browserless | `KitchenBoardReloadTest` |
