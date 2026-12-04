package com.vaadin.bakery.catalogue;

import com.vaadin.bakery.base.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** The percentage one kind of VAT rate stands for, in the country the bakery is in. */
@Entity
public class VatRateSetting extends AbstractEntity {

    @NotNull
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, unique = true, length = 16)
    private VatRate rate;

    @Min(0)
    @Max(100)
    @Column(nullable = false)
    private int percent;

    public VatRate getRate() {
        return rate;
    }

    public void setRate(VatRate rate) {
        this.rate = rate;
    }

    public int getPercent() {
        return percent;
    }

    public void setPercent(int percent) {
        this.percent = percent;
    }
}
