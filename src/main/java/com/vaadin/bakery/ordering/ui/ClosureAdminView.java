package com.vaadin.bakery.ordering.ui;

import com.vaadin.bakery.base.i18n.Translations;
import com.vaadin.bakery.base.ui.BackClosable;
import com.vaadin.bakery.ordering.OrderRepository;
import com.vaadin.bakery.ordering.OrderState;
import com.vaadin.bakery.ordering.PickupClosure;
import com.vaadin.bakery.ordering.PickupClosureRepository;
import com.vaadin.bakery.ordering.PickupLocation;
import com.vaadin.bakery.ordering.PickupLocationRepository;
import com.vaadin.bakery.people.Role;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.crud.BinderCrudEditor;
import com.vaadin.flow.component.crud.Crud;
import com.vaadin.flow.component.crud.CrudI18n;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.binder.BeanValidationBinder;
import com.vaadin.flow.router.Menu;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/**
 * Closures. Adding one here is what makes a day disappear from the public date
 * picker, so this is also the fastest way to demonstrate the calendar.
 *
 * A list and an editor, so {@code Crud} owns the shape: the new item button,
 * the editor panel and the delete confirmation were all written by hand here
 * before. What is not Crud's is the rule that matters: a closure that would
 * strand existing orders warns and lists them, and it does not cancel anything,
 * because deciding what to do with those orders is a phone call and not a
 * database update.
 */
@Route("admin/closures")
@PageTitle("Closures")
@Menu(order = 22, title = "Closures", icon = "vaadin:calendar-clock")
@RolesAllowed(Role.ADMIN_NAME)
public class ClosureAdminView extends VerticalLayout {

    private final PickupClosureRepository closures;
    private final PickupLocationRepository locations;
    private final OrderRepository orders;
    private final Clock clock;
    private final Grid<PickupClosure> grid = new Grid<>(PickupClosure.class, false);
    private final Crud<PickupClosure> crud;

    public ClosureAdminView(PickupClosureRepository closures, PickupLocationRepository locations,
            OrderRepository orders, Clock clock) {
        this.closures = closures;
        this.locations = locations;
        this.orders = orders;
        this.clock = clock;
        addClassName("closure-admin");
        setSizeFull();

        // A column is not in the component tree, so the grid owns the binding.
        var date = grid.addColumn(PickupClosure::getDate).setSortable(true);
        Translations.bind(grid, date::setHeader, "admin.closure.date");
        var where = grid.addColumn(closure -> closure.getLocation() == null
                ? getTranslation("admin.closure.everywhere")
                : closure.getLocation().getName()).setSortable(true);
        Translations.bind(grid, where::setHeader, "ordering.slot.location");
        var reason = grid.addColumn(PickupClosure::getReason).setSortable(true).setFlexGrow(2);
        Translations.bind(grid, reason::setHeader, "admin.closure.reason");
        var kind = grid.addColumn(closure -> getTranslation(closure.getKind().translationKey()))
                .setSortable(true);
        Translations.bind(grid, kind::setHeader, "admin.closure.kind");

        // A Crud given its own grid does not add the edit column.
        Crud.addEditColumn(grid);
        // Crud adds it last; on a phone it moves to the left, clear of the floating button.
        com.vaadin.bakery.base.ui.NarrowGrid.actionsFirst(grid, grid.getColumns().getLast());

        // On a narrow screen the date and the edit button stay.
        com.vaadin.bakery.base.ui.NarrowGrid.collapse(grid, List.of(where, reason, kind), List.of(
                com.vaadin.bakery.base.ui.NarrowGrid.Field.text("ordering.slot.location", closure -> closure.getLocation() == null
                        ? getTranslation("admin.closure.everywhere")
                        : closure.getLocation().getName()),
                com.vaadin.bakery.base.ui.NarrowGrid.Field.text("admin.closure.reason", PickupClosure::getReason),
                com.vaadin.bakery.base.ui.NarrowGrid.Field.text("admin.closure.kind", closure -> getTranslation(closure.getKind().translationKey()))));

        crud = new Crud<>(PickupClosure.class, grid, editor());
        // A plus on a narrow screen, with its words as tooltip and name, and
        // the words beside it where there is room.
        var create = com.vaadin.bakery.base.ui.Toolbars.fab(new com.vaadin.flow.component.button.Button(
                new com.vaadin.flow.component.icon.Icon(com.vaadin.flow.component.icon.VaadinIcon.PLUS)), "admin.closure.add");
        create.addThemeVariants(com.vaadin.flow.component.button.ButtonVariant.PRIMARY);
        crud.setNewButton(create);
        crud.setSizeFull();
        Translations.onLocale(this, locale -> crud.setI18n(texts(locale)));
        crud.addSaveListener(event -> saveUnlessItStrandsOrders(event.getItem()));
        crud.addDeleteListener(event -> {
            closures.delete(event.getItem());
            refresh();
        });

        // After the view's own listeners: a save they refuse never closes it here.
        com.vaadin.bakery.base.ui.BackClosable.crud(crud);
        add(Translations.bindText(new H2(), "admin.closure.title"), crud);
        // Two cells are translated by their value provider, and only a reload
        // makes the grid ask for them again.
        Translations.onLocale(this, locale -> refresh());
    }

    private BinderCrudEditor<PickupClosure> editor() {
        var binder = new BeanValidationBinder<>(PickupClosure.class);

        var date = new DatePicker();
        BackClosable.dropdown(date);
        Translations.bind(date, date::setLabel, "admin.closure.date");
        date.setMin(LocalDate.now(clock));

        var location = new Select<PickupLocation>();
        BackClosable.dropdown(location);
        Translations.bind(location, location::setLabel, "ordering.slot.location");
        location.setItems(locations.findAll());
        // Empty means everywhere, which is why it is a choice of its own
        // rather than a required field. The empty choice is null, and the
        // label generator is asked for it like any other.
        Translations.onLocale(location, locale -> location.setItemLabelGenerator(place -> place == null
                ? getTranslation(locale, "admin.closure.everywhere")
                : place.getName()));
        location.setEmptySelectionAllowed(true);
        // The list draws the empty choice from its caption, not the generator.
        Translations.bind(location, location::setEmptySelectionCaption, "admin.closure.everywhere");
        Translations.bind(location, location::setPlaceholder, "admin.closure.everywhere");

        var reason = new TextField();
        Translations.bind(reason, reason::setLabel, "admin.closure.reason");

        var kind = new Select<PickupClosure.ClosureKind>();
        BackClosable.dropdown(kind);
        Translations.bind(kind, kind::setLabel, "admin.closure.kind");
        kind.setItems(PickupClosure.ClosureKind.values());
        Translations.onLocale(kind, locale ->
                kind.setItemLabelGenerator(value -> getTranslation(locale, value.translationKey())));

        binder.bind(date, "date");
        binder.bind(location, "location");
        binder.bind(reason, "reason");
        binder.bind(kind, "kind");

        return new BinderCrudEditor<>(binder,
                com.vaadin.bakery.base.ui.Forms.autoResponsive(new FormLayout(date, location, reason, kind)));
    }

    private CrudI18n texts(java.util.Locale locale) {
        // Not createDefault(), which is deprecated: a fresh instance falls back to
        // the component's own texts for anything left unset. The confirmations
        // are not created with it, so the delete one is built here.
        var i18n = new CrudI18n();
        i18n.setNewItem(getTranslation(locale, "admin.closure.add"));
        i18n.setEditItem(getTranslation(locale, "admin.closure.edit"));
        i18n.setSaveItem(getTranslation(locale, "admin.save"));
        i18n.setDeleteItem(getTranslation(locale, "admin.delete"));
        i18n.setCancel(getTranslation(locale, "admin.cancel"));
        i18n.setEditLabel(getTranslation(locale, "admin.edit"));
        var button = new CrudI18n.Confirmations.Confirmation.Button();
        button.setConfirm(getTranslation(locale, "admin.delete"));
        button.setDismiss(getTranslation(locale, "admin.cancel"));
        var delete = new CrudI18n.Confirmations.Confirmation();
        delete.setTitle(getTranslation(locale, "admin.closure.delete.title"));
        delete.setContent(getTranslation(locale, "admin.closure.delete.body"));
        delete.setButton(button);
        var confirmations = new CrudI18n.Confirmations();
        confirmations.setDelete(delete);
        i18n.setConfirm(confirmations);
        return i18n;
    }

    /**
     * The one rule Crud does not know about. Saving is not refused, it is
     * asked about: the administrator is shown which orders fall on that day and
     * decides, because the alternative is either cancelling somebody's cake
     * without telling them or refusing a closure that genuinely has to happen.
     */
    void saveUnlessItStrandsOrders(PickupClosure closure) {
        var affected = affectedOrders(closure.getDate(), closure.getLocation());
        if (affected.isEmpty()) {
            save(closure);
            return;
        }
        var dialog = new ConfirmDialog();
        dialog.setHeader(getTranslation("admin.closure.affected.title", affected.size()));
        dialog.setText(getTranslation("admin.closure.affected.body", String.join(", ", affected)));
        dialog.setCancelable(true);
        dialog.setConfirmText(getTranslation("admin.closure.add"));
        dialog.addConfirmListener(event -> save(closure));
        // Refused: the row never reaches the database, so the grid is put back
        // to what the database still says.
        dialog.addCancelListener(event -> refresh());
        com.vaadin.bakery.base.ui.BackClosable.confirm(dialog);
        dialog.open();
    }

    private List<String> affectedOrders(LocalDate date, PickupLocation location) {
        if (date == null) {
            return List.of();
        }
        return orders.findByPickupDateAndStateInOrderByPickupTimeAsc(date,
                        List.of(OrderState.NEW, OrderState.CONFIRMED, OrderState.IN_PREPARATION, OrderState.READY))
                .stream()
                .filter(order -> location == null || order.getPickupLocation().equals(location))
                .map(order -> order.getReference())
                .toList();
    }

    private void save(PickupClosure closure) {
        // Every closure made here is a whole day. Half days exist in the model
        // for the dataset, and nothing in this screen creates one.
        closure.setWholeDay(true);
        if (closure.getKind() == null) {
            closure.setKind(PickupClosure.ClosureKind.MAINTENANCE);
        }
        closures.save(closure);
        refresh();
    }

    private void refresh() {
        grid.setItems(closures.findAll().stream()
                .sorted((left, right) -> left.getDate().compareTo(right.getDate()))
                .toList());
    }

    Grid<PickupClosure> grid() {
        return grid;
    }

    Crud<PickupClosure> crud() {
        return crud;
    }
}
