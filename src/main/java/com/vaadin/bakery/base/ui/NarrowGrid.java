package com.vaadin.bakery.base.ui;

import com.vaadin.bakery.base.i18n.Translations;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.data.renderer.ComponentRenderer;
import com.vaadin.flow.function.SerializableFunction;
import com.vaadin.flow.signals.Signal;
import java.io.Serializable;
import java.util.List;

/**
 * An admin grid on a narrow screen: the columns that identify a row and act on
 * it stay, the rest are hidden, and what they held moves into the row's
 * details, opened by a tap on the row.
 *
 * Everything goes through the grid's own API. A hidden column is
 * {@code Column.bindVisible} on the negation of {@link Viewport#narrow()}, so
 * it is not rendered and fetches nothing, and the details are
 * {@code setItemDetailsRenderer} with {@code setDetailsVisibleOnClick}, both
 * switched off again on a wide screen, where every value has its column.
 *
 * Narrow, not phone: a desktop zoomed to 400% has the same 320 pixels a phone
 * has and the same eight columns that do not fit in them.
 */
public final class NarrowGrid {

    private NarrowGrid() {
    }

    /** One value the hidden columns showed, under the same translated name as their header. */
    public record Field<T>(String labelKey, SerializableFunction<T, Component> value, Object... labelParams)
            implements Serializable {

        /** A value that is text. */
        public static <T> Field<T> text(String labelKey, SerializableFunction<T, String> text,
                Object... labelParams) {
            return new Field<>(labelKey, item -> new Span(text.apply(item)), labelParams);
        }
    }

    /**
     * Hides {@code hidden} while the screen is narrow and shows {@code fields}
     * in the row's details instead. Called once, while the view is built for
     * the current UI, as the shell binds its own controls.
     */
    public static <T> void collapse(Grid<T> grid, List<Grid.Column<T>> hidden, List<Field<T>> fields) {
        var narrow = Viewport.of(UI.getCurrent()).narrow();
        var wide = Signal.not(narrow);
        hidden.forEach(column -> column.bindVisible(wide));
        var details = new ComponentRenderer<Component, T>(item -> details(item, fields));
        Signal.effect(grid, () -> {
            var collapsed = narrow.get();
            grid.setItemDetailsRenderer(collapsed ? details : null);
            grid.setDetailsVisibleOnClick(collapsed);
        });
    }

    /**
     * The row's actions first while the screen is narrow, and back in their own
     * place on a wide one. On a phone the right edge of the rows is where the
     * floating button sits, so a button there would be under it; the left edge
     * is free, which is where the product grid has its actions anyway.
     */
    public static <T> void actionsFirst(Grid<T> grid, Grid.Column<T> actions) {
        var narrow = Viewport.of(UI.getCurrent()).narrow();
        var placed = List.copyOf(grid.getColumns());
        var first = new java.util.ArrayList<Grid.Column<T>>();
        first.add(actions);
        placed.stream().filter(column -> column != actions).forEach(first::add);
        Signal.effect(grid, () -> grid.setColumnOrder(narrow.get() ? first : placed));
    }

    /**
     * The notice that the grid's own editing in place, many rows at a time, is
     * for a desktop. Shown only while the screen is narrow, where the columns
     * that are edited in place are hidden.
     */
    public static Div desktopNotice() {
        var icon = new Icon(VaadinIcon.DESKTOP);
        icon.getElement().setAttribute("aria-hidden", "true");
        var notice = new Div(icon, Translations.bindText(new Span(), "admin.desktopOnly"));
        notice.addClassName("desktop-notice");
        notice.getElement().setAttribute("role", "note");
        notice.bindVisible(Viewport.of(UI.getCurrent()).narrow());
        return notice;
    }

    private static Div details(Object item, List<? extends Field<?>> fields) {
        var list = new Div();
        list.addClassName("row-details");
        for (Field<?> field : fields) {
            list.add(row(item, field));
        }
        return list;
    }

    @SuppressWarnings("unchecked")
    private static <T> Div row(Object item, Field<T> field) {
        var label = Translations.bindText(new Span(), field.labelKey(), field.labelParams());
        label.addClassName("row-details__label");
        var value = field.value().apply((T) item);
        value.getElement().getClassList().add("row-details__value");
        var row = new Div(label, value);
        row.addClassName("row-details__row");
        return row;
    }
}
