package com.vaadin.bakery.ordering.ui;

import com.vaadin.bakery.base.error.DomainException;
import com.vaadin.bakery.base.i18n.Translations;
import com.vaadin.bakery.ordering.Order;
import com.vaadin.bakery.ordering.PickupLocation;
import com.vaadin.bakery.ordering.SlotService;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.notification.Notification;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * Moving an order's pickup: the same location, day and time picker the
 * checkout has, opened on what the order has now. The staff use it when a
 * customer rings, the customer on the tracking page while the order is new.
 *
 * The picker offers only what the bakery can serve, and the service checks
 * again, so a refusal from it is shown here and the dialog stays open.
 */
public class PickupChangeDialog extends Dialog {

    /** What the screen does with the choice: the service call, which may refuse. */
    @FunctionalInterface
    public interface Move {
        void to(PickupLocation location, LocalDate date, LocalTime time);
    }

    private final SlotPicker picker;

    public PickupChangeDialog(SlotService slots, List<PickupLocation> locations, Order order, Move move,
            Runnable moved) {
        // Full screen on a phone, so back has to close it rather than leave.
        com.vaadin.bakery.base.ui.BackClosable.dialog(this);
        int leadTime = order.getItems().stream()
                .mapToInt(item -> item.getProduct().getLeadTimeDays())
                .max()
                .orElse(0);
        picker = new SlotPicker(slots, () -> leadTime, locations);
        picker.locationSelect().setValue(order.getPickupLocation());
        // Opened on the order's own day and time when they can still be chosen.
        // A day that no longer can, too soon for the products on it or closed
        // since, is left empty rather than shown red.
        var day = picker.loadFor(order.getPickupDate());
        if (day != null && day.isSelectable()) {
            picker.datePicker().setValue(order.getPickupDate());
            // The day's times are reloaded by the date, so the time goes last.
            if (picker.timeSelect().getListDataView().contains(order.getPickupTime())) {
                picker.timeSelect().setValue(order.getPickupTime());
            }
        }

        Translations.bind(this, this::setHeaderTitle, "ordering.reschedule.title");
        add(picker);

        var save = Translations.bindText(new Button("", event -> {
            try {
                move.to(picker.getLocation(), picker.getDate(), picker.getTime());
                close();
                moved.run();
            } catch (DomainException refused) {
                Notification.show(getTranslation(refused.translationKey(), refused.arguments()));
            }
        }), "ordering.reschedule.save");
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        getFooter().add(Translations.bindText(new Button("", event -> close()), "admin.cancel"), save);
    }

    /** The picker inside, for the tests that drive it. */
    public SlotPicker picker() {
        return picker;
    }
}
