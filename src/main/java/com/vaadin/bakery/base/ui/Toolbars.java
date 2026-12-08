package com.vaadin.bakery.base.ui;

import com.vaadin.flow.component.HasSize;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.combobox.MultiSelectComboBox;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.icon.VaadinIcon;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.function.SerializableFunction;
import com.vaadin.flow.signals.Signal;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Buttons and dropdowns that take no more room than they need.
 *
 * <p>
 * A toolbar button is an icon whose words are its tooltip and its accessible
 * name. Its text shows as well from 600 CSS pixels up, where there is room for
 * it, through {@link Viewport#narrow()}: the switch is the component's own
 * text, set from Java, not a stylesheet hiding a span.
 *
 * <p>
 * A dropdown is as wide as its longest item. Neither Select nor the combo boxes
 * can size themselves to their items: {@code width: fit-content} gives the
 * field's default width, because the text of the value does not count towards
 * the field's own size. So the width is counted here from the texts the field
 * can show, at {@link #CHARACTER} per character, plus the room its icon, its
 * toggle and its padding take. Measured in the application's own font, a
 * lower case word averages half an em a letter and a word with capitals a
 * little more; a {@code ch}, the width of a zero, came out a third wider than
 * the words it was measuring. A label above the field counts too, but only as
 * itself: it can make
 * the field as wide as the label, never wider. A toolbar dropdown has no
 * visible label at all: an icon in its prefix says what it is, and the words
 * are its accessible name and its tooltip.
 */
public final class Toolbars {

    /** The width one character of an item is counted at. */
    static final String CHARACTER = "0.62em";
    /** The field's own chrome beside its text: padding, the toggle, and the gap. */
    private static final String CHROME = "2.5em";
    /** The same with an icon in the prefix. */
    private static final String CHROME_WITH_PREFIX = "4em";
    /** An overlay item's chrome: its padding and the check mark of a selected item. */
    private static final String ITEM_CHROME = "3.5em";

    private Toolbars() {
    }

    /**
     * An icon button whose words are always its accessible name, its tooltip
     * on a narrow screen, and its visible text from 600 pixels up.
     */
    public static Button labelledIcon(Button button, String key) {
        button.whenAttached(ui -> {
            var narrow = Viewport.of(ui).narrow();
            return Signal.effect(button, () -> {
                var text = button.getTranslation(ui.localeSignal().get(), key);
                var compact = narrow.get();
                button.setAriaLabel(text);
                button.setTooltipText(compact ? text : null);
                button.setText(compact ? "" : text);
            });
        });
        return button;
    }

    /**
     * A dropdown in a toolbar: an icon instead of a label, the label as its
     * accessible name and tooltip, and as wide as its longest item.
     */
    public static <T> Select<T> dropdown(Select<T> select, VaadinIcon icon, String key) {
        select.setPrefixComponent(new Icon(icon));
        select.whenAttached(ui -> Signal.effect(select, () -> {
            var text = select.getTranslation(ui.localeSignal().get(), key);
            select.setAriaLabel(text);
            select.setTooltipText(text);
        }));
        return fit(select);
    }

    /**
     * A Select as wide as the longest thing it can show: an item, the caption
     * of the empty selection, or its placeholder. Measured again on every
     * locale change, since the words change length with the language.
     */
    public static <T> Select<T> fit(Select<T> select) {
        return fit(select, locale -> {
            var generator = select.getItemLabelGenerator();
            Stream<String> items = select.getGenericDataView().getItems()
                    .map(item -> generator == null ? String.valueOf(item) : generator.apply(item));
            var empty = select.isEmptySelectionAllowed() ? select.getEmptySelectionCaption() : null;
            return Stream.concat(items, Stream.of(empty, select.getPlaceholder()));
        }, select.getPrefixComponent() != null, select::getLabel);
    }

    /**
     * Any field, as wide as the longest of the texts given for the locale. For
     * a field whose items are not known in advance, a date or a time, the
     * texts are a sample of the longest one.
     */
    public static <C extends com.vaadin.flow.component.Component & HasSize> C fit(C field,
            SerializableFunction<Locale, Stream<String>> texts, boolean prefix,
            com.vaadin.flow.function.SerializableSupplier<String> label) {
        field.setMaxWidth("100%");
        field.whenAttached(ui -> Signal.effect(field, () -> {
            var chars = longest(texts.apply(ui.localeSignal().get()));
            var width = "calc(" + chars + " * " + CHARACTER + " + " + (prefix ? CHROME_WITH_PREFIX : CHROME) + ")";
            var labelChars = length(label.get());
            field.setWidth(labelChars > 0 ? "max(" + width + ", " + labelChars + " * " + CHARACTER + ")" : width);
        }));
        return field;
    }

    /**
     * A multi select combo box whose overlay is as wide as its longest item,
     * where by default it is as wide as the field. The field itself is as wide
     * as its placeholder.
     */
    public static <T> MultiSelectComboBox<T> fit(MultiSelectComboBox<T> field,
            SerializableFunction<Locale, Stream<String>> items) {
        field.setMaxWidth("100%");
        field.whenAttached(ui -> Signal.effect(field, () -> {
            var locale = ui.localeSignal().get();
            field.setOverlayWidth("calc(" + longest(items.apply(locale)) + " * " + CHARACTER + " + " + ITEM_CHROME + ")");
            field.setWidth("calc(" + length(field.getPlaceholder()) + " * " + CHARACTER + " + " + CHROME + ")");
        }));
        return field;
    }

    private static int longest(Stream<String> texts) {
        return texts.filter(Objects::nonNull).mapToInt(Toolbars::length).max().orElse(0);
    }

    private static int length(String text) {
        return text == null ? 0 : text.strip().codePointCount(0, text.strip().length());
    }
}
