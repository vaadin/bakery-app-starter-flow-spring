package com.vaadin.bakery.ordering.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.Application;
import com.vaadin.bakery.TestLogin;
import com.vaadin.bakery.base.error.DomainException;
import com.vaadin.bakery.ordering.LocationService;
import com.vaadin.bakery.ordering.PickupLocation;
import com.vaadin.bakery.ordering.SlotService;
import java.time.LocalTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/** ADM-15 to ADM-19. The pickup locations, which had no screen and were changed in SQL. */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class LocationAdminBrowserlessTest extends com.vaadin.browserless.SpringBrowserlessTest {

    @Autowired
    private LocationService locations;

    @Autowired
    private SlotService slots;

    @BeforeEach
    void signIn() {
        TestLogin.asAdmin();
    }

    /** ADM-15. Every seeded location is listed. */
    @Test
    void theLocationsAreListed() {
        var view = navigate(LocationAdminView.class);

        var listed = view.grid().getGenericDataView().getItems().map(PickupLocation::getName).toList();
        assertEquals(locations.all().stream().map(PickupLocation::getName).toList(), listed);
        assertTrue(listed.size() >= 3, "the shop, the stall and the kiosk: " + listed);
    }

    /**
     * ADM-16. A shop that closes at midday: the second period adds the
     * afternoon times, and nothing is offered while it is closed.
     */
    @Test
    void aSecondPeriodSplitsTheDay() {
        var location = locations.all().stream().filter(candidate -> candidate.getSecondOpensAt() == null)
                .findFirst().orElseThrow();
        var opens = location.getOpensAt();
        var closes = location.getClosesAt();
        try {
            location.setOpensAt(LocalTime.of(9, 0));
            location.setClosesAt(LocalTime.of(13, 0));
            location.setSecondOpensAt(LocalTime.of(17, 0));
            location.setSecondClosesAt(LocalTime.of(20, 0));
            var saved = locations.save(location);

            var times = slots.pickupTimes(saved);
            assertTrue(times.contains(LocalTime.of(12, 45)) && times.contains(LocalTime.of(17, 0)), times.toString());
            assertTrue(times.stream().noneMatch(time -> !time.isBefore(LocalTime.of(13, 0))
                    && time.isBefore(LocalTime.of(17, 0))), "nothing while it is closed: " + times);
            assertEquals(LocalTime.of(0, 15), LocalTime.ofSecondOfDay(
                    times.get(1).toSecondOfDay() - times.get(0).toSecondOfDay()), "every 15 minutes");
        } finally {
            // The saved row has a newer version than the one read above.
            var current = locations.all().stream().filter(location::equals).findFirst().orElseThrow();
            current.setOpensAt(opens);
            current.setClosesAt(closes);
            current.setSecondOpensAt(null);
            current.setSecondClosesAt(null);
            locations.save(current);
        }
    }

    /** ADM-19. A second period needs both ends, and it starts after the first one ends. */
    @Test
    void aHalfWrittenOrOverlappingSecondPeriodIsRefused() {
        var location = locations.all().getFirst();
        location.setSecondOpensAt(location.getClosesAt().minusMinutes(30));
        location.setSecondClosesAt(null);
        assertEquals("admin.location.secondBoth", assertThrows(DomainException.RuleViolation.class,
                () -> locations.save(location)).translationKey());

        location.setSecondClosesAt(location.getClosesAt().plusHours(1));
        assertEquals("admin.location.secondAfterFirst", assertThrows(DomainException.RuleViolation.class,
                () -> locations.save(location)).translationKey());
    }

    /** ADM-17. A location that closes before it opens is refused, because it would have no slots. */
    @Test
    void closingBeforeOpeningIsRefused() {
        var location = locations.all().getFirst();
        var opens = location.getOpensAt();
        location.setClosesAt(opens.minusHours(1));

        var refused = assertThrows(DomainException.RuleViolation.class, () -> locations.save(location));
        assertEquals("admin.location.closesAfterOpens", refused.translationKey());
    }

    /** ADM-18. A location with orders is kept, and the refusal says to switch it off. */
    @Test
    void aLocationWithOrdersIsNotDeleted() {
        var view = navigate(LocationAdminView.class);
        int before = locations.all().size();
        var used = locations.all().stream().filter(location -> location.getName().equals("Bakery"))
                .findFirst().orElseThrow();

        var refused = assertThrows(DomainException.RuleViolation.class, () -> locations.delete(used));
        assertEquals("admin.location.inUse", refused.translationKey());
        assertEquals(before, locations.all().size(), "nothing was deleted");
        assertFalse(view.grid().getGenericDataView().getItems().toList().isEmpty());
    }
}
