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
import com.vaadin.flow.component.download.Download;
import com.vaadin.flow.component.html.Anchor;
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

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(InvoiceListView.class);

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy");

    private final InvoiceRepository invoices;
    private final InvoiceService invoiceService;
    private final CurrentUser currentUser;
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
            CurrentUser currentUser) {
        this.invoices = invoices;
        this.invoiceService = invoiceService;
        this.currentUser = currentUser;
        addClassName("invoice-list");
        setSizeFull();

        grid.setSizeFull();
        // A column is not in the component tree, so the grid owns the binding.
        var number = grid.addColumn(Invoice::getNumber).setAutoWidth(true);
        Translations.bind(grid, number::setHeader, "billing.invoice.number");
        var date = grid.addColumn(invoice -> invoice.getIssuedAt().format(DATE.withLocale(getLocale())))
                .setAutoWidth(true);
        Translations.bind(grid, date::setHeader, "billing.invoice.date");
        var customer = grid.addColumn(Invoice::getBillingName).setFlexGrow(2);
        Translations.bind(grid, customer::setHeader, "billing.invoice.customer");
        var gross = grid.addColumn(invoice -> invoice.gross().format(getLocale())).setAutoWidth(true);
        Translations.bind(grid, gross::setHeader, "cart.gross", "");
        var statusColumn = grid.addComponentColumn(this::statusBadge);
        Translations.bind(grid, statusColumn::setHeader, "billing.invoice.status");
        grid.addComponentColumn(this::actions).setHeader("");

        var searchField = new TextField();
        Translations.bind(searchField, searchField::setPlaceholder, "billing.invoice.search");
        searchField.setValueChangeMode(ValueChangeMode.LAZY);
        searchField.setClearButtonVisible(true);
        searchField.addValueChangeListener(event -> search.set(event.getValue()));

        var statusFilter = new Select<InvoiceStatus>();
        Translations.bind(statusFilter, statusFilter::setLabel, "billing.invoice.status");
        statusFilter.setItems(InvoiceStatus.values());
        // The empty selection is passed to the label generator too, so it has to
        // survive a null.
        Translations.onLocale(statusFilter, locale -> statusFilter.setItemLabelGenerator(value -> value == null
                ? getTranslation(locale, "catalogue.category.all")
                : getTranslation(locale, value.translationKey())));
        statusFilter.setEmptySelectionAllowed(true);
        Translations.bind(statusFilter, statusFilter::setEmptySelectionCaption, "catalogue.category.all");
        statusFilter.addValueChangeListener(event -> status.set(event.getValue()));

        // A button that downloads, from 25.4: before it, the bytes could only
        // reach the browser as a response through an anchor, so the export was
        // a link in a row of buttons. The download starts in the browser's own
        // click handler, inside the gesture, and the handler still runs on the
        // server only when the file is requested, so it reads the filter as it
        // is at that moment.
        var export = Translations.bindText(new Button(""), "billing.invoice.export");
        export.setIcon(new Icon(VaadinIcon.DOWNLOAD));
        export.addThemeVariants(ButtonVariant.TERTIARY);
        export.addClassName("invoice-list__export");
        Download.onClick(export, csvDownload());

        // Administrators only: the letterhead is the bakery's own identity on a
        // document, not something a barista changes between two orders.
        var toolbar = new Div(searchField, statusFilter, export);
        toolbar.addClassName("invoice-list__toolbar");
        if (currentUser.get().map(user -> user.getRole() == Role.ADMIN).orElse(false)) {
            var details = Translations.bindText(new Button("", event -> openBakeryDetails()),
                    "billing.details.open");
            details.setIcon(new Icon(VaadinIcon.BUILDING));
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
     * The two things anybody does to one invoice, as icons.
     *
     * Words in a row of a table are read once and then never again, and these
     * two are on every row. The name goes where the board's bulk actions keep
     * theirs: in the accessible name and the tooltip, so nothing is lost to a
     * screen reader or to somebody who has not met the icon before.
     */
    private Div actions(Invoice invoice) {
        var print = new Anchor("invoices/" + invoice.getNumber() + "/print?t="
                + invoice.getOrder().getTrackingToken(), new Icon(VaadinIcon.PRINT));
        print.setTarget("_blank");
        print.addClassName("invoice-list__icon");
        named(print, print::setAriaLabel, "billing.invoice.print");

        // The invoice as a PDF, in the 25.4 viewer, without leaving the list.
        var view = new Button(new Icon(VaadinIcon.FILE_TEXT_O), event -> openPdf(invoice));
        view.addThemeVariants(ButtonVariant.TERTIARY);
        view.addClassName("invoice-list__icon");
        named(view, view::setAriaLabel, "billing.invoice.view");

        var actions = RowActions.of(view, print);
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
     * same document the printable page reads, and served from those bytes: the
     * download handler runs without the session lock, and has nothing left to
     * ask the session for.
     */
    void openPdf(Invoice invoice) {
        var locale = getLocale();
        var document = invoiceService.document(invoice.getNumber(), invoice.getOrder().getTrackingToken());
        if (document.isEmpty()) {
            return;
        }
        var bytes = InvoicePdf.render(document.get(), invoiceService.bakeryHeader(), locale,
                (key, arguments) -> getTranslation(locale, key, arguments));
        var fileName = invoice.getNumber() + ".pdf";
        var viewer = new PdfViewer(DownloadHandler.fromInputStream(event -> new DownloadResponse(
                new ByteArrayInputStream(bytes), fileName, "application/pdf", bytes.length)));
        viewer.setFileName(fileName);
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
        dialog.open();
        pdfDialog = dialog;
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

    /**
     * The bakery's own details, in one place, for every invoice it will ever
     * print. Markdown rather than a form: what belongs in a letterhead is a
     * company number here and a registration number there, and a set of boxes
     * would be the wrong set of boxes somewhere.
     */
    private void openBakeryDetails() {
        var dialog = new com.vaadin.flow.component.dialog.Dialog();
        Translations.bind(dialog, dialog::setHeaderTitle, "billing.details.title");
        dialog.setWidth("42rem");

        var written = new ValueSignal<>(invoiceService.bakeryHeader());
        var markdown = new com.vaadin.flow.component.textfield.TextArea();
        Translations.bind(markdown, markdown::setLabel, "billing.details.header");
        Translations.bind(markdown, markdown::setHelperText, "billing.details.helper");
        Translations.bind(markdown, markdown::setPlaceholder, "billing.details.placeholder");
        markdown.setValueChangeMode(ValueChangeMode.LAZY);
        markdown.setWidthFull();
        markdown.setHeight("11rem");
        markdown.setValue(written.peek());
        // Cleaned on the way to the preview, because that is what the printed
        // document renders: the same safelist, so nothing looks right here and
        // disappears on paper.
        markdown.addValueChangeListener(event ->
                written.set(com.vaadin.bakery.base.SafeHtml.clean(event.getValue())));

        var preview = new com.vaadin.flow.component.markdown.Markdown(written);
        // Same as the printed document: a line break somebody typed is a line
        // break, or the preview is not a preview.
        preview.setLineBreaks(true);
        preview.addClassName("invoice-list__preview");

        var body = new Div(markdown, preview);
        body.addClassName("invoice-list__details");
        dialog.add(body);

        var save = Translations.bindText(new Button("", event -> {
            invoiceService.saveBakeryHeader(markdown.getValue());
            Notification.show(getTranslation("admin.saved"));
            dialog.close();
        }), "admin.save");
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.getFooter().add(Translations.bindText(new Button("", event -> dialog.close()), "admin.cancel"),
                save);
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
