package com.vaadin.bakery.catalogue;

import java.util.EnumMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What each kind of VAT rate is worth, in percent.
 *
 * Read on every cart change and every line of the order editor, so the four
 * numbers are held in memory and read again only when they are saved here.
 * A kind with no row falls back to {@link VatRate#defaultPercent()}.
 *
 * Changing a percentage changes what new orders are charged and nothing else:
 * an order line copies the percentage when the order is placed, and an invoice
 * line copies it from the order line.
 */
@Service
public class VatRates {

    private final VatRateSettingRepository settings;
    private volatile Map<VatRate, Integer> percents;

    public VatRates(VatRateSettingRepository settings) {
        this.settings = settings;
    }

    public int percent(VatRate rate) {
        return rate.isEditable() ? all().get(rate) : 0;
    }

    /** Every kind, in the enum's order, with its percentage. */
    @Transactional(readOnly = true)
    public Map<VatRate, Integer> all() {
        var known = percents;
        if (known == null) {
            var read = new EnumMap<VatRate, Integer>(VatRate.class);
            for (var rate : VatRate.values()) {
                read.put(rate, rate.defaultPercent());
            }
            settings.findAll().stream()
                    .filter(row -> row.getRate().isEditable())
                    .forEach(row -> read.put(row.getRate(), row.getPercent()));
            known = Map.copyOf(read);
            percents = known;
        }
        return new EnumMap<>(known);
    }

    @Transactional
    public void save(Map<VatRate, Integer> changed) {
        var rows = settings.findAll();
        changed.forEach((rate, percent) -> {
            if (!rate.isEditable()) {
                return;
            }
            if (percent == null || percent < 0 || percent > 100) {
                throw new IllegalArgumentException("A VAT percentage is between 0 and 100: " + percent);
            }
            var row = rows.stream().filter(candidate -> candidate.getRate() == rate).findFirst()
                    .orElseGet(() -> {
                        var created = new VatRateSetting();
                        created.setRate(rate);
                        return created;
                    });
            row.setPercent(percent);
            settings.save(row);
        });
        percents = null;
    }
}
