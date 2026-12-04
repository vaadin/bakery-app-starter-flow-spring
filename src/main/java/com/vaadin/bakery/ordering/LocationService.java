package com.vaadin.bakery.ordering;

import com.vaadin.bakery.base.error.DomainException;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The places a customer picks an order up: the shop, a market stall, a kiosk.
 *
 * A location's opening periods are the pickup times the storefront offers, so
 * a change here is a change to what it offers from the next page load. A location that has ever had an order is never deleted, because the
 * order names it; it is switched off instead, which takes it out of the shop
 * and keeps the history readable.
 */
@Service
public class LocationService {

    private final PickupLocationRepository locations;
    private final PickupClosureRepository closures;
    private final OrderRepository orders;

    public LocationService(PickupLocationRepository locations, PickupClosureRepository closures,
            OrderRepository orders) {
        this.locations = locations;
        this.closures = closures;
        this.orders = orders;
    }

    @Transactional(readOnly = true)
    public List<PickupLocation> all() {
        return locations.findAll().stream()
                .sorted(Comparator.comparing(PickupLocation::getName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /** The ones that take orders, for a pickup picker. */
    @Transactional(readOnly = true)
    public List<PickupLocation> active() {
        return all().stream().filter(PickupLocation::isActive).toList();
    }

    @Transactional
    public PickupLocation save(PickupLocation location) {
        if (!location.getClosesAt().isAfter(location.getOpensAt())) {
            throw new DomainException.RuleViolation("admin.location.closesAfterOpens");
        }
        var secondOpens = location.getSecondOpensAt();
        var secondCloses = location.getSecondClosesAt();
        if ((secondOpens == null) != (secondCloses == null)) {
            throw new DomainException.RuleViolation("admin.location.secondBoth");
        }
        if (secondOpens != null && secondOpens.isBefore(location.getClosesAt())) {
            throw new DomainException.RuleViolation("admin.location.secondAfterFirst");
        }
        if (secondOpens != null && !secondCloses.isAfter(secondOpens)) {
            throw new DomainException.RuleViolation("admin.location.closesAfterOpens");
        }
        return locations.save(location);
    }

    /** Its closures go with it; a location with orders stays, see the class comment. */
    @Transactional
    public void delete(PickupLocation location) {
        if (orders.existsByPickupLocation(location)) {
            throw new DomainException.RuleViolation("admin.location.inUse", location.getName());
        }
        closures.findAll().stream()
                .filter(closure -> location.equals(closure.getLocation()))
                .forEach(closures::delete);
        locations.delete(location);
    }
}
