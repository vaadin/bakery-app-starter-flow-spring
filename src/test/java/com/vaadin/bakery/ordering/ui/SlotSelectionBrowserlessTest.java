package com.vaadin.bakery.ordering.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.Application;
import com.vaadin.bakery.catalogue.ProductRepository;
import com.vaadin.bakery.ordering.CartLine;
import com.vaadin.bakery.ordering.Channel;
import com.vaadin.bakery.ordering.DaySlotLoad;
import com.vaadin.bakery.ordering.OrderService;
import com.vaadin.bakery.people.CustomerService;
import com.vaadin.bakery.ordering.CartSignals;
import com.vaadin.bakery.ordering.PickupClosure;
import com.vaadin.bakery.ordering.PickupClosureRepository;
import com.vaadin.bakery.ordering.PickupLocationRepository;
import com.vaadin.bakery.ordering.SlotService;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * CART-04, CART-05 and CART-08. The picker itself is a browser component, so
 * what is asserted here is the rule set it is configured with: which days are
 * disabled, why, and what the default time is.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
// One test here fills a slot, and a filled slot must not follow the others out.
@org.springframework.transaction.annotation.Transactional
class SlotSelectionBrowserlessTest {

    @Autowired
    private SlotService slots;

    @Autowired
    private PickupLocationRepository locations;

    @Autowired
    private PickupClosureRepository closures;

    @Autowired
    private ProductRepository products;

    @Autowired
    private Clock clock;

    @Autowired
    private OrderService orderService;

    @Autowired
    private CustomerService customers;

    @Test
    void closedWeekdaysAreNeverSelectable() {
        var bakery = locations.findAll().stream()
                .filter(location -> location.getClosedWeekdays().contains(DayOfWeek.SUNDAY))
                .findFirst()
                .orElseThrow();

        var load = slots.load(bakery, LocalDate.now(clock), LocalDate.now(clock).plusDays(30), 0);

        assertTrue(load.stream()
                .filter(day -> day.date().getDayOfWeek() == DayOfWeek.SUNDAY)
                .allMatch(day -> !day.isSelectable()), "every Sunday is closed for this location");
    }

    @Test
    void aClosureDisablesTheDayAndSaysWhy() {
        var location = locations.findAll().getFirst();
        var closure = closures.findAll().stream()
                .filter(candidate -> candidate.getLocation() == null)
                .filter(candidate -> !candidate.getDate().isBefore(LocalDate.now(clock)))
                .findFirst()
                .orElseGet(() -> {
                    var created = new PickupClosure();
                    created.setDate(LocalDate.now(clock).plusDays(9));
                    created.setReason("Test closure");
                    created.setKind(PickupClosure.ClosureKind.HOLIDAY);
                    return closures.save(created);
                });

        var load = slots.load(location, closure.getDate(), closure.getDate(), 0);

        assertEquals(1, load.size());
        assertFalse(load.getFirst().isSelectable());
        assertEquals(closure.getReason(), load.getFirst().closedReason(),
                "the reason is what the picker shows, not a generic message");
        assertEquals("closed", load.getFirst().partName());
    }

    @Test
    void leadTimeMovesTheEarliestPossibleDay() {
        var location = locations.findAll().getFirst();
        var cake = products.findAll().stream()
                .filter(product -> product.getLeadTimeDays() >= 2)
                .findFirst()
                .orElseThrow();

        var load = slots.load(location, LocalDate.now(clock), LocalDate.now(clock).plusDays(10),
                cake.getLeadTimeDays());

        var tomorrow = LocalDate.now(clock).plusDays(1);
        assertFalse(load.stream()
                .filter(day -> day.date().equals(tomorrow))
                .findFirst()
                .orElseThrow()
                .isSelectable(), "a two day cake cannot be picked up tomorrow");
    }

    @Test
    void anOpenDayIsMarkedFree() {
        var location = locations.findAll().getFirst();
        var load = slots.load(location, LocalDate.now(clock), LocalDate.now(clock).plusDays(20), 0).stream()
                .filter(day -> day.isSelectable())
                .findFirst()
                .orElseThrow();

        assertEquals("free", load.partName(), "there is no capacity, so an open day is just open");
    }

    @Test
    void theDefaultTimeIsTheFirstTimeOfTheDay() {
        var location = locations.findAll().getFirst();
        var date = slots.load(location, LocalDate.now(clock).plusDays(3), LocalDate.now(clock).plusDays(20), 0)
                .stream()
                .filter(day -> day.isSelectable())
                .findFirst()
                .orElseThrow()
                .date();

        var next = slots.nextPickupTime(location, date);

        assertEquals(location.getOpensAt(), next.orElseThrow(), "on a day ahead, opening time");
        assertEquals(next.get(), slots.options(location, date).getFirst());
    }

    /**
     * CART-11. A shop that closes at midday offers no pickup time while it is
     * closed, and an order for one of those times is refused by the service,
     * whatever the picker offered.
     */
    @Test
    void aShopClosedAtMiddayOffersNoTimeThenAndRefusesOne() {
        var location = locations.findAll().stream()
                .filter(candidate -> candidate.getSecondOpensAt() != null)
                .findFirst()
                .orElseThrow(() -> new AssertionError("the dataset has a shop that closes at midday"));
        var product = products.findByAvailableTrueOrderBySortOrderAsc().stream()
                .filter(candidate -> candidate.getLeadTimeDays() == 0)
                .findFirst()
                .orElseThrow();
        var date = slots.load(location, LocalDate.now(clock).plusDays(10),
                        LocalDate.now(clock).plusDays(20), 0).stream()
                .filter(DaySlotLoad::isSelectable)
                .findFirst()
                .orElseThrow()
                .date();
        var closed = location.getClosesAt();

        var options = slots.options(location, date);
        assertFalse(options.contains(closed), "nothing at " + closed + ", when it has just closed");
        assertTrue(options.stream().noneMatch(time -> !time.isBefore(closed)
                        && time.isBefore(location.getSecondOpensAt())),
                "and nothing until it opens again: " + options);
        assertTrue(options.contains(location.getSecondOpensAt()), "then it offers times again");

        var customer = customers.findOrCreate("Midday", "Closed", "midday.closed@example.test", "+34 600 000 002");
        var refused = org.junit.jupiter.api.Assertions.assertThrows(
                com.vaadin.bakery.base.error.DomainException.RuleViolation.class,
                () -> orderService.place(List.of(new CartLine(product.getId(), 1, null)), customer, location, date,
                        closed, Channel.ONLINE, null, null));
        assertEquals("ordering.slot.closedThen", refused.translationKey());
    }
}
