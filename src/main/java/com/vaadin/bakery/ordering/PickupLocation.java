package com.vaadin.bakery.ordering;

import com.vaadin.bakery.base.AbstractEntity;
import com.vaadin.bakery.people.Address;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

@Entity
public class PickupLocation extends AbstractEntity {

    @NotBlank
    @Size(max = 96)
    @Column(nullable = false, unique = true, length = 96)
    private String name;

    @Embedded
    private Address address = new Address();

    @NotNull
    @Column(nullable = false)
    private LocalTime opensAt = LocalTime.of(8, 0);

    @NotNull
    @Column(nullable = false)
    private LocalTime closesAt = LocalTime.of(20, 0);

    /**
     * A second period the same day, for a shop that closes at midday: both
     * set, or neither for one period from opening to closing.
     */
    private LocalTime secondOpensAt;

    private LocalTime secondClosesAt;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "location_closed_weekday", joinColumns = @JoinColumn(name = "location_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "day_of_week", length = 16)
    private Set<DayOfWeek> closedWeekdays = EnumSet.of(DayOfWeek.SUNDAY);

    @Column(nullable = false)
    private boolean active = true;

    public boolean isOpenOn(DayOfWeek day) {
        return active && !closedWeekdays.contains(day);
    }

    /** One stretch of opening hours: from {@code opens}, up to but not including {@code closes}. */
    public record Period(LocalTime opens, LocalTime closes) {

        public boolean contains(LocalTime time) {
            return !time.isBefore(opens) && time.isBefore(closes);
        }
    }

    /** The opening periods of an open day, one or two, in order. */
    public List<Period> periods() {
        var first = new Period(opensAt, closesAt);
        if (secondOpensAt == null || secondClosesAt == null) {
            return List.of(first);
        }
        return List.of(first, new Period(secondOpensAt, secondClosesAt));
    }

    /**
     * The opening hours in words, "08:00 to 14:00, 17:00 to 20:30", from the
     * reader's bundle through {@code words}: {@code admin.location.hoursRange}
     * for a period and {@code admin.location.hoursAnd} to join two.
     */
    public String describeHours(java.util.function.BiFunction<String, Object[], String> words) {
        return periods().stream()
                .map(period -> words.apply("admin.location.hoursRange",
                        new Object[] {period.opens().toString(), period.closes().toString()}))
                .reduce((first, second) -> words.apply("admin.location.hoursAnd", new Object[] {first, second}))
                .orElse("");
    }

    public boolean isOpenAt(LocalTime time) {
        return periods().stream().anyMatch(period -> period.contains(time));
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Address getAddress() {
        return address;
    }

    public void setAddress(Address address) {
        this.address = address;
    }

    public LocalTime getOpensAt() {
        return opensAt;
    }

    public void setOpensAt(LocalTime opensAt) {
        this.opensAt = opensAt;
    }

    public LocalTime getClosesAt() {
        return closesAt;
    }

    public void setClosesAt(LocalTime closesAt) {
        this.closesAt = closesAt;
    }

    public LocalTime getSecondOpensAt() {
        return secondOpensAt;
    }

    public void setSecondOpensAt(LocalTime secondOpensAt) {
        this.secondOpensAt = secondOpensAt;
    }

    public LocalTime getSecondClosesAt() {
        return secondClosesAt;
    }

    public void setSecondClosesAt(LocalTime secondClosesAt) {
        this.secondClosesAt = secondClosesAt;
    }

    public Set<DayOfWeek> getClosedWeekdays() {
        return closedWeekdays;
    }

    public void setClosedWeekdays(Set<DayOfWeek> closedWeekdays) {
        this.closedWeekdays = closedWeekdays;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    @Override
    public String toString() {
        return name;
    }
}
