package com.vaadin.bakery.ordering.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.Application;
import com.vaadin.bakery.TestLogin;
import com.vaadin.bakery.base.error.DomainException;
import com.vaadin.bakery.catalogue.CatalogueService;
import com.vaadin.bakery.ordering.CartLine;
import com.vaadin.bakery.ordering.Channel;
import com.vaadin.bakery.ordering.DaySlotLoad;
import com.vaadin.bakery.ordering.Order;
import com.vaadin.bakery.ordering.OrderService;
import com.vaadin.bakery.ordering.OrderState;
import com.vaadin.bakery.ordering.PickupLocation;
import com.vaadin.bakery.ordering.PickupLocationRepository;
import com.vaadin.bakery.ordering.SlotService;
import com.vaadin.bakery.people.CustomerService;
import com.vaadin.browserless.SpringBrowserlessTest;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.router.QueryParameters;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/**
 * BOARD-26 to BOARD-34. Moving an order's pickup: the staff until it is ready,
 * the customer while it is new, both checked like a new order.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class RescheduleBrowserlessTest extends SpringBrowserlessTest {

    @Autowired
    private OrderService orders;

    @Autowired
    private SlotService slots;

    @Autowired
    private PickupLocationRepository locations;

    @Autowired
    private CatalogueService catalogue;

    @Autowired
    private CustomerService customers;

    private int placed;

    private PickupLocation location() {
        return locations.findByActiveTrueOrderByNameAsc().getFirst();
    }

    /** Selectable days at least a day out, so the time of day the test runs at does not matter. */
    private List<LocalDate> days(PickupLocation location) {
        var from = slots.today().plusDays(2);
        return slots.load(location, from, from.plusDays(30), 0).stream()
                .filter(DaySlotLoad::isSelectable)
                .map(DaySlotLoad::date)
                .toList();
    }

    private Order place() {
        var location = location();
        var day = days(location).getFirst();
        var product = catalogue.availableProducts().stream()
                .filter(candidate -> candidate.getLeadTimeDays() == 0)
                .filter(candidate -> candidate.getAvailableWeekdays().isEmpty())
                .findFirst()
                .orElseThrow();
        var customer = customers.findOrCreate("Move", "Me" + placed, "move.me." + placed++ + "@example.test",
                "+34 600 000 004");
        return orders.place(List.of(new CartLine(product.getId(), 1, null)), customer, location, day,
                slots.nextPickupTime(location, day).orElseThrow(), Channel.PHONE, null, null);
    }

    /** BOARD-26. A confirmed order is moved by the staff, and the history says from where to where. */
    @Test
    void theStaffMoveAConfirmedOrder() {
        TestLogin.asBarista();
        var order = orders.changeState(place(), OrderState.CONFIRMED, "ordering.history.confirmed", null);
        var location = location();
        var later = days(location).get(1);
        var time = slots.options(location, later).getLast();

        orders.reschedule(order, location, later, time, null);

        var moved = orders.byReference(order.getReference()).orElseThrow();
        assertEquals(later, moved.getPickupDate());
        assertEquals(time, moved.getPickupTime());
        assertTrue(orders.historyLines(order.getReference()).stream()
                .anyMatch(entry -> "ordering.history.rescheduled".equals(entry.messageKey())
                        && entry.detail().endsWith(later + " " + time + " " + location.getName())),
                "the move is in the history");
    }

    /** BOARD-27. Once ready it stays where it is; and no move lands on a time the shop is closed at. */
    @Test
    void aReadyOrderOrAClosedTimeIsRefused() {
        var location = location();
        var order = place();
        var closed = location.getClosesAt();
        var day = days(location).get(1);

        assertEquals("ordering.slot.closedThen", assertThrows(DomainException.RuleViolation.class,
                () -> orders.reschedule(order, location, day, closed, null)).translationKey());

        var confirmed = orders.changeState(order, OrderState.CONFIRMED, "ordering.history.confirmed", null);
        var preparing = orders.changeState(confirmed, OrderState.IN_PREPARATION, "ordering.history.in_preparation",
                null);
        var ready = orders.changeState(preparing, OrderState.READY, "ordering.history.ready", null);
        assertEquals("ordering.reschedule.tooLate", assertThrows(DomainException.RuleViolation.class,
                () -> orders.reschedule(ready, location, day, slots.options(location, day).getFirst(), null))
                .translationKey());
    }

    /** BOARD-28. The customer moves a new order from the tracking page, and only a new one. */
    @Test
    void theCustomerMovesOnlyANewOrder() {
        var order = place();
        var location = location();
        var later = days(location).get(1);

        orders.rescheduleAsCustomer(order, location, later, slots.options(location, later).getFirst());
        assertEquals(later, orders.byReference(order.getReference()).orElseThrow().getPickupDate());

        var confirmed = orders.changeState(order, OrderState.CONFIRMED, "ordering.history.confirmed", null);
        assertEquals("ordering.reschedule.customerTooLate", assertThrows(DomainException.RuleViolation.class,
                () -> orders.rescheduleAsCustomer(confirmed, location, later,
                        slots.options(location, later).getLast())).translationKey());
    }

    /** BOARD-29. The tracking page offers the move while the order is new, and not after. */
    @Test
    void theTrackingPageOffersTheMoveWhileTheOrderIsNew() {
        var order = place();
        UI.getCurrent().navigate("track/" + order.getReference(), QueryParameters.of("t", order.getTrackingToken()));
        assertFalse(find(Button.class).withText("Change pickup").all().isEmpty(), "a new order can be moved");

        test(find(Button.class).withText("Change pickup").single()).click();
        assertFalse(find(PickupChangeDialog.class).all().isEmpty(), "the button opens the picker");

        orders.changeState(order, OrderState.CONFIRMED, "ordering.history.confirmed", null);
        UI.getCurrent().navigate("track/" + order.getReference(), QueryParameters.of("t", order.getTrackingToken()));
        assertTrue(find(Button.class).withText("Change pickup").all().isEmpty(),
                "a confirmed one is a phone call");
    }

    @Autowired
    private com.vaadin.bakery.people.UserRepository users;

    private long entries(Order order, String key) {
        return orders.historyLines(order.getReference()).stream()
                .filter(entry -> key.equals(entry.messageKey()))
                .count();
    }

    /** BOARD-30. The customer changes the lines of a new order, as theirs, and not of a confirmed one. */
    @Test
    void theCustomerChangesTheLinesOfANewOrder() {
        var order = place();
        var line = orders.detailLines(order.getReference()).getFirst();

        orders.updateLinesAsCustomer(order, List.of(new CartLine(line.productId(), 3, "Sliced")));

        var changed = orders.byReference(order.getReference()).orElseThrow();
        assertEquals(3, changed.getItems().getFirst().getQuantity());
        assertTrue(orders.historyLines(order.getReference()).stream()
                .anyMatch(entry -> "ordering.history.linesChanged".equals(entry.messageKey())
                        && entry.authorName() == null), "written down as the customer's");

        var confirmed = orders.changeState(changed, OrderState.CONFIRMED, "ordering.history.confirmed", null);
        assertEquals("ordering.edit.customerTooLate", assertThrows(DomainException.RuleViolation.class,
                () -> orders.updateLinesAsCustomer(confirmed, List.of(new CartLine(line.productId(), 1, null))))
                .translationKey());
    }

    /** BOARD-31. A product added to an order is held to its notice against the pickup day. */
    @Test
    void anAddedProductNeedsItsNotice() {
        var order = place();
        var line = orders.detailLines(order.getReference()).getFirst();
        var slow = catalogue.availableProducts().stream()
                .filter(candidate -> candidate.getLeadTimeDays() >= 3)
                .findFirst()
                .orElseThrow();
        var pickup = order.getPickupDate();
        org.junit.jupiter.api.Assumptions.assumeTrue(pickup.isBefore(slots.today().plusDays(slow.getLeadTimeDays())),
                "the order is too soon for " + slow.getName());

        var refused = assertThrows(DomainException.RuleViolation.class, () -> orders.updateLinesAsCustomer(order,
                List.of(new CartLine(line.productId(), 1, null), new CartLine(slow.getId(), 1, null))));
        assertEquals("ordering.product.tooSoon", refused.translationKey());
    }

    /** BOARD-32. Taking an order in the kitchen and changing its internal note are in the history, with who. */
    @Test
    void theKitchenAndTheNoteAreInTheHistory() {
        var order = place();
        var baker = users.findByEmailIgnoreCase("baker@bakery.test").orElseThrow();
        var barista = users.findByEmailIgnoreCase("barista@bakery.test").orElseThrow();

        orders.assign(order, baker);
        orders.updateInternalNote(order.getReference(), "Box it", barista);
        orders.updateInternalNote(order.getReference(), "Box it", barista);

        assertTrue(orders.historyLines(order.getReference()).stream()
                .anyMatch(entry -> "ordering.history.assigned".equals(entry.messageKey())
                        && baker.getFullName().equals(entry.authorName())), "taken, by the baker");
        assertEquals(1, entries(order, "ordering.history.noteChanged"), "once: saving the same note is no change");
    }

    /** BOARD-33. The tracking page offers the item change while new, says who did what, and keeps the staff's notes to the staff. */
    @Test
    void theTrackingPageShowsWhoAndHidesTheStaffEntries() {
        var order = place();
        var baker = users.findByEmailIgnoreCase("baker@bakery.test").orElseThrow();
        orders.assign(order, baker);
        orders.updateInternalNote(order.getReference(), "Regular customer", baker);

        UI.getCurrent().navigate("track/" + order.getReference(), QueryParameters.of("t", order.getTrackingToken()));

        assertFalse(find(Button.class).withText("Change items").all().isEmpty(), "a new order can be changed");
        var page = find(TrackingView.class).single().getElement().getTextRecursively();
        assertTrue(page.contains("by you"), "the customer's own entries are theirs: " + page);
        assertFalse(page.contains("Taken by the kitchen") || page.contains("Internal note changed"),
                "the staff's bookkeeping stays off the customer's page: " + page);
    }

    /**
     * BOARD-34. Saving the same lines changes nothing, the version included,
     * so the screen that saved can save again. Replacing the items with equal
     * ones bumped the version, and the customer's next change was refused as a
     * concurrent edit nobody had made.
     */
    @Test
    void savingTheSameLinesLeavesTheOrderAsItWas() {
        var order = place();
        var line = orders.detailLines(order.getReference()).getFirst();
        var same = List.of(new CartLine(line.productId(), line.quantity(), line.comment()));

        orders.updateLinesAsCustomer(order, same);
        assertEquals(order.getVersion(), orders.byReference(order.getReference()).orElseThrow().getVersion(),
                "nothing changed, so the version did not either");

        orders.updateLinesAsCustomer(order, List.of(new CartLine(line.productId(), line.quantity() + 1, null)));
        assertEquals(line.quantity() + 1,
                orders.byReference(order.getReference()).orElseThrow().getItems().getFirst().getQuantity());
    }
}
