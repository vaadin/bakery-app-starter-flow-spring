package com.vaadin.bakery.base.ui;

import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.masterdetaillayout.MasterDetailLayout;
import com.vaadin.flow.function.SerializableConsumer;
import com.vaadin.flow.function.SerializableSupplier;
import com.vaadin.flow.signals.Signal;
import java.io.Serializable;

/**
 * Overlays fill the screen on a phone, through the components' own size API.
 *
 * Dialog has no full screen variant, and its width and height are written
 * inline on its overlay part, where no stylesheet reaches them without
 * {@code !important}. So the size is set in Java, from {@link Viewport#phone()}:
 * 100% on a phone, and whatever the view asked for everywhere else. The
 * stylesheet only takes away the theme's inset, radius and shadow, through
 * documented properties and parts.
 *
 * A dialog, a confirmation and a master detail layout register once, when they
 * are built. The size the view set is read the first time the phone needs the
 * screen, so a width set after registering still counts.
 */
public final class PhoneOverlays {

    private static final String FULL = "100%";

    private PhoneOverlays() {
    }

    /** A dialog: the full width and height on a phone. */
    public static void dialog(Dialog dialog) {
        fill(dialog, new Size(dialog::getWidth, dialog::setWidth), new Size(dialog::getHeight, dialog::setHeight));
    }

    /** A confirmation: the same as a dialog. */
    public static void confirm(ConfirmDialog dialog) {
        fill(dialog, new Size(dialog::getWidth, dialog::setWidth), new Size(dialog::getHeight, dialog::setHeight));
    }

    /** A master detail layout: its detail, shown as an overlay, covers the master. */
    public static void detail(MasterDetailLayout layout) {
        fill(layout, new Size(layout::getOverlaySize, layout::setOverlaySize));
    }

    private static void fill(Component owner, Size... sizes) {
        owner.whenAttached(ui -> {
            var phone = Viewport.of(ui).phone();
            return Signal.effect(owner, () -> {
                var full = phone.get();
                for (Size size : sizes) {
                    size.apply(full);
                }
            });
        });
    }

    /** One size: what the view asked for, kept while the phone overrides it. */
    private static final class Size implements Serializable {

        private final SerializableSupplier<String> getter;
        private final SerializableConsumer<String> setter;
        private boolean overridden;
        private String own;

        Size(SerializableSupplier<String> getter, SerializableConsumer<String> setter) {
            this.getter = getter;
            this.setter = setter;
        }

        void apply(boolean full) {
            if (full && !overridden) {
                own = getter.get();
                overridden = true;
                setter.accept(FULL);
            } else if (!full && overridden) {
                overridden = false;
                setter.accept(own);
            }
        }
    }
}
