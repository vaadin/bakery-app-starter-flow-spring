package com.vaadin.bakery.ordering.ui;

import com.vaadin.bakery.base.ui.Toolbars;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import java.time.format.FormatStyle;
import java.util.stream.Stream;
import com.vaadin.bakery.ordering.DaySlotLoad;
import com.vaadin.bakery.ordering.PickupLocation;
import com.vaadin.bakery.ordering.SlotService;
import com.vaadin.bakery.base.i18n.Translations;
import com.vaadin.bakery.base.ui.BackClosable;
import com.vaadin.flow.component.Composite;
import com.vaadin.flow.component.datepicker.DateMetadata;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.datepicker.DateMetadataProvider;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.function.SerializableSupplier;
import com.vaadin.flow.signals.local.ValueSignal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Choosing when to pick the order up.
 *
 * A day and a time, nothing more: the time tells the bakery when to have the
 * order ready, and there is no capacity behind it. Closed weekdays, closure
 * dates and days too soon for the basket are disabled with their reason, as
 * date metadata. The times are the location's opening periods, every fifteen
 * minutes. Changing the location or the basket refreshes the metadata instead
 * of rebuilding the picker.
 */
public class SlotPicker extends Composite<Div> {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final int HORIZON_DAYS = 60;

    private final SlotService slots;
    private final SerializableSupplier<Integer> leadTimeDays;
    private final Select<PickupLocation> location = new Select<>();
    private final DatePicker date = new DatePicker();
    private final Select<LocalTime> time = new Select<>();
    private final ValueSignal<PickupLocation> selectedLocation = new ValueSignal<>(null);
    private final Map<LocalDate, DaySlotLoad> loadByDate = new HashMap<>();

    /**
     * @param leadTimeDays
     *            how many days' notice the order in progress needs, read fresh
     *            each time the calendar reloads. The customer checkout passes
     *            the session cart's {@code maxLeadTimeDays}; a staff screen
     *            passes one computed from whatever is actually in its editor,
     *            never the customer's cart, which is the wrong state entirely
     *            for a counter or telephone order.
     */
    public SlotPicker(SlotService slots, SerializableSupplier<Integer> leadTimeDays, List<PickupLocation> locations) {
        this.slots = slots;
        this.leadTimeDays = leadTimeDays;
        getContent().addClassName("slot-picker");

        Translations.bind(location, location::setLabel, "ordering.slot.location");
        location.setItems(locations);
        BackClosable.dropdown(location);
        BackClosable.dropdown(date);
        BackClosable.dropdown(time);
        location.setItemLabelGenerator(PickupLocation::getName);
        location.addValueChangeListener(event -> {
            selectedLocation.set(event.getValue());
            reloadCalendar();
        });

        Translations.bind(date, date::setLabel, "ordering.slot.date");
        date.setDateMetadataProvider(metadataProvider());
        date.addValueChangeListener(event -> reloadTimes(event.getValue()));

        Translations.bind(time, time::setLabel, "ordering.slot.time");
        time.setItemLabelGenerator(value -> value.format(TIME));

        // Each as wide as what it shows, with an icon that says which is which
        // before anything is chosen. The labels stay: this is a form.
        location.setPrefixComponent(new Icon(VaadinIcon.MAP_MARKER));
        date.setPrefixComponent(new Icon(VaadinIcon.CALENDAR));
        time.setPrefixComponent(new Icon(VaadinIcon.CLOCK));
        Toolbars.fit(location);
        // A date and a time are not a list of items known in advance, so the
        // longest one is a sample: the last day of a year, and a time with
        // two digit hours.
        Toolbars.fit(date, locale -> Stream.of(LocalDate.of(2026, 12, 31)
                .format(DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT).withLocale(locale)), "31/12/2026"),
                true, date::getLabel);
        Toolbars.fit(time, locale -> Stream.of(LocalTime.of(23, 59).format(TIME)), true, time::getLabel);

        getContent().add(location, date, time);
        if (!locations.isEmpty()) {
            location.setValue(locations.getFirst());
        }
    }

    private DateMetadataProvider metadataProvider() {
        return DateMetadataProvider.perDate(day -> {
            var load = loadByDate.get(day);
            if (load == null) {
                return new DateMetadata(day, false);
            }
            // The part name is what the theme hangs on: free or closed.
            return new DateMetadata(day, !load.isSelectable(), load.partName());
        });
    }

    /** Everything the calendar knows comes from one query over the horizon. */
    private void reloadCalendar() {
        var current = selectedLocation.peek();
        loadByDate.clear();
        if (current == null) {
            return;
        }
        var from = slots.today();
        var to = from.plusDays(HORIZON_DAYS);
        var leadTime = leadTimeDays.get();

        var load = slots.load(current, from, to, leadTime);
        load.forEach(day -> loadByDate.put(day.date(), day));

        date.setMin(from.plusDays(leadTime));
        date.setMax(to);
        date.setDisabledWeekdays(current.getClosedWeekdays());
        date.setDisabledDates(load.stream()
                .filter(day -> !day.isSelectable())
                .map(DaySlotLoad::date)
                .toList());
        date.refreshDateMetadata();

        if (date.getValue() != null && !isSelectable(date.getValue())) {
            date.clear();
        }
        reloadTimes(date.getValue());
    }

    private boolean isSelectable(LocalDate day) {
        var load = loadByDate.get(day);
        return load != null && load.isSelectable();
    }

    private void reloadTimes(LocalDate day) {
        var current = selectedLocation.peek();
        if (current == null || day == null) {
            time.setItems(List.of());
            time.clear();
            return;
        }
        var options = slots.options(current, day);
        time.setItems(options);
        // The earliest time is the answer most people want, so it is prefilled.
        slots.nextPickupTime(current, day).filter(options::contains).ifPresent(time::setValue);
    }

    /** Called when the basket changes, because lead time may have moved. */
    public void refresh() {
        reloadCalendar();
    }

    public PickupLocation getLocation() {
        return location.getValue();
    }

    public LocalDate getDate() {
        return date.getValue();
    }

    public LocalTime getTime() {
        return time.getValue();
    }

    public DatePicker datePicker() {
        return date;
    }

    public Select<LocalTime> timeSelect() {
        return time;
    }

    /** The shops the order can be collected from, as the location field offers them. */
    public List<PickupLocation> locations() {
        return location.getListDataView().getItems().toList();
    }

    public Select<PickupLocation> locationSelect() {
        return location;
    }

    public String reasonFor(LocalDate day) {
        var load = loadByDate.get(day);
        return load == null ? null : load.closedReason();
    }

    public DaySlotLoad loadFor(LocalDate day) {
        return loadByDate.get(day);
    }
}
