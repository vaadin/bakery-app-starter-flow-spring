package com.vaadin.bakery.catalogue;

/**
 * The kinds of VAT rate a product can carry, as the EU VAT Directive shapes
 * them since 2022/542: one standard rate, reduced rates, a super-reduced rate
 * below 5 percent for essentials, and zero.
 *
 * The kind belongs to the product and the percentage belongs to the country,
 * so the percentage is not here: it is a row of {@link VatRateSetting}, edited
 * next to the invoice header, and copied onto every order line when the order
 * is placed. The values below are only what a fresh database is seeded with,
 * Spain's: 21, 10, 4 and 0, with all bread at 4 since February 2025.
 */
public enum VatRate {
    STANDARD(21), REDUCED(10), SUPER_REDUCED(4), ZERO(0);

    private final int defaultPercent;

    VatRate(int defaultPercent) {
        this.defaultPercent = defaultPercent;
    }

    /** What a database with no row for this kind uses. */
    public int defaultPercent() {
        return defaultPercent;
    }

    /** Zero is zero by definition, so it is never a setting. */
    public boolean isEditable() {
        return this != ZERO;
    }

    public String translationKey() {
        return "catalogue.vat." + name();
    }
}
