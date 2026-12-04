package com.vaadin.bakery.ordering;

/**
 * An order was handed over. Published inside the transaction that moved it,
 * and acted on there: billing issues the invoice, so a refusal, a business
 * customer with no billing address, undoes the hand-over with it.
 */
public record OrderPickedUp(Order order) {
}
