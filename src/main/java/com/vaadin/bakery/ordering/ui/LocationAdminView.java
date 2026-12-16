package com.vaadin.bakery.ordering.ui;

import com.vaadin.bakery.base.error.DomainException;
import com.vaadin.bakery.base.i18n.Translations;
import com.vaadin.bakery.base.ui.BackClosable;
import com.vaadin.bakery.ordering.LocationService;
import com.vaadin.bakery.ordering.PickupLocation;
import com.vaadin.bakery.people.Role;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.checkbox.CheckboxGroup;
import com.vaadin.flow.component.crud.BinderCrudEditor;
import com.vaadin.flow.component.crud.Crud;
import com.vaadin.flow.component.crud.CrudI18n;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.binder.BeanValidationBinder;
import com.vaadin.flow.router.Menu;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.format.TextStyle;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * Where customers pick their orders up. The opening hours, one period or two
 * for a shop that closes at midday, are the times the storefront offers, so
 * this screen is how a bakery changes them without touching SQL.
 *
 * {@code Crud} like the staff and closures screens. Deleting a location that
 * has orders is refused by the service, and the message says to switch it off
 * instead.
 */
@Route("admin/locations")
@PageTitle("Locations")
@Menu(order = 21.5, title = "Locations", icon = "vaadin:map-marker")
@RolesAllowed(Role.ADMIN_NAME)
public class LocationAdminView extends VerticalLayout {

    private static final Duration QUARTER = Duration.ofMinutes(15);

    private final LocationService locations;
    private final Grid<PickupLocation> grid = new Grid<>(PickupLocation.class, false);
    private final Crud<PickupLocation> crud;

    public LocationAdminView(LocationService locations) {
        this.locations = locations;
        addClassName("location-admin");
        setSizeFull();

        // A column is not in the component tree, so the grid owns the binding.
        var name = grid.addColumn(PickupLocation::getName).setSortable(true).setFlexGrow(2);
        Translations.bind(grid, name::setHeader, "admin.location.name");
        var city = grid.addColumn(location -> location.getAddress().getCity()).setSortable(true);
        Translations.bind(grid, city::setHeader, "admin.location.city");
        var hours = grid.addColumn(this::hours).setComparator(PickupLocation::getOpensAt).setFlexGrow(2);
        Translations.bind(grid, hours::setHeader, "admin.location.hours");
        var active = grid.addComponentColumn(this::activeIcon).setComparator(PickupLocation::isActive);
        Translations.bind(grid, active::setHeader, "admin.location.active");

        // A Crud given its own grid does not add the edit column.
        Crud.addEditColumn(grid);
        // Crud adds it last; on a phone it moves to the left, clear of the floating button.
        com.vaadin.bakery.base.ui.NarrowGrid.actionsFirst(grid, grid.getColumns().getLast());

        // On a narrow screen the name and the edit button stay.
        com.vaadin.bakery.base.ui.NarrowGrid.collapse(grid, java.util.List.of(city, hours, active), java.util.List.of(
                com.vaadin.bakery.base.ui.NarrowGrid.Field.text("admin.location.city", location -> location.getAddress().getCity()),
                com.vaadin.bakery.base.ui.NarrowGrid.Field.text("admin.location.hours", this::hours),
                new com.vaadin.bakery.base.ui.NarrowGrid.Field<>("admin.location.active", this::activeIcon)));

        crud = new Crud<>(PickupLocation.class, grid, editor());
        // A plus on a narrow screen, with its words as tooltip and name, and
        // the words beside it where there is room.
        var create = com.vaadin.bakery.base.ui.Toolbars.fab(new com.vaadin.flow.component.button.Button(
                new com.vaadin.flow.component.icon.Icon(com.vaadin.flow.component.icon.VaadinIcon.PLUS)), "admin.location.add");
        create.addThemeVariants(com.vaadin.flow.component.button.ButtonVariant.PRIMARY);
        crud.setNewButton(create);
        crud.setSizeFull();
        Translations.onLocale(this, locale -> crud.setI18n(texts(locale)));
        crud.addSaveListener(event -> attempt(() -> locations.save(event.getItem())));
        crud.addDeleteListener(event -> attempt(() -> locations.delete(event.getItem())));

        // After the view's own listeners: a save they refuse never closes it here.
        com.vaadin.bakery.base.ui.BackClosable.crud(crud);
        add(Translations.bindText(new H2(), "admin.location.title"), crud);
        // The hours cell is translated by its value provider, and only a reload
        // makes the grid ask for it again.
        Translations.onLocale(this, locale -> refresh());
    }

    private BinderCrudEditor<PickupLocation> editor() {
        var binder = new BeanValidationBinder<>(PickupLocation.class);

        var name = new TextField();
        Translations.bind(name, name::setLabel, "admin.location.name");
        var street = new TextField();
        Translations.bind(street, street::setLabel, "admin.location.street");
        var postalCode = new TextField();
        Translations.bind(postalCode, postalCode::setLabel, "admin.location.postalCode");
        var city = new TextField();
        Translations.bind(city, city::setLabel, "admin.location.city");

        var opensAt = timeSelect("admin.location.opensAt", false);
        var closesAt = timeSelect("admin.location.closesAt", false);

        // The afternoon, for a shop that closes at midday. Empty for one period.
        var secondOpensAt = timeSelect("admin.location.secondOpensAt", true);
        Translations.bind(secondOpensAt, secondOpensAt::setHelperText, "admin.location.secondHelper");
        var secondClosesAt = timeSelect("admin.location.secondClosesAt", true);

        var closedWeekdays = new CheckboxGroup<DayOfWeek>();
        Translations.bind(closedWeekdays, closedWeekdays::setLabel, "admin.location.closedWeekdays");
        closedWeekdays.setItems(DayOfWeek.values());
        // Seven days in a column is a column of seven; Lumo lays them out in a
        // row already, Aura needs asking.
        closedWeekdays.addThemeVariants(com.vaadin.flow.component.checkbox.CheckboxGroupVariant.AURA_HORIZONTAL);
        Translations.onLocale(closedWeekdays, locale -> closedWeekdays.setItemLabelGenerator(
                day -> day.getDisplayName(TextStyle.SHORT, locale)));

        var active = new Checkbox();
        Translations.bind(active, active::setLabel, "admin.location.active");

        binder.bind(name, "name");
        binder.bind(street, "address.street");
        binder.bind(postalCode, "address.postalCode");
        binder.bind(city, "address.city");
        binder.bind(opensAt, "opensAt");
        // The rule the slot picker depends on, said at the field rather than
        // after a save: a location that closes before it opens has no slots.
        var closes = binder.forField(closesAt)
                .withValidator(time -> time == null || opensAt.getValue() == null
                        || time.isAfter(opensAt.getValue()),
                        context -> getTranslation("admin.location.closesAfterOpens"))
                .bind("closesAt");
        // Both or neither, after the first period closes, and closing after it opens.
        var secondOpens = binder.forField(secondOpensAt)
                .withValidator(time -> time == null || closesAt.getValue() == null
                        || !time.isBefore(closesAt.getValue()),
                        context -> getTranslation("admin.location.secondAfterFirst"))
                .withValidator(time -> time != null || secondClosesAt.getValue() == null,
                        context -> getTranslation("admin.location.secondBoth"))
                .bind("secondOpensAt");
        var secondCloses = binder.forField(secondClosesAt)
                .withValidator(time -> time == null || secondOpensAt.getValue() == null
                        || time.isAfter(secondOpensAt.getValue()),
                        context -> getTranslation("admin.location.closesAfterOpens"))
                .withValidator(time -> time != null || secondOpensAt.getValue() == null,
                        context -> getTranslation("admin.location.secondBoth"))
                .bind("secondClosesAt");
        opensAt.addValueChangeListener(event -> closes.validate());
        closesAt.addValueChangeListener(event -> secondOpens.validate());
        secondOpensAt.addValueChangeListener(event -> secondCloses.validate());
        secondClosesAt.addValueChangeListener(event -> secondOpens.validate());
        binder.bind(closedWeekdays, "closedWeekdays");
        binder.bind(active, "active");

        var form = new FormLayout(name, street, postalCode, city, opensAt, closesAt, secondOpensAt, secondClosesAt,
                closedWeekdays, active);
        return new BinderCrudEditor<>(binder, com.vaadin.bakery.base.ui.Forms.autoResponsive(form));
    }

    /**
     * A time of day on the quarter hour, as a Select rather than a TimePicker:
     * on a phone a Select docks to the bottom like the slot picker's times,
     * and a TimePicker opens as a dropdown with the keyboard over it. Typing a
     * time is what is lost, and nobody types one on a phone. An optional one
     * has an empty choice, which is null, and the label generator is asked
     * for it like any other.
     */
    private Select<LocalTime> timeSelect(String labelKey, boolean optional) {
        var select = new Select<LocalTime>();
        BackClosable.dropdown(select);
        Translations.bind(select, select::setLabel, labelKey);
        select.setItems(Stream.iterate(LocalTime.MIDNIGHT, time -> time.plus(QUARTER))
                .limit(Duration.ofDays(1).dividedBy(QUARTER)).toList());
        Translations.onLocale(select, locale -> select.setItemLabelGenerator(time -> time == null
                ? getTranslation(locale, "admin.location.secondNone")
                : time.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))));
        if (optional) {
            select.setEmptySelectionAllowed(true);
            // The list draws the empty choice from its caption, not the generator.
            Translations.bind(select, select::setEmptySelectionCaption, "admin.location.secondNone");
        }
        return select;
    }

    private CrudI18n texts(Locale locale) {
        // Not createDefault(), which is deprecated: a fresh instance falls back to
        // the component's own texts for anything left unset. The confirmations
        // are not created with it, so the delete one is built here.
        var i18n = new CrudI18n();
        i18n.setNewItem(getTranslation(locale, "admin.location.add"));
        i18n.setEditItem(getTranslation(locale, "admin.location.edit"));
        i18n.setSaveItem(getTranslation(locale, "admin.save"));
        i18n.setDeleteItem(getTranslation(locale, "admin.delete"));
        i18n.setCancel(getTranslation(locale, "admin.cancel"));
        i18n.setEditLabel(getTranslation(locale, "admin.edit"));
        var button = new CrudI18n.Confirmations.Confirmation.Button();
        button.setConfirm(getTranslation(locale, "admin.delete"));
        button.setDismiss(getTranslation(locale, "admin.cancel"));
        var delete = new CrudI18n.Confirmations.Confirmation();
        delete.setTitle(getTranslation(locale, "admin.location.delete.title"));
        delete.setContent(getTranslation(locale, "admin.location.delete.body"));
        delete.setButton(button);
        var confirmations = new CrudI18n.Confirmations();
        confirmations.setDelete(delete);
        i18n.setConfirm(confirmations);
        return i18n;
    }

    /** "07:30 to 20:00", or both periods of a shop that closes at midday. */
    private Icon activeIcon(PickupLocation location) {
        var icon = new Icon(location.isActive() ? VaadinIcon.CHECK : VaadinIcon.MINUS);
        icon.setSize("1rem");
        return icon;
    }

    private String hours(PickupLocation location) {
        return location.describeHours((key, arguments) -> getTranslation(key, arguments));
    }

    /** A refusal is said, and the grid goes back to what the database says. */
    private void attempt(Runnable change) {
        try {
            change.run();
        } catch (DomainException refused) {
            Notification.show(getTranslation(refused.translationKey(), refused.arguments()));
        }
        refresh();
    }

    private void refresh() {
        grid.setItems(locations.all());
    }

    Grid<PickupLocation> grid() {
        return grid;
    }

    Crud<PickupLocation> crud() {
        return crud;
    }
}
