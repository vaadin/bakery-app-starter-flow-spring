package com.vaadin.bakery.ordering;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.vaadin.bakery.Application;
import com.vaadin.bakery.TestLogin;
import com.vaadin.bakery.ordering.ui.KitchenBoardView;
import com.vaadin.browserless.SpringBrowserlessTest;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * KIT-11. Reloading the board twice leaves the board it had once.
 *
 * The smallest form of the defect: no view, no session, no second user. Just
 * the service, reloaded twice.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
class KitchenBoardReloadTest extends SpringBrowserlessTest {

    @Autowired
    private KitchenBoard board;

    /**
     * With a board open, which is the case that fails. The same two reloads
     * with nobody watching are fine, so the difference is an attached view
     * whose effect is subscribed to the shared list.
     */
    @Test
    void reloadingTwiceDoesNotDoubleTheBoardWithABoardOpen() {
        TestLogin.asBaker();
        navigate(KitchenBoardView.class);

        board.reload();
        int afterOne = board.snapshot().size();

        board.reload();

        assertEquals(afterOne, board.snapshot().size(),
                "the same kitchen, not the same kitchen twice");
    }

    @Test
    void noOrderAppearsOnTheBoardMoreThanOnce() {
        TestLogin.asBaker();
        navigate(KitchenBoardView.class);
        board.reload();
        board.reload();
        board.reload();

        var counts = board.snapshot().stream()
                .collect(Collectors.groupingBy(KitchenTicket::orderId, Collectors.counting()));
        var repeated = counts.entrySet().stream().filter(entry -> entry.getValue() > 1).toList();

        assertEquals(0, repeated.size(), "every order is on the wall once, repeated: " + repeated);
    }

    @Autowired
    private OrderService orders;

    @Autowired
    private SlotService slots;

    @Autowired
    private PickupLocationRepository locations;

    @Autowired
    private com.vaadin.bakery.catalogue.CatalogueService catalogue;

    @Autowired
    private com.vaadin.bakery.people.CustomerService customers;

    /**
     * KIT-14. An order placed and moved somewhere other than the kitchen
     * reaches the kitchen. The board loaded once and heard only its own moves,
     * so an order put into preparation from the order board never showed up
     * on the wall until the application restarted.
     */
    @Test
    void anOrderMovedOnTheOrderBoardReachesTheKitchen() {
        TestLogin.asAdmin();
        navigate(KitchenBoardView.class);
        board.ensureLoaded();

        // Today or tomorrow, the two days the kitchen shows, whichever some
        // location still hands orders over on.
        record Pickup(PickupLocation location, java.time.LocalDate date, java.time.LocalTime time) {
        }
        var pickup = java.util.stream.Stream.of(slots.today(), slots.today().plusDays(1))
                .flatMap(day -> locations.findByActiveTrueOrderByNameAsc().stream()
                        .filter(candidate -> slots.load(candidate, day, day, 0).getFirst().isSelectable())
                        .flatMap(candidate -> slots.nextPickupTime(candidate, day).stream()
                                .map(time -> new Pickup(candidate, day, time))))
                .findFirst()
                .orElseThrow(() -> new AssertionError("some location is open today or tomorrow: "
                        + slots.today()));
        var tomorrow = pickup.date();
        var location = pickup.location();
        var product = catalogue.availableProducts().stream()
                .filter(candidate -> candidate.getLeadTimeDays() == 0 && candidate.isAvailableOn(tomorrow.getDayOfWeek()))
                .findFirst()
                .orElseThrow();
        var customer = customers.findOrCreate("Manlo", "Kitchen", "manlo.kitchen@example.test", "+34 600 000 003");
        var placed = orders.place(java.util.List.of(new CartLine(product.getId(), 1, null)), customer, location,
                tomorrow, pickup.time(), Channel.ONLINE, null, null);

        var confirmed = orders.changeState(placed, OrderState.CONFIRMED, "ordering.history.confirmed", null);
        orders.changeState(confirmed, OrderState.IN_PREPARATION, "ordering.history.in_preparation", null);

        var ticket = board.snapshot().stream().filter(candidate -> candidate.orderId().equals(placed.getId()))
                .findFirst();
        assertEquals(java.util.Optional.of(OrderState.IN_PREPARATION), ticket.map(KitchenTicket::state),
                "on the wall, in preparation");
    }

    @Autowired
    private com.vaadin.bakery.billing.InvoiceService invoices;

    @Autowired
    private com.vaadin.bakery.people.UserRepository users;

    /**
     * INV-11. An order handed over from the kitchen has its invoice. Only the
     * order panel issued one, so an order picked up at the kitchen's hand-over
     * button was picked up with no invoice at all.
     */
    @Test
    void anOrderHandedOverInTheKitchenIsInvoiced() {
        TestLogin.asAdmin();
        navigate(KitchenBoardView.class);
        board.ensureLoaded();
        // Today or tomorrow, the two days the kitchen shows, whichever some
        // location still hands orders over on.
        record Pickup(PickupLocation location, java.time.LocalDate date, java.time.LocalTime time) {
        }
        var pickup = java.util.stream.Stream.of(slots.today(), slots.today().plusDays(1))
                .flatMap(candidateDay -> locations.findByActiveTrueOrderByNameAsc().stream()
                        .filter(candidate -> slots.load(candidate, candidateDay, candidateDay, 0).getFirst()
                                .isSelectable())
                        .flatMap(candidate -> slots.nextPickupTime(candidate, candidateDay).stream()
                                .map(time -> new Pickup(candidate, candidateDay, time))))
                .findFirst()
                .orElseThrow(() -> new AssertionError("some location is open today or tomorrow"));
        var day = pickup.date();
        var location = pickup.location();
        var when = pickup.time();
        var product = catalogue.availableProducts().stream()
                .filter(candidate -> candidate.getLeadTimeDays() == 0 && candidate.getAvailableWeekdays().isEmpty())
                .findFirst()
                .orElseThrow();
        var customer = customers.findOrCreate("Handed", "Over", "handed.over@example.test", "+34 600 000 005");
        var placed = orders.place(java.util.List.of(new CartLine(product.getId(), 2, null)), customer, location, day,
                when, Channel.COUNTER, null, null);
        var ready = orders.changeState(orders.changeState(orders.changeState(placed, OrderState.CONFIRMED,
                "ordering.history.confirmed", null), OrderState.IN_PREPARATION, "ordering.history.in_preparation",
                null), OrderState.READY, "ordering.history.ready", null);
        var barista = users.findByEmailIgnoreCase("barista@bakery.test").orElseThrow();
        var ticket = board.snapshot().stream().filter(candidate -> candidate.orderId().equals(ready.getId()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("the ready order is on the board"));

        board.advance(ticket, OrderState.PICKED_UP, barista);

        var invoice = invoices.forOrder(orders.byReference(placed.getReference()).orElseThrow());
        assertEquals(true, invoice.isPresent(), "handed over in the kitchen, and invoiced");
    }
}
