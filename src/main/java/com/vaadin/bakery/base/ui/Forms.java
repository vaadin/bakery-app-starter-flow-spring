package com.vaadin.bakery.base.ui;

import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.signals.Signal;

/**
 * Every form of this application without responsive steps, laid out the one
 * way feature 19 asks for.
 *
 * The layout chooses its own columns from {@link #COLUMN_WIDTH}, and each field
 * fills the column it is in. Labels sit beside their fields where the form has
 * room for both, which the layout decides from its own width, and above them
 * on a narrow screen, under 600 CSS pixels, whatever the form's width: there
 * the label above is the one that leaves the field the whole line.
 *
 * Forms with responsive steps of their own, the storefront's filter bar and the
 * product editor, are not this kind and do not come here.
 */
public final class Forms {

    /** The width of one column, from which the layout counts its columns. */
    public static final String COLUMN_WIDTH = "16rem";

    private Forms() {
    }

    /** Makes the form auto responsive, with labels aside where they fit and above on a narrow screen. */
    public static FormLayout autoResponsive(FormLayout form) {
        form.setAutoResponsive(true);
        form.setColumnWidth(COLUMN_WIDTH);
        form.setExpandColumns(true);
        form.setExpandFields(true);
        form.whenAttached(ui -> {
            var narrow = Viewport.of(ui).narrow();
            return Signal.effect(form, () -> form.setLabelsAside(!narrow.get()));
        });
        return form;
    }
}
