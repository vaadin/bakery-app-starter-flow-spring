package com.vaadin.bakery.ordering;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * When an order can be picked up. The customer chooses a day and a time; the
 * time only tells the bakery when to have the order ready, so there is no
 * capacity behind it and no time is ever full.
 *
 * A day can be picked when the location opens that weekday, no closure covers
 * it and it is far enough ahead for the slowest product. A time can be picked
 * when it falls inside one of the location's opening periods, every
 * {@link #STEP_MINUTES} minutes. The class keeps its name from when the times
 * were slots with a capacity each.
 */
@Service
public class SlotService {

    /** How far apart the offered pickup times are. */
    public static final int STEP_MINUTES = 15;

    private final PickupClosureRepository closures;
    private final Clock clock;

    public SlotService(PickupClosureRepository closures, Clock clock) {
        this.closures = closures;
        this.clock = clock;
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    /** Every time the location hands orders over on an open day, in order. */
    public List<LocalTime> pickupTimes(PickupLocation location) {
        List<LocalTime> times = new ArrayList<>();
        for (var period : location.periods()) {
            for (LocalTime time = period.opens(); time.isBefore(period.closes());
                    time = time.plusMinutes(STEP_MINUTES)) {
                times.add(time);
                if (time.plusMinutes(STEP_MINUTES).isBefore(time)) {
                    break;
                }
            }
        }
        return times;
    }

    @Transactional(readOnly = true)
    public List<DaySlotLoad> load(PickupLocation location, LocalDate from, LocalDate to, int earliestLeadDays) {
        var closuresByDate = new HashMap<LocalDate, PickupClosure>();
        for (PickupClosure closure : closures.findForLocation(location, from, to)) {
            closuresByDate.putIfAbsent(closure.getDate(), closure);
        }
        LocalDate earliest = today().plusDays(earliestLeadDays);

        List<DaySlotLoad> result = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            var closure = closuresByDate.get(date);
            String reason = null;
            if (closure != null && closure.isWholeDay()) {
                reason = closure.getReason();
            } else if (!location.isOpenOn(date.getDayOfWeek())) {
                reason = "ordering.slot.closedWeekday";
            } else if (date.isBefore(earliest)) {
                reason = "ordering.slot.leadTime";
            }
            result.add(new DaySlotLoad(date, reason != null, reason));
        }
        return result;
    }

    /** The times that can be chosen on that day: open, not closed off, and not already past. */
    @Transactional(readOnly = true)
    public List<LocalTime> options(PickupLocation location, LocalDate date) {
        var closed = closures.findForLocation(location, date, date);
        LocalTime notBefore = date.equals(today()) ? LocalTime.now(clock) : LocalTime.MIN;
        return pickupTimes(location).stream()
                .filter(time -> closed.stream().noneMatch(closure -> closure.covers(time)))
                .filter(time -> !time.isBefore(notBefore))
                .toList();
    }

    /** The default the time picker offers once a date is chosen. */
    @Transactional(readOnly = true)
    public Optional<LocalTime> nextPickupTime(PickupLocation location, LocalDate date) {
        return options(location, date).stream().findFirst();
    }

    /** The rule {@code OrderService.place} enforces: open that day and at that time. */
    @Transactional(readOnly = true)
    public boolean isOpenAt(PickupLocation location, LocalDate date, LocalTime time) {
        return location.isOpenOn(date.getDayOfWeek()) && location.isOpenAt(time)
                && closures.findForLocation(location, date, date).stream().noneMatch(closure -> closure.covers(time));
    }
}
