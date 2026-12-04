package com.vaadin.bakery.ordering;

/**
 * An order was placed, moved, reassigned or had its lines changed, by any
 * screen. Published inside the transaction and acted on after it commits, so a
 * listener reads what was written.
 */
public record OrderChanged(Long orderId) {
}
