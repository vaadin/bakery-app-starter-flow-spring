package com.vaadin.bakery.billing.ui;

import com.vaadin.bakery.billing.InvoicePdf;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.pdfviewer.PdfViewer;
import com.vaadin.flow.component.pdfviewer.PdfViewerI18n;
import com.vaadin.bakery.base.error.DomainException;
import com.vaadin.bakery.billing.Invoice;
import com.vaadin.bakery.billing.InvoiceRepository;
import com.vaadin.bakery.billing.InvoiceService;
import com.vaadin.bakery.billing.InvoiceStatus;
import com.vaadin.bakery.catalogue.VatRate;
import com.vaadin.bakery.catalogue.VatRates;
import com.vaadin.bakery.people.Role;
import com.vaadin.bakery.base.i18n.Translations;
import com.vaadin.flow.component.badge.Badge;
import com.vaadin.flow.component.badge.BadgeVariant;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.shared.DisableOnClickMode;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.bakery.base.ui.RowActions;
import com.vaadin.bakery.base.security.CurrentUser;
import com.vaadin.bakery.base.ui.BackClosable;
import com.vaadin.flow.component.download.Download;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.AttachmentType;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.value.ValueChangeMode;
import com.vaadin.flow.router.Menu;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.signals.Signal;
import com.vaadin.flow.signals.local.ValueSignal;
import jakarta.annotation.security.RolesAllowed;
import com.vaadin.flow.server.streams.DownloadHandler;
import com.vaadin.flow.server.streams.DownloadResponse;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * Invoices, and the two things anybody does with them: find one and mark it
 * paid. The export writes machine formatted numbers, not locale formatted ones,
 * because it is going into a spreadsheet and not into a sentence.
 */
@Route("admin/invoices")
@PageTitle("Invoices")
@Menu(order = 26, title = "Invoices", icon = "vaadin:invoice")
@RolesAllowed({ Role.ADMIN_NAME, Role.BARISTA_NAME })
public class InvoiceListView extends VerticalLayout {

    private Dialog pdfDialog;
    private Anchor pdfPrint;
    private java.util.Map<VatRate, com.vaadin.flow.component.textfield.IntegerField> vatFields;
    private com.vaadin.flow.component.textfield.TextArea footerText;

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(InvoiceListView.class);

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy");

    private final InvoiceRepository invoices;
    private final InvoiceService invoiceService;
    private final CurrentUser currentUser;
    private final VatRates vatRates;
    private final Grid<Invoice> grid = new Grid<>();
    private final ValueSignal<String> search = new ValueSignal<>("");
    private final ValueSignal<InvoiceStatus> status = new ValueSignal<>(null);

    /**
     * What the export needs, copied out of the signals every time they change.
     *
     * A download is not a UI request: it arrives on its own, without the
     * session lock, which the download documentation mentions in passing and
     * nothing in the API stops. Reading a signal from there is a race with
     * whoever is typing in the filter, and reading the locale is the same race
     * again, so the request reads this snapshot instead and touches no UI state
     * at all. Volatile because it is written under the lock and read without
     * it.
     */
    private volatile String exportTerm = "";
    private volatile InvoiceStatus exportStatus;
    private volatile Locale exportLocale = Locale.ENGLISH;

    public InvoiceListView(InvoiceRepository invoices, InvoiceService invoiceService,
            CurrentUser currentUser, VatRates vatRates) {
        this.vatRates = vatRates;
        this.invoices = invoices;
        this.invoiceService = invoiceService;
        this.currentUser = currentUser;
        addClassName("invoice-list");
        setSizeFull();

        grid.setSizeFull();
        // A column is not in the component tree, so the grid owns the binding.
        var number = grid.addColumn(Invoice::getNumber).setAutoWidth(true)
                .setComparator(Invoice::getNumber);
        Translations.bind(grid, number::setHeader, "billing.invoice.number");
        // Sorted by what the cells mean, not by the text they show: a date
        // written out, an amount with its currency and a status badge would
        // all sort wrongly as strings.
        var date = grid.addColumn(invoice -> invoice.getIssuedAt().format(DATE.withLocale(getLocale())))
                .setAutoWidth(true).setComparator(Invoice::getIssuedAt);
        Translations.bind(grid, date::setHeader, "billing.invoice.date");
        var customer = grid.addColumn(Invoice::getBillingName).setFlexGrow(2);
        customer.setComparator(invoice -> invoice.getBillingName().toLowerCase(Locale.ROOT));
        Translations.bind(grid, customer::setHeader, "billing.invoice.customer");
        var gross = grid.addColumn(invoice -> invoice.gross().format(getLocale())).setAutoWidth(true)
                .setComparator(Invoice::gross);
        Translations.bind(grid, gross::setHeader, "cart.gross", "");
        var statusColumn = grid.addComponentColumn(this::statusBadge)
                .setComparator(Invoice::getStatus);
        Translations.bind(grid, statusColumn::setHeader, "billing.invoice.status");
        grid.addComponentColumn(this::actions).setHeader("");

        // On a narrow screen the number, the status, which is what decides
        // what happens next, and the actions stay.
        com.vaadin.bakery.base.ui.NarrowGrid.collapse(grid, List.of(date, customer, gross), List.of(
                com.vaadin.bakery.base.ui.NarrowGrid.Field.text("billing.invoice.date", invoice -> invoice.getIssuedAt().format(DATE.withLocale(getLocale()))),
                com.vaadin.bakery.base.ui.NarrowGrid.Field.text("billing.invoice.customer", Invoice::getBillingName),
                com.vaadin.bakery.base.ui.NarrowGrid.Field.text("cart.gross", invoice -> invoice.gross().format(getLocale()), "")));

        var searchField = new TextField();
        Translations.bind(searchField, searchField::setPlaceholder, "billing.invoice.search");
        searchField.setValueChangeMode(ValueChangeMode.LAZY);
        searchField.setClearButtonVisible(true);
        searchField.addValueChangeListener(event -> search.set(event.getValue()));

        var statusFilter = new Select<InvoiceStatus>();
        BackClosable.dropdown(statusFilter);
        statusFilter.setItems(InvoiceStatus.values());
        // The empty selection is passed to the label generator too, so it has to
        // survive a null.
        Translations.onLocale(statusFilter, locale -> statusFilter.setItemLabelGenerator(value -> value == null
                ? getTranslation(locale, "billing.invoice.status.all")
                : getTranslation(locale, value.translationKey())));
        statusFilter.setEmptySelectionAllowed(true);
        Translations.bind(statusFilter, statusFilter::setEmptySelectionCaption, "billing.invoice.status.all");
        statusFilter.addValueChangeListener(event -> status.set(event.getValue()));
        // A funnel instead of the word "Status" above it, which was wider than
        // "Paid" and made the field so.
        com.vaadin.bakery.base.ui.Toolbars.dropdown(statusFilter, VaadinIcon.FILTER, "billing.invoice.status");

        // A button that downloads, from 25.4: before it, the bytes could only
        // reach the browser as a response through an anchor, so the export was
        // a link in a row of buttons. The download starts in the browser's own
        // click handler, inside the gesture, and the handler still runs on the
        // server only when the file is requested, so it reads the filter as it
        // is at that moment.
        var export = com.vaadin.bakery.base.ui.Toolbars.labelledIcon(new Button(new Icon(VaadinIcon.DOWNLOAD)),
                "billing.invoice.export");
        export.addThemeVariants(ButtonVariant.TERTIARY);
        export.addClassName("invoice-list__export");
        Download.onClick(export, csvDownload());

        // Administrators only: the letterhead is the bakery's own identity on a
        // document, not something a barista changes between two orders.
        var toolbar = new Div(searchField, statusFilter, export);
        toolbar.addClassName("invoice-list__toolbar");
        toolbar.getStyle().setWidth("100%");
        if (currentUser.get().map(user -> user.getRole() == Role.ADMIN).orElse(false)) {
            var details = com.vaadin.bakery.base.ui.Toolbars.labelledIcon(
                    new Button(new Icon(VaadinIcon.COG), event -> openBakeryDetails()), "billing.details.open");
            details.addThemeVariants(ButtonVariant.TERTIARY);
            toolbar.add(details);
        }

        add(toolbar, grid);
        // Re-running the load on a locale change is what redraws the cells whose
        // value provider formats a date or an amount.
        // One effect, because `onLocale` registers one: reading the two filter
        // signals inside it is what makes the grid reload when they change, and
        // it is also the moment to copy them for the export.
        Translations.onLocale(this, locale -> {
            var term = search.get();
            var wanted = status.get();
            exportTerm = term;
            exportStatus = wanted;
            exportLocale = locale;
            reload(term, wanted);
        });
    }

    private Badge statusBadge(Invoice invoice) {
        var badge = Translations.bindText(new Badge(), invoice.getStatus().translationKey());
        badge.addThemeVariants(switch (invoice.getStatus()) {
            case PAID -> BadgeVariant.SUCCESS;
            case VOID -> BadgeVariant.ERROR;
            case ISSUED -> BadgeVariant.CONTRAST;
        });
        return badge;
    }

    /**
     * What anybody does to one invoice, as icons: open it, and mark it paid
     * while it is unpaid. Printing is in the viewer it opens.
     *
     * Words in a row of a table are read once and then never again, and these
     * are on every row. The name goes where the board's bulk actions keep
     * theirs: in the accessible name and the tooltip, so nothing is lost to a
     * screen reader or to somebody who has not met the icon before.
     */
    private Div actions(Invoice invoice) {
        // The invoice as a PDF, in the 25.4 viewer, without leaving the list.
        var view = new Button(new Icon(VaadinIcon.FILE_TEXT_O), event -> openPdf(invoice));
        view.addThemeVariants(ButtonVariant.TERTIARY);
        view.addClassName("invoice-list__icon");
        named(view, view::setAriaLabel, "billing.invoice.view");

        var actions = RowActions.of(view);
        if (invoice.getStatus() == InvoiceStatus.ISSUED) {
            var markPaid = new Button(new Icon(VaadinIcon.CHECK), event -> {
                try {
                    invoiceService.markPaid(invoice);
                    reload(search.peek(), status.peek());
                } catch (DomainException failure) {
                    Notification.show(getTranslation(failure.translationKey(), failure.arguments()));
                }
            });
            markPaid.addThemeVariants(ButtonVariant.TERTIARY);
            // A double click records one payment.
            markPaid.setDisableOnClick(DisableOnClickMode.UNTIL_RESPONSE);
            named(markPaid, markPaid::setAriaLabel, "billing.invoice.markPaid");
            actions.add(markPaid);
        }
        return actions;
    }

    /**
     * The PDF is written when the dialog opens, on the UI thread, from the
     * invoice document, read inside a transaction, and served from those bytes: the
     * download handler runs without the session lock, and has nothing left to
     * ask the session for.
     */
    void openPdf(Invoice invoice) {
        var locale = getLocale();
        var document = invoiceService.document(invoice.getNumber(), invoice.getOrder().getTrackingToken());
        if (document.isEmpty()) {
            return;
        }
        var bytes = InvoicePdf.render(document.get(), invoiceService.bakeryHeader(), invoiceService.bakeryFooter(),
                locale, (key, arguments) -> getTranslation(locale, key, arguments), invoiceService::letterheadImage);
        var fileName = invoice.getNumber() + ".pdf";
        DownloadHandler pdf = DownloadHandler.fromInputStream(event -> new DownloadResponse(
                new ByteArrayInputStream(bytes), fileName, "application/pdf", bytes.length));
        var viewer = new PdfViewer(pdf);
        viewer.setFileName(fileName);
        // The viewer has no print button. The same bytes, inline in a new tab,
        // open in the browser's own PDF viewer, which prints the PDF and not
        // the page around the dialog. This is the only way to print an invoice.
        var print = new Anchor();
        print.setHref(pdf, AttachmentType.INLINE);
        print.setTarget("_blank");
        print.add(new Icon(VaadinIcon.PRINT));
        print.addClassName("invoice-list__icon");
        named(print, print::setAriaLabel, "billing.invoice.print");
        viewer.getToolbarActions().add(print);
        pdfPrint = print;
        // The dialog names the invoice, so the viewer's own header would say it
        // twice; without it the toolbar stays open.
        viewer.setHeaderVisible(false);
        viewer.setSizeFull();
        viewer.setI18n(new PdfViewerI18n()
                .setPreviousPage(getTranslation(locale, "pdf.previousPage"))
                .setNextPage(getTranslation(locale, "pdf.nextPage"))
                .setPageError(getTranslation(locale, "pdf.pageError"))
                .setZoomIn(getTranslation(locale, "pdf.zoomIn"))
                .setZoomOut(getTranslation(locale, "pdf.zoomOut"))
                .setPageWidth(getTranslation(locale, "pdf.pageWidth"))
                .setPageFit(getTranslation(locale, "pdf.pageFit"))
                .setDocument(getTranslation(locale, "pdf.document"))
                .setLink(getTranslation(locale, "pdf.link"))
                .setGoToPage(getTranslation(locale, "pdf.goToPage"))
                .setExternalLink(getTranslation(locale, "pdf.externalLink"))
                .setDownload(getTranslation(locale, "pdf.download")));
        var dialog = new Dialog(viewer);
        dialog.setHeaderTitle(getTranslation(locale, "billing.print.number", invoice.getNumber()));
        dialog.setWidth("min(60rem, 95vw)");
        dialog.setHeight("90vh");
        dialog.getFooter().add(Translations.bindText(new Button("", click -> dialog.close()), "pdf.close"));
        com.vaadin.bakery.base.ui.BackClosable.dialog(dialog);
        dialog.open();
        pdfDialog = dialog;
    }

    /** The footer field of the open settings dialog, for the test that opens one. */
    com.vaadin.flow.component.textfield.TextArea footerText() {
        return footerText;
    }

    /** The VAT percentage fields of the open settings dialog, for the test that opens one. */
    java.util.Map<VatRate, com.vaadin.flow.component.textfield.IntegerField> vatFields() {
        return vatFields;
    }

    /** Opens the settings dialog, for the test that edits it. */
    void openSettings() {
        openBakeryDetails();
    }

    /** The print link in the open viewer's toolbar, for the test that opens one. */
    Anchor pdfPrint() {
        return pdfPrint;
    }

    /** The open invoice dialog, for the test that opens one. */
    Dialog pdfDialog() {
        return pdfDialog;
    }

    /** One name, in both places an icon has to carry it. */
    private <C extends com.vaadin.flow.component.Component> void named(C component,
            com.vaadin.flow.function.SerializableConsumer<String> ariaLabel, String key) {
        var tooltip = com.vaadin.flow.component.shared.Tooltip.forComponent(component);
        Translations.bind(grid, text -> {
            ariaLabel.accept(text);
            tooltip.setText(text);
        }, key);
    }

    /** A markdown text, its preview beside it, and the help under both. */
    private record MarkdownEditor(Div body, com.vaadin.flow.component.textfield.TextArea text,
            com.vaadin.flow.component.markdown.Markdown preview) {
    }

    /**
     * One editor of the settings dialog: what is typed and what will print,
     * as two cells of one grid row, with their captions in the row above and
     * the help under both, so they are the same size by construction instead
     * of by a label height guessed in CSS. {@code fallback} is what the PDF
     * prints when nothing is written, and so what the preview shows.
     */
    private MarkdownEditor markdownEditor(String labelKey, String helperKey, String placeholderKey, String stored,
            String fallback) {
        var written = new ValueSignal<>(stored.isBlank() ? fallback : stored);
        var markdown = new com.vaadin.flow.component.textfield.TextArea();
        Translations.bind(markdown, markdown::setAriaLabel, labelKey);
        Translations.bind(markdown, markdown::setPlaceholder, placeholderKey);
        markdown.setValueChangeMode(ValueChangeMode.LAZY);
        markdown.setValue(stored);
        // Cleaned on the way to the preview, because that is what the PDF
        // renders: the same safelist, so nothing looks right here and
        // disappears on paper.
        markdown.addValueChangeListener(event -> written.set(event.getValue().isBlank()
                ? fallback : com.vaadin.bakery.base.SafeHtml.clean(event.getValue())));

        var preview = new com.vaadin.flow.component.markdown.Markdown(written);
        // Same as the PDF: a line break somebody typed is a line break, or the
        // preview is not a preview.
        preview.setLineBreaks(true);
        preview.addClassName("invoice-list__preview");

        var label = Translations.bindText(new Span(), labelKey);
        var previewLabel = Translations.bindText(new Span(), "admin.product.preview");
        var helper = Translations.bindText(new Span(), helperKey);
        label.addClassName("invoice-list__caption");
        previewLabel.addClassName("invoice-list__caption");
        helper.addClassName("invoice-list__help");
        var body = new Div(label, previewLabel, markdown, preview, helper);
        body.addClassName("invoice-list__details");
        return new MarkdownEditor(body, markdown, preview);
    }

    /**
     * The bakery's own details, in one place, for every invoice it will ever
     * print. Markdown rather than a form: what belongs in a letterhead is a
     * company number here and a registration number there, and a set of boxes
     * would be the wrong set of boxes somewhere.
     *
     * The VAT percentages are here too, because they are the other thing on an
     * invoice that depends on where the bakery is rather than on the order.
     */
    private void openBakeryDetails() {
        var dialog = new com.vaadin.flow.component.dialog.Dialog();
        Translations.bind(dialog, dialog::setHeaderTitle, "billing.details.title");
        dialog.setWidth("min(56rem, 95vw)");

        // With nothing written the PDF prints the bakery's name, so that is
        // what the preview shows, rather than an empty box.
        var header = markdownEditor("billing.details.header", "billing.details.helper",
                "billing.details.placeholder", invoiceService.bakeryHeader(), "# " + getTranslation("app.name"));
        // The foot of every page: what the law and the customer need and the
        // top has no room for. Nothing written, nothing printed.
        var footer = markdownEditor("billing.footer.label", "billing.footer.helper",
                "billing.footer.placeholder", invoiceService.bakeryFooter(), "");
        footer.preview().addClassName("invoice-list__preview--footer");
        footer.body().addClassName("invoice-list__details--footer");
        var markdown = header.text();
        footerText = footer.text();
        var body = header.body();

        // What each kind of rate is worth here. The kinds are fixed, the EU's
        // four; the numbers are the country's, so they are the editable part.
        var vatTitle = Translations.bindText(new com.vaadin.flow.component.html.H3(), "billing.vat.title");
        vatTitle.addClassName("invoice-list__vat-title");
        var vatTable = new Div();
        vatTable.addClassName("invoice-list__vat");
        var percents = new java.util.EnumMap<VatRate, com.vaadin.flow.component.textfield.IntegerField>(VatRate.class);
        vatRates.all().forEach((rate, percent) -> {
            if (!rate.isEditable()) {
                // No VAT is nought by definition, so there is nothing to set.
                return;
            }
            var name = Translations.bindText(new Span(), rate.translationKey());
            var field = new com.vaadin.flow.component.textfield.IntegerField();
            field.setMin(0);
            field.setMax(100);
            field.setStepButtonsVisible(true);
            field.setValue(percent);
            field.setSuffixComponent(new Span("%"));
            field.setWidth("8rem");
            Translations.bind(field, field::setAriaLabel, rate.translationKey());
            percents.put(rate, field);
            vatTable.add(name, field);
        });
        var vatHelp = Translations.bindText(new Span(), "billing.vat.helper");
        vatHelp.addClassName("invoice-list__help");
        dialog.add(body, footer.body(), vatTitle, vatTable, vatHelp);
        vatFields = percents;

        var save = Translations.bindText(new Button("", event -> {
            if (percents.values().stream().anyMatch(field -> field.getValue() == null || field.isInvalid())) {
                percents.values().forEach(field -> field.setInvalid(field.getValue() == null || field.isInvalid()));
                return;
            }
            var changed = new java.util.EnumMap<VatRate, Integer>(VatRate.class);
            percents.forEach((rate, field) -> changed.put(rate, field.getValue()));
            vatRates.save(changed);
            invoiceService.saveBakeryHeader(markdown.getValue());
            invoiceService.saveBakeryFooter(footer.text().getValue());
            Notification.show(getTranslation("admin.saved"));
            dialog.close();
        }), "admin.save");
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.getFooter().add(Translations.bindText(new Button("", event -> dialog.close()), "admin.cancel"),
                save);
        com.vaadin.bakery.base.ui.BackClosable.dialog(dialog);
        dialog.open();
    }

    private List<Invoice> filtered(String term, InvoiceStatus wanted) {
        return invoices.findAll().stream()
                .filter(invoice -> wanted == null || invoice.getStatus() == wanted)
                .filter(invoice -> term == null || term.isBlank()
                        || invoice.getNumber().toLowerCase(Locale.ROOT).contains(term.toLowerCase(Locale.ROOT))
                        || invoice.getBillingName().toLowerCase(Locale.ROOT)
                                .contains(term.toLowerCase(Locale.ROOT)))
                .sorted((left, right) -> right.getNumber().compareTo(left.getNumber()))
                .toList();
    }

    private void reload(String term, InvoiceStatus wanted) {
        grid.setItems(filtered(term, wanted));
    }

    /** Exactly the rows the filter shows, with numbers a spreadsheet understands. */
    String csv() {
        var rows = new StringBuilder("number,issued,customer,net,vat,gross,status\n");
        filtered(exportTerm, exportStatus).forEach(invoice -> rows
                .append(invoice.getNumber()).append(',')
                .append(invoice.getIssuedAt()).append(',')
                .append('"').append(invoice.getBillingName().replace("\"", "\"\"")).append('"').append(',')
                .append(invoice.getNetCents() / 100).append('.')
                .append(String.format("%02d", invoice.getNetCents() % 100)).append(',')
                .append(invoice.getVatCents() / 100).append('.')
                .append(String.format("%02d", invoice.getVatCents() % 100)).append(',')
                .append(invoice.getGrossCents() / 100).append('.')
                .append(String.format("%02d", invoice.getGrossCents() % 100)).append(',')
                .append(invoice.getStatus().name()).append('\n'));
        return rows.toString();
    }

    /**
     * The file, built when it is asked for rather than when the page is drawn,
     * so it carries whatever the filter shows at the moment of the click.
     */
    private DownloadHandler csvDownload() {
        return DownloadHandler.fromInputStream(event -> {
            try {
                var bytes = csv().getBytes(StandardCharsets.UTF_8);
                return new DownloadResponse(new ByteArrayInputStream(bytes), "invoices.csv",
                        "text/csv; charset=utf-8", bytes.length);
            } catch (RuntimeException failure) {
                // A download has no screen to fail on. Left to propagate, the
                // browser gets whatever the container makes of it and the
                // person gets nothing at all, which is what "it crashed" looks
                // like from the outside. This turns it into an HTTP error with
                // a sentence, and puts the filter that produced it in the log,
                // which is the part that makes the next one diagnosable.
                LOG.error("The invoice export failed. Filter: term '{}', status {}",
                        exportTerm, exportStatus, failure);
                return DownloadResponse.error(500,
                        getTranslation(exportLocale, "billing.invoice.exportFailed"));
            }
        });
    }

    Grid<Invoice> grid() {
        return grid;
    }
}
