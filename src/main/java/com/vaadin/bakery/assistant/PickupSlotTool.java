package com.vaadin.bakery.assistant;

import com.vaadin.bakery.ordering.SlotService;
import com.vaadin.bakery.ordering.ui.SlotPicker;
import com.vaadin.flow.component.ai.provider.LlmProvider;
import com.vaadin.flow.component.ai.provider.ToolException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeParseException;
import tools.jackson.databind.JsonNode;

/**
 * Proposing a pickup day and time, which the bakery then accepts or refuses.
 *
 * The specification says the model proposes and the bakery validates, and
 * that a day or time it cannot serve comes back with the reason. That is a
 * conversation, not a value: a field either holds a date or it does not, while
 * this has to be able to answer "not that one, and here are the ones it can".
 *
 * It is also a tool for a duller reason. The slot picker is a
 * {@code Composite}, and form field discovery does not walk into one, so its
 * date and time are invisible to {@code FormAiController} whatever the
 * container holds. Recorded in {@code specs/FEEDBACK-25.3.md}.
 */
public final class PickupSlotTool implements LlmProvider.ToolSpec {

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(PickupSlotTool.class);

    private static final String SOONEST = "soonest";
    private static final int HORIZON_DAYS = 60;

    private final SlotService slots;
    private final SlotPicker picker;
    private final com.vaadin.flow.component.UI ui;

    public PickupSlotTool(SlotService slots, SlotPicker picker, com.vaadin.flow.component.UI ui) {
        this.slots = slots;
        this.picker = picker;
        this.ui = ui;
    }

    @Override
    public String getName() {
        return "propose_pickup_slot";
    }

    /**
     * The description carries today's date, because the model does not know it.
     *
     * Without it a customer asking for "el viernes" produces an empty date,
     * which this tool refuses, which the model cannot act on, which it retries.
     * Seven times, on the run that found this.
     */
    @Override
    public String getDescription() {
        return "Propose the day and time the customer wants to collect the order. Today is "
                + slots.today() + ", so work out any weekday or \"tomorrow\" the customer said from that. "
                + "If they gave no day, or you cannot work theirs out, send \"soonest\" for both and the "
                + "bakery will pick the earliest it can serve. The bakery checks the day against its "
                + "closures and lead times and the time against its opening hours, and refuses with a "
                + "reason if it cannot be served. A refusal names the times it can, so take one.";
    }

    /**
     * The schema, with the word soonest in single quotes.
     *
     * It carried double quotes, escaped for Java and therefore not escaped in
     * the JSON, which made the schema invalid. Spring AI logs that as an error
     * and drops the tool for the request, so the model never saw this tool at
     * all: it filled the rest of the form, narrated a pickup time it had no
     * way to set, and left the picker empty. Nothing on the screen said so.
     * Recorded in {@code specs/FEEDBACK-25.3.md}.
     */
    @Override
    public String getParametersSchema() {
        return """
                {
                  "type": "object",
                  "properties": {
                    "date": { "type": "string", "description": "Pickup day as YYYY-MM-DD. Omit it, or send 'soonest', and the bakery picks the earliest day it can serve." },
                    "time": { "type": "string", "description": "Pickup time as HH:mm on the hour or the half hour. Omit it, or send 'soonest', and the bakery picks." },
                    "location": { "type": "string", "description": "The shop the customer collects from, only if they named one. Omit it to keep the one selected." },
                    %s
                  },
                  "required": []
                }
                """.formatted(ToolSources.SCHEMA);
    }

    @Override
    public String execute(JsonNode arguments) {
        if (arguments == null || !arguments.isObject()) {
            throw new ToolException("Arguments must be a JSON object with 'date' and 'time'.");
        }
        // The picker is a component, and this both reads it and writes it, so
        // the whole check belongs on the UI thread rather than half of it.
        return UiWork.on(ui, () -> propose(arguments));
    }

    /**
     * Why a day is closed, in words rather than in a marker.
     *
     * A closure's reason is whatever the barista typed, "Public holiday" for
     * instance, and the seeded ones are plain text too. Passing that through
     * getTranslation looked right and is not: a missing key comes back as
     * "!en: Public holiday", and that marker travelled into the sentence the
     * model was given. A reason that happens to be a key is still translated,
     * and anything else is used as it was written.
     */
    private String reason(String closedReason) {
        if (closedReason == null || closedReason.isBlank()) {
            return "that day is full";
        }
        var translated = picker.getTranslation(closedReason);
        return translated.isBlank() || translated.contains(closedReason) ? closedReason : translated;
    }

    /**
     * The shop first, because the days and times are the shop's. A proposal
     * the bakery refuses leaves the shop where it was: a refusal writes
     * nothing, whichever part of it was wrong.
     */
    private String propose(JsonNode arguments) {
        var before = picker.getLocation();
        var wantedShop = arguments.path("location").asString("").trim();
        var shop = wantedShop.isEmpty() ? before : shop(wantedShop);
        if (shop != null && !shop.equals(before)) {
            picker.locationSelect().setValue(shop);
        }
        try {
            var answer = proposeAt(arguments);
            var written = new java.util.ArrayList<com.vaadin.flow.component.HasValue<?, ?>>(
                    java.util.List.of(picker.datePicker(), picker.timeSelect()));
            if (!java.util.Objects.equals(before, picker.getLocation())) {
                written.addFirst(picker.locationSelect());
            }
            ToolSources.record(arguments, written);
            return answer;
        } catch (RuntimeException refused) {
            if (!java.util.Objects.equals(before, picker.getLocation())) {
                picker.locationSelect().setValue(before);
            }
            throw refused;
        }
    }

    /** An active shop by the name the customer used, or a refusal naming the ones there are. */
    private com.vaadin.bakery.ordering.PickupLocation shop(String wanted) {
        var shops = picker.locations();
        var normalised = wanted.toLowerCase(java.util.Locale.ROOT);
        return shops.stream()
                .filter(shop -> shop.getName().equalsIgnoreCase(wanted))
                .findFirst()
                .or(() -> shops.stream()
                        .filter(shop -> shop.getName().toLowerCase(java.util.Locale.ROOT).contains(normalised)
                                || normalised.contains(shop.getName().toLowerCase(java.util.Locale.ROOT)))
                        .findFirst())
                .orElseThrow(() -> new ToolException("The bakery has no shop called \"" + wanted
                        + "\". Orders are collected at: " + shops.stream()
                                .map(com.vaadin.bakery.ordering.PickupLocation::getName)
                                .reduce((a, b) -> a + ", " + b).orElse("nowhere") + "."));
    }

    private String proposeAt(JsonNode arguments) {
        var location = picker.getLocation();
        if (location == null) {
            throw new ToolException("No pickup location is selected yet, so no slot can be checked. "
                    + "Ask the barista which shop the customer is collecting from.");
        }

        // A model that has never seen this bakery's calendar cannot name a day
        // it can serve, and one that cannot work out which Friday the customer
        // meant sends no day at all: watching a real turn, it omitted the
        // argument and then repeated the same call seven times against a
        // refusal it could not act on. So an absent day means the bakery
        // chooses, which is an answer, and only a day that was given and is
        // wrong is refused.
        var wantedDay = arguments.path("date").asString("").trim();
        var wantedTime = arguments.path("time").asString("").trim();

        var date = wantedDay.isEmpty() || SOONEST.equalsIgnoreCase(wantedDay)
                ? soonestDay(location)
                : parseDate(wantedDay);
        var time = wantedTime.isEmpty() || SOONEST.equalsIgnoreCase(wantedTime)
                ? slots.nextPickupTime(location, date).orElseThrow(() -> new ToolException(
                        location.getName() + " hands nothing over on " + date + ". Propose another day."))
                : parseTime(wantedTime);

        var load = picker.loadFor(date);
        if (load != null && !load.isSelectable()) {
            throw new ToolException("The bakery cannot take a pickup on " + date + ": "
                    + reason(load.closedReason()) + ". Propose another day.");
        }
        if (!slots.isOpenAt(location, date, time)) {
            throw new ToolException(location.getName() + " is not open at " + time + " on " + date + ". "
                    + "It hands orders over at " + times(location, date) + ". Propose one of them.");
        }

        picker.datePicker().setValue(date);
        picker.timeSelect().setValue(time);

        // Read back rather than trust the write. A Select takes a value only
        // when it is one of its items, and the day's times are reloaded by the
        // date it was just given, so a time this tool accepted can still be a
        // time the form has no row for. It answered "set" for it once, and the
        // barista's screen said half past seven.
        var writtenDay = picker.datePicker().getValue();
        var writtenTime = picker.timeSelect().getValue();
        if (!date.equals(writtenDay) || !time.equals(writtenTime)) {
            throw new ToolException(time + " is not a time " + location.getName() + " collects at on "
                    + date + ". These are: " + times(location, date) + ". Propose one of them.");
        }

        // Successful calls are the ones worth seeing in a demo: a model that
        // narrates a pickup it never set leaves nothing else behind.
        LOG.info("propose_pickup_slot: asked date={} time={}, set {} at {}",
                wantedDay.isEmpty() ? SOONEST : wantedDay, wantedTime.isEmpty() ? SOONEST : wantedTime,
                date, time);
        return "Pickup set for " + date + " at " + time + " at " + location.getName() + ".";
    }

    /**
     * The earliest day the picker itself would let the barista choose.
     *
     * Asking the slot service directly is not the same question: the picker's
     * calendar already carries the lead time of what is in the order, so a day
     * that is free in general can still be too soon for a cake that needs two
     * days. The screen is the authority, and disagreeing with it produces a
     * proposal the same tool then refuses.
     */
    private LocalDate soonestDay(com.vaadin.bakery.ordering.PickupLocation location) {
        var today = slots.today();
        for (int offset = 0; offset <= HORIZON_DAYS; offset++) {
            var day = today.plusDays(offset);
            var load = picker.loadFor(day);
            if (load != null && load.isSelectable() && slots.nextPickupTime(location, day).isPresent()) {
                return day;
            }
        }
        throw new ToolException("The bakery has nothing free in the next " + HORIZON_DAYS
                + " days for what is on this order. Tell the barista.");
    }

    /**
     * A refusal a model can act on. Saying only that the value was wrong is
     * what makes it send the same wrong value again, so this says what today
     * is and what it could have sent instead.
     */
    private LocalDate parseDate(String raw) {
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException | NullPointerException malformed) {
            throw new ToolException("\"" + raw + "\" is not a date. Today is " + slots.today()
                    + ". Send a day as YYYY-MM-DD, or send \"soonest\" and the bakery will choose.");
        }
    }

    private LocalTime parseTime(String raw) {
        try {
            return LocalTime.parse(raw.trim());
        } catch (DateTimeParseException | NullPointerException malformed) {
            throw new ToolException("\"" + raw + "\" is not a time. Send HH:mm on the hour or the half "
                    + "hour, or send \"soonest\" and the bakery will choose.");
        }
    }

    private String times(com.vaadin.bakery.ordering.PickupLocation location, java.time.LocalDate date) {
        return slots.options(location, date).stream()
                .map(LocalTime::toString)
                .reduce((a, b) -> a + ", " + b).orElse("none that day");
    }
}
