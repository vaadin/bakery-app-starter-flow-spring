package com.vaadin.bakery.ordering;

import java.time.LocalDate;

/**
 * What the date picker needs to know about one day: whether it can be picked,
 * and why not when it cannot. There is no capacity: a pickup time only says
 * when to have the order ready.
 */
public record DaySlotLoad(LocalDate date, boolean closed, String closedReason) {

    public boolean isSelectable() {
        return !closed;
    }

    /** The date picker's part name for the day. */
    public String partName() {
        return closed ? "closed" : "free";
    }
}
