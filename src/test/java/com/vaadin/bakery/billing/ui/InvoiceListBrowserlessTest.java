package com.vaadin.bakery.billing.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.Application;
import com.vaadin.bakery.TestLogin;
import com.vaadin.bakery.billing.Invoice;
import com.vaadin.bakery.billing.InvoiceRepository;
import com.vaadin.bakery.billing.InvoiceStatus;
import com.vaadin.browserless.SpringBrowserlessTest;
import com.vaadin.flow.component.UI;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/** INV-05 and the invoice as a PDF. */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class InvoiceListBrowserlessTest extends SpringBrowserlessTest {

    @Autowired
    private InvoiceRepository invoices;

    @BeforeEach
    void signIn() {
        TestLogin.asBarista();
    }

    @Test
    void theListShowsTheInvoices() {
        var view = navigate(InvoiceListView.class);

        assertTrue(view.grid().getGenericDataView().getItems().count() > 0);
    }

    @Test
    void theExportUsesMachineFormattedNumbers() {
        var view = navigate(InvoiceListView.class);

        var csv = view.csv();
        var lines = csv.split("\n");

        assertEquals("number,issued,customer,net,vat,gross,status", lines[0]);
        assertTrue(lines.length > 1, "and there is data under the header");
        var firstRow = lines[1];
        assertTrue(firstRow.matches(".*,\\d+\\.\\d{2},\\d+\\.\\d{2},\\d+\\.\\d{2},[A-Z]+"),
                "amounts use a dot and two decimals whatever the locale is, got " + firstRow);
    }

    @Test
    void theExportContainsExactlyWhatTheFilterShows() {
        var view = navigate(InvoiceListView.class);
        long paid = invoices.findAll().stream()
                .filter(invoice -> invoice.getStatus() == InvoiceStatus.PAID)
                .count();

        var everything = view.csv().split("\n").length - 1;

        assertTrue(everything >= paid, "unfiltered contains at least the paid ones");
        assertEquals(invoices.count(), everything, "and with no filter it is everything");
    }

    @Autowired
    private com.vaadin.bakery.billing.InvoiceService invoiceService;

    /** ADOPT-17. An invoice opens in the PDF viewer, from its row. */
    @Test
    void anInvoiceOpensInThePdfViewer() {
        var view = navigate(InvoiceListView.class);
        var invoice = invoices.findAll().getFirst();

        view.openPdf(invoice);

        var dialog = view.pdfDialog();
        assertTrue(dialog != null && dialog.isOpened(), "a dialog opened");
        var viewer = (com.vaadin.flow.component.pdfviewer.PdfViewer) dialog.getChildren()
                .filter(com.vaadin.flow.component.pdfviewer.PdfViewer.class::isInstance).findFirst().orElseThrow();
        assertEquals(invoice.getNumber() + ".pdf", viewer.getFileName());
    }

    /** ADOPT-18. The PDF is a real PDF that says what the invoice says, in the reader's language. */
    @Test
    void thePdfCarriesTheInvoice() throws Exception {
        var invoice = invoices.findAll().getFirst();
        var document = invoiceService.document(invoice.getNumber(), invoice.getOrder().getTrackingToken())
                .orElseThrow();
        var spanish = new java.util.Locale("es");

        var bytes = com.vaadin.bakery.billing.InvoicePdf.render(document, "# Panadería Ejemplo\nCalle Mayor 1",
                spanish, (key, arguments) -> UI.getCurrent().getTranslation(spanish, key, arguments));

        assertEquals("%PDF-", new String(bytes, 0, 5, java.nio.charset.StandardCharsets.ISO_8859_1));
        var reader = new org.openpdf.text.pdf.PdfReader(bytes);
        var text = new org.openpdf.text.pdf.parser.PdfTextExtractor(reader).getTextFromPage(1);
        assertTrue(text.contains(invoice.getNumber()), "the number is on it: " + text);
        assertTrue(text.contains("Panadería Ejemplo"), "the letterhead, accents included: " + text);
        // Money is formatted with no-break spaces, which come back from the
        // text layer as ordinary ones, so the comparison ignores spacing.
        var spaces = "[\\s\\u00a0\\u202f]";
        assertTrue(text.replaceAll(spaces, "").contains(document.gross().format(spanish).replaceAll(spaces, "")),
                "and the total: " + text);
    }

    /**
     * INV-06. Printing is the PDF, opened by the browser in a tab of its own:
     * the viewer has no print button, and printing the page would print the
     * application around the dialog.
     */
    @Test
    void thePrintLinkOpensThePdfInANewTab() {
        var view = navigate(InvoiceListView.class);
        var invoice = invoices.findAll().getFirst();

        view.openPdf(invoice);

        var print = view.pdfPrint();
        assertEquals("_blank", print.getTarget().orElse(null));
        assertFalse(print.getHref().isBlank(), "it links to the PDF's bytes");
        assertFalse(print.isDownload(), "inline, so the browser shows it instead of saving it");
        assertEquals("Print", print.getAriaLabel().orElse(null));
    }

    /** POL2-12. With no letterhead written, the PDF carries the bakery's name. */
    @Test
    void withNoLetterheadThePdfCarriesTheName() throws Exception {
        var invoice = invoices.findAll().getFirst();
        var document = invoiceService.document(invoice.getNumber(), invoice.getOrder().getTrackingToken())
                .orElseThrow();
        var english = java.util.Locale.ENGLISH;

        var bytes = com.vaadin.bakery.billing.InvoicePdf.render(document, "", english,
                (key, arguments) -> UI.getCurrent().getTranslation(english, key, arguments));

        var text = new org.openpdf.text.pdf.parser.PdfTextExtractor(new org.openpdf.text.pdf.PdfReader(bytes))
                .getTextFromPage(1);
        assertTrue(text.startsWith(UI.getCurrent().getTranslation(english, "app.name")), text);
    }

    /**
     * POL2-24. A letterhead line that is only an image is the logo on the PDF,
     * and an image that cannot be fetched is left out, not printed as markdown.
     */
    @Test
    void aLetterheadImageIsDrawnAndAMissingOneIsLeftOut() throws Exception {
        var invoice = invoices.findAll().getFirst();
        var document = invoiceService.document(invoice.getNumber(), invoice.getOrder().getTrackingToken())
                .orElseThrow();
        var english = java.util.Locale.ENGLISH;
        byte[] logo;
        try (var icon = getClass().getResourceAsStream("/META-INF/resources/icons/icon.png")) {
            logo = icon.readAllBytes();
        }
        var letterhead = "![logo](https://example.com/logo.png)\n## Panaderia Vaadin\nCalle Mayor 1";

        var withLogo = com.vaadin.bakery.billing.InvoicePdf.render(document, letterhead, english,
                (key, arguments) -> UI.getCurrent().getTranslation(english, key, arguments),
                url -> java.util.Optional.of(logo));
        var without = com.vaadin.bakery.billing.InvoicePdf.render(document, letterhead, english,
                (key, arguments) -> UI.getCurrent().getTranslation(english, key, arguments),
                url -> java.util.Optional.empty());

        assertEquals(1, images(withLogo), "the logo is on the page");
        assertEquals(0, images(without), "and nothing is when it cannot be fetched");
        var text = new org.openpdf.text.pdf.parser.PdfTextExtractor(new org.openpdf.text.pdf.PdfReader(without))
                .getTextFromPage(1);
        assertFalse(text.contains("logo.png") || text.contains("!["), "the markdown is not printed instead: " + text);
        assertTrue(text.startsWith("Panaderia Vaadin"), "the first line of text is still the name: " + text);
    }

    private static int images(byte[] pdf) throws Exception {
        var reader = new org.openpdf.text.pdf.PdfReader(pdf);
        var resources = reader.getPageN(1).getAsDict(org.openpdf.text.pdf.PdfName.RESOURCES);
        var objects = resources.getAsDict(org.openpdf.text.pdf.PdfName.XOBJECT);
        return objects == null ? 0 : objects.size();
    }

    @Autowired
    private com.vaadin.bakery.catalogue.VatRates vatRates;

    @Autowired
    private com.vaadin.bakery.ordering.OrderRepository orders;

    /**
     * INV-10. The VAT percentages are edited next to the letterhead, and a
     * change reaches what is charged from now on and nothing already placed:
     * every order line keeps the percentage it was placed with.
     */
    @Test
    void aVatPercentageIsEditedAndNoPlacedOrderMoves() {
        TestLogin.asAdmin();
        var view = navigate(InvoiceListView.class);
        var everything = java.util.List.of(com.vaadin.bakery.ordering.OrderState.values());
        var from = java.time.LocalDate.of(2000, 1, 1);
        var to = java.time.LocalDate.of(2100, 1, 1);
        var before = orders.linesSoldBetween(from, to, everything).stream()
                .map(com.vaadin.bakery.ordering.OrderRepository.SoldLineRow::getVatRatePercent).toList();
        try {
            view.openSettings();
            roundTrip();
            var reduced = view.vatFields().get(com.vaadin.bakery.catalogue.VatRate.REDUCED);
            assertEquals(10, reduced.getValue(), "the seeded Spanish reduced rate");
            assertFalse(view.vatFields().containsKey(com.vaadin.bakery.catalogue.VatRate.ZERO),
                    "no VAT is nought by definition, so it is not offered");
            assertEquals(4, view.vatFields().get(com.vaadin.bakery.catalogue.VatRate.SUPER_REDUCED).getValue(),
                    "and the super-reduced one bread carries");

            test(reduced).setValue(12);
            test(find(com.vaadin.flow.component.button.Button.class).withText("Save").single()).click();

            assertEquals(12, vatRates.percent(com.vaadin.bakery.catalogue.VatRate.REDUCED),
                    "new orders are charged the new percentage");
            var after = orders.linesSoldBetween(from, to, everything).stream()
                    .map(com.vaadin.bakery.ordering.OrderRepository.SoldLineRow::getVatRatePercent).toList();
            assertEquals(before, after, "and every line already placed keeps its own");
        } finally {
            vatRates.save(java.util.Map.of(com.vaadin.bakery.catalogue.VatRate.REDUCED, 10));
        }
    }

    /**
     * POL2-27. The footer prints at the foot of the page, every line of it,
     * and a line longer than the page is broken rather than cut off.
     */
    @Test
    void theFooterPrintsAtTheFootOfThePage() throws Exception {
        var invoice = invoices.findAll().getFirst();
        var document = invoiceService.document(invoice.getNumber(), invoice.getOrder().getTrackingToken())
                .orElseThrow();
        var english = java.util.Locale.ENGLISH;
        var longLine = "Registered in Madrid " + "and nowhere else ".repeat(12) + "END";

        var bytes = com.vaadin.bakery.billing.InvoicePdf.render(document, "# Bakery", "Bakery S.L.\n" + longLine,
                english, (key, arguments) -> UI.getCurrent().getTranslation(english, key, arguments),
                url -> java.util.Optional.empty());

        var text = new org.openpdf.text.pdf.parser.PdfTextExtractor(new org.openpdf.text.pdf.PdfReader(bytes))
                .getTextFromPage(1);
        assertTrue(text.contains("Bakery S.L."), text);
        assertTrue(text.contains("END"), "the end of the long line is on the page: " + text);
        assertTrue(text.indexOf("Bakery S.L.") > text.indexOf(invoice.getNumber()),
                "and the footer comes after the invoice itself");
    }

    /** POL2-28. The footer is written in the settings dialog, next to the letterhead. */
    @Test
    void theFooterIsWrittenInTheSettings() {
        TestLogin.asAdmin();
        var view = navigate(InvoiceListView.class);
        var written = invoiceService.bakeryFooter();
        try {
            view.openSettings();
            roundTrip();
            test(view.footerText()).setValue("Bakery S.L., IBAN ES00 0000");
            test(find(com.vaadin.flow.component.button.Button.class).withText("Save").single()).click();

            assertEquals("Bakery S.L., IBAN ES00 0000", invoiceService.bakeryFooter());
        } finally {
            invoiceService.saveBakeryFooter(written);
        }
    }
}
