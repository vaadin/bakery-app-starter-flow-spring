package com.vaadin.bakery.billing;

import com.vaadin.bakery.base.Money;
import java.io.ByteArrayOutputStream;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.FontFactory;
import org.openpdf.text.Image;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.Rectangle;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;

/**
 * An invoice as a PDF, the one document an invoice is.
 *
 * Letterhead, number and dates, who is billed, the lines, VAT per rate, the
 * totals and the terms. It opens in the application's PDF viewer, and it is
 * what prints: the viewer hands the same bytes to the browser in a new tab.
 *
 * Written with OpenPDF, which is pure Java and runs nothing outside the JVM.
 * Helvetica in the Windows Latin 1 encoding, which covers Spanish and the euro
 * sign without embedding a font.
 */
public final class InvoicePdf {

    /** The words, in the reader's language, from the same bundles as the page. */
    @FunctionalInterface
    public interface Words {
        String get(String key, Object... arguments);
    }

    /** The bytes of an image the letterhead links, or nothing. */
    @FunctionalInterface
    public interface Images {
        Optional<byte[]> fetch(String url);
    }

    /** A letterhead line that is only an image: `![alt](url)`. */
    private static final Pattern IMAGE = Pattern.compile("^\\s*!\\[[^\\]]*\\]\\((\\S+?)\\)\\s*$");
    private static final float LOGO_HEIGHT = 48;

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy");
    private static final String ENCODING = "Cp1252";
    private static final Font TITLE = font(16, Font.BOLD);
    private static final Font BODY = font(10, Font.NORMAL);
    private static final Font STRONG = font(10, Font.BOLD);
    private static final Font SMALL = font(8, Font.NORMAL);

    private InvoicePdf() {
    }

    public static byte[] render(InvoiceDocument invoice, String letterhead, Locale locale, Words words) {
        return render(invoice, letterhead, locale, words, url -> Optional.empty());
    }

    public static byte[] render(InvoiceDocument invoice, String letterhead, Locale locale, Words words,
            Images images) {
        var bytes = new ByteArrayOutputStream();
        var document = new Document(PageSize.A4, 56, 56, 56, 56);
        PdfWriter.getInstance(document, bytes);
        document.open();
        var dates = DATE.withLocale(locale);

        if (letterhead == null || letterhead.isBlank()) {
            document.add(new Paragraph(words.get("app.name"), TITLE));
        } else {
            // The letterhead is markdown written for the preview. Here it is
            // lines: a line that is only an image is the image, the first line
            // of text is the name, and the rest are the address. An image that
            // cannot be fetched is left out rather than printed as its markdown.
            boolean named = false;
            for (var line : letterhead.lines().toList()) {
                var image = IMAGE.matcher(line);
                if (image.matches()) {
                    images.fetch(image.group(1)).flatMap(InvoicePdf::logo).ifPresent(document::add);
                    continue;
                }
                var text = plain(line);
                if (!text.isBlank()) {
                    document.add(new Paragraph(text, named ? BODY : TITLE));
                    named = true;
                }
            }
        }
        spacer(document);
        if (invoice.status() == InvoiceStatus.VOID) {
            document.add(new Paragraph(words.get("billing.print.void"), TITLE));
        }
        document.add(new Paragraph(words.get("billing.print.number", invoice.number()), STRONG));
        document.add(new Paragraph(words.get("billing.print.issued", invoice.issuedAt().format(dates),
                invoice.dueAt().format(dates)), BODY));
        spacer(document);

        document.add(new Paragraph(words.get("billing.print.billTo"), STRONG));
        document.add(new Paragraph(invoice.billingName(), BODY));
        document.add(new Paragraph(invoice.billingEmail(), BODY));
        if (invoice.hasAddress()) {
            document.add(new Paragraph(invoice.street(), BODY));
            document.add(new Paragraph(invoice.postalCode() + " " + invoice.city(), BODY));
        }
        if (invoice.vatId() != null && !invoice.vatId().isBlank()) {
            document.add(new Paragraph(words.get("billing.print.vatId", invoice.vatId()), BODY));
        }
        spacer(document);

        var lines = table(new float[] { 4.4f, 1.5f, 2, 1.2f, 2 });
        header(lines, words.get("billing.print.description"), words.get("billing.print.quantity"),
                words.get("billing.print.unit"), words.get("billing.print.vat"), words.get("billing.print.net"));
        invoice.lines().forEach(line -> row(lines, line.description(), String.valueOf(line.quantity()),
                line.unitPrice().format(locale), words.get("billing.print.percent", line.vatRatePercent()),
                line.net().format(locale)));
        document.add(lines);
        spacer(document);

        // VAT per rate, which is what an accountant reads.
        var perRate = new LinkedHashMap<Integer, int[]>();
        invoice.lines().forEach(line -> {
            var slot = perRate.computeIfAbsent(line.vatRatePercent(), key -> new int[2]);
            slot[0] += line.net().cents();
            slot[1] += line.vat().cents();
        });
        var vat = table(new float[] { 2, 2, 2 });
        vat.setWidthPercentage(50);
        vat.setHorizontalAlignment(Element.ALIGN_RIGHT);
        header(vat, words.get("billing.print.rate"), words.get("billing.print.net"), words.get("billing.print.vat"));
        perRate.forEach((rate, amounts) -> row(vat, words.get("billing.print.percent", rate),
                Money.ofCents(amounts[0]).format(locale), Money.ofCents(amounts[1]).format(locale)));
        document.add(vat);
        spacer(document);

        for (var total : new String[] { words.get("cart.net", invoice.net().format(locale)),
                words.get("cart.vat", invoice.vat().format(locale)) }) {
            var paragraph = new Paragraph(total, BODY);
            paragraph.setAlignment(Element.ALIGN_RIGHT);
            document.add(paragraph);
        }
        var gross = new Paragraph(words.get("cart.gross", invoice.gross().format(locale)), STRONG);
        gross.setAlignment(Element.ALIGN_RIGHT);
        document.add(gross);
        spacer(document);

        document.add(new Paragraph(invoice.paid()
                ? words.get("billing.print.paid")
                : words.get("billing.print.terms", invoice.dueAt().format(dates)), SMALL));
        document.close();
        return bytes.toByteArray();
    }

    private static Font font(float size, int style) {
        return FontFactory.getFont(FontFactory.HELVETICA, ENCODING, false, size, style);
    }

    /** A markdown line as the text it shows: no heading marks, no emphasis. */
    static String plain(String markdown) {
        return markdown.replaceFirst("^\\s*#+\\s*", "").replaceAll("[*_`]", "").strip();
    }

    /** An image scaled to the letterhead's height, or nothing if it is not one. */
    private static Optional<Image> logo(byte[] bytes) {
        try {
            var image = Image.getInstance(bytes);
            image.scaleToFit(LOGO_HEIGHT * 4, LOGO_HEIGHT);
            image.setSpacingAfter(6);
            return Optional.of(image);
        } catch (Exception notAnImage) {
            return Optional.empty();
        }
    }

    private static void spacer(Document document) {
        document.add(new Paragraph(" ", SMALL));
    }

    private static PdfPTable table(float[] widths) {
        var table = new PdfPTable(widths);
        table.setWidthPercentage(100);
        return table;
    }

    private static void header(PdfPTable table, String... texts) {
        for (int index = 0; index < texts.length; index++) {
            table.addCell(cell(texts[index], STRONG, index > 0));
        }
    }

    private static void row(PdfPTable table, String... texts) {
        for (int index = 0; index < texts.length; index++) {
            table.addCell(cell(texts[index], BODY, index > 0));
        }
    }

    /** Text on the left, numbers on the right, a rule under each row and nothing else. */
    private static PdfPCell cell(String text, Font font, boolean number) {
        var cell = new PdfPCell(new Phrase(text, font));
        cell.setBorder(Rectangle.BOTTOM);
        cell.setPaddingBottom(4);
        cell.setPaddingLeft(8);
        cell.setHorizontalAlignment(number ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT);
        return cell;
    }
}
