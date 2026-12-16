package com.vaadin.bakery.base.ui;

import com.vaadin.bakery.base.i18n.Translations;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.applayout.AppLayout;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.contextmenu.ContextMenuBase;
import com.vaadin.flow.component.crud.Crud;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.popover.Popover;
import com.vaadin.flow.function.SerializableRunnable;
import com.vaadin.flow.function.SerializableSupplier;
import com.vaadin.flow.js.JsDefinition;
import com.vaadin.flow.js.JsExpression;
import com.vaadin.flow.js.JsInvokers;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * Back closes the topmost overlay instead of leaving the page.
 *
 * A dialog has no history of its own in Flow, so on a phone, where a dialog
 * fills the screen and looks like a page, back took the person off the page
 * under it. This gives every overlay one history entry at the same URL while it
 * is open. Back over that entry closes the overlay and does not route; closing
 * it from the screen goes back over the entry, so entries never pile up.
 *
 * The server half keeps the stack of open overlays per UI. The client half,
 * {@code META-INF/resources/scripts/back-closable.js}, keeps the entries, stops
 * the popstate before the router sees it, and reports which level is left
 * through an event on the topmost overlay's own element. On the topmost one,
 * because a modal dialog makes the rest of the UI inert, and an event anywhere
 * else would be dropped by the server.
 *
 * Every overlay in the application registers through one of the static
 * methods: {@link #dialog}, {@link #confirm}, {@link #popover}, {@link #crud},
 * {@link #drawer}, {@link #dropdown} and {@link #menu}. Anything else that behaves like an overlay, a master
 * detail layout's detail that is not a route for instance, uses
 * {@link #track} and reports its own opening and closing.
 */
public final class BackClosable implements Serializable {

    /** The DOM event the client fires on the topmost overlay. */
    static final String EVENT = "bakery-overlay-back";
    /** The client half, served from {@code META-INF/resources}. */
    static final String SCRIPT = "context://scripts/back-closable.js";

    private final UI ui;
    private final List<Overlay> stack = new ArrayList<>();
    /** What the server asked the browser to do, newest last. For the tests. */
    private final List<String> sent = new ArrayList<>();

    private BackClosable(UI ui) {
        this.ui = ui;
        ui.getPage().addJavaScript(SCRIPT);
        // The words of the notice the client shows itself, at the first entry
        // of the installed application, where a back would leave it.
        Translations.onLocale(ui, locale -> ui.getPage().executeJs(ClientJs.class)
                .texts(ui.getTranslation(locale, "app.backAgainToLeave")));
    }

    /** The one for this UI, created, and its script loaded, on first use. */
    public static BackClosable of(UI ui) {
        var back = ComponentUtil.getData(ui, BackClosable.class);
        if (back == null) {
            back = new BackClosable(ui);
            ComponentUtil.setData(ui, BackClosable.class, back);
        }
        return back;
    }

    /**
     * A dialog: open pushes an entry, back closes it. Every dialog registers
     * here, so this is also where it learns to fill the screen on a phone.
     */
    public static Overlay dialog(Dialog dialog) {
        PhoneOverlays.dialog(dialog);
        var overlay = track(dialog, dialog::close);
        dialog.addOpenedChangeListener(event -> overlay.changed(event.isOpened()));
        return overlay;
    }

    /** A confirmation. Back is the same as its cancel: nothing is confirmed. */
    public static Overlay confirm(ConfirmDialog dialog) {
        PhoneOverlays.confirm(dialog);
        var overlay = track(dialog, dialog::close);
        dialog.addOpenedChangeListener(event -> overlay.changed(event.isOpened()));
        return overlay;
    }

    /** A popover, for a modal one. A hover tooltip has no business in history. */
    public static Overlay popover(Popover popover) {
        var overlay = track(popover, popover::close);
        popover.addOpenedChangeListener(event -> overlay.changed(event.isOpened()));
        return overlay;
    }

    /**
     * A field's dropdown: the list of a Select, a ComboBox or a
     * MultiSelectComboBox, the calendar of a DatePicker, the times of a
     * TimePicker. On a phone the Select and the calendar dock to the bottom
     * like a native sheet, and back is how an Android user closes one.
     *
     * Through the element's {@code opened} property rather than each
     * component's own API, because there is no common one: Select keeps
     * {@code setOpened} and its listener protected, TimePicker has neither, and
     * ComboBox has a setter with no listener. Every one of the web components
     * has the property and fires {@code opened-changed}.
     */
    public static Overlay dropdown(Component field) {
        var element = field.getElement();
        var overlay = track(field, () -> element.setProperty("opened", false));
        element.addPropertyChangeListener("opened", "opened-changed",
                event -> overlay.changed(element.getProperty("opened", false)));
        return overlay;
    }

    /** A context menu, while it is open. */
    public static Overlay menu(ContextMenuBase<?, ?, ?> menu) {
        var overlay = track(menu, menu::close);
        menu.addOpenedChangeListener(event -> overlay.changed(event.isOpened()));
        return overlay;
    }

    /**
     * A Crud's editor. Crud tells nobody when its editor opens or closes, and
     * has no getter for it either, so the five events that open and close it
     * stand in: new and edit open it, save, cancel and delete close it. Back
     * closes it as a cancel would, without the cancel's question about unsaved
     * changes, which Crud asks on the client where the server cannot reach.
     * Called after the view's own listeners, so a save the view refuses by
     * throwing never reaches the one here.
     */
    public static Overlay crud(Crud<?> crud) {
        var overlay = track(crud, () -> crud.setOpened(false));
        crud.addNewListener(event -> overlay.changed(true));
        crud.addEditListener(event -> overlay.changed(true));
        crud.addSaveListener(event -> overlay.changed(false));
        crud.addCancelListener(event -> overlay.changed(false));
        crud.addDeleteListener(event -> overlay.changed(false));
        return overlay;
    }

    /**
     * The drawer, while it covers the page. On a desktop it is a column beside
     * the content and back has nothing to close, so it only counts when the
     * condition holds at the moment it opens.
     */
    public static Overlay drawer(AppLayout layout, SerializableSupplier<Boolean> covers) {
        var overlay = track(layout, () -> layout.setDrawerOpened(false));
        layout.getElement().addPropertyChangeListener("drawerOpened", event -> {
            if (layout.isDrawerOpened()) {
                if (covers.get()) {
                    overlay.changed(true);
                }
            } else {
                overlay.changed(false);
            }
        });
        return overlay;
    }

    /**
     * Anything else that opens over the page and closes again. The caller says
     * when through {@link Overlay#changed}; back runs {@code close}, which has
     * to close it and is free to report that too.
     */
    public static Overlay track(Component owner, SerializableRunnable close) {
        var existing = ComponentUtil.getData(owner, Overlay.class);
        if (existing != null) {
            return existing;
        }
        var overlay = new Overlay(owner, close);
        ComponentUtil.setData(owner, Overlay.class, overlay);
        // Removed with the page it was on: a navigation took the entry with it,
        // the client saw to that, and there is nothing to go back over.
        owner.addDetachListener(event -> overlay.forget());
        // The client fires this on the topmost overlay with the level back left.
        owner.getElement().addEventListener(EVENT, event -> {
            var level = (int) event.getEventData().get("event.detail.level").asDouble(0);
            // The UI it opened in: a dialog that opened in this round trip is
            // not attached yet.
            if (overlay.openIn != null) {
                overlay.openIn.back(level);
            }
        }).addEventData("event.detail.level");
        return overlay;
    }

    /** How many overlays are open, which is how many entries are ours. */
    public int depth() {
        return stack.size();
    }

    /** Whether this one is the overlay on top. */
    public boolean isTopmost(Overlay overlay) {
        return !stack.isEmpty() && stack.getLast() == overlay;
    }

    /**
     * What back does: closes every overlay above the level, topmost first,
     * without going back again for any of them, because the browser already
     * did. Public so a test can do what the browser's button does.
     */
    public void back(int level) {
        while (stack.size() > Math.max(0, level)) {
            var top = stack.removeLast();
            top.closingByBack = true;
            try {
                top.close.run();
            } finally {
                top.closingByBack = false;
            }
        }
    }

    /** The calls made to the client, oldest first. Package private, for the tests. */
    List<String> sent() {
        return List.copyOf(sent);
    }

    private void opened(Overlay overlay) {
        if (stack.contains(overlay)) {
            return;
        }
        stack.add(overlay);
        var level = stack.size();
        record("push(" + level + ")");
        // On the overlay's own element, so it waits until the element is in
        // the page: a dialog attaches itself in the same round trip it opens.
        overlay.owner().getElement().executeJs(ClientJs.class).push(level);
    }

    private void closed(Overlay overlay) {
        var index = stack.indexOf(overlay);
        if (index < 0) {
            return;
        }
        stack.remove(index);
        var level = index + 1;
        record("closed(" + level + ")");
        // Through the page, not the element: the element may be on its way out.
        ui.getPage().executeJs(ClientJs.class).closed(level);
    }

    private void forgotten(Overlay overlay) {
        stack.remove(overlay);
    }

    private void record(String call) {
        sent.add(call);
        if (sent.size() > 32) {
            sent.removeFirst();
        }
    }

    /**
     * The calls into the client half. Declared rather than sent as strings, so
     * the page needs no {@code unsafe-eval} under the content security policy.
     */
    @JsDefinition
    public interface ClientJs extends JsInvokers {

        /** Pushes the entry of the overlay this element is, at its level. */
        @JsExpression("window.Vaadin.bakeryBack && window.Vaadin.bakeryBack.push(this, $0)")
        void push(int level);

        /** The overlay at this level closed from the screen. */
        @JsExpression("window.Vaadin.bakeryBack && window.Vaadin.bakeryBack.closed($0)")
        void closed(int level);

        /** The words the client half shows on its own, kept for when it needs them. */
        @JsExpression("window.Vaadin.bakeryBackTexts = Object.assign(window.Vaadin.bakeryBackTexts || {}, { exit: $0 })")
        void texts(String exit);

        /** The server shows the master now: back to it, or replace the detail's entry. */
        @JsExpression("window.Vaadin.bakeryBack && window.Vaadin.bakeryBack.closeDetail($0)")
        void closeDetail(String master);
    }

    /** One overlay: what it is, how back closes it, and the UI it opened in. */
    public static final class Overlay implements Serializable {

        private final Component owner;
        private final SerializableRunnable close;
        private boolean closingByBack;
        private BackClosable openIn;

        private Overlay(Component owner, SerializableRunnable close) {
            this.owner = owner;
            this.close = close;
        }

        Component owner() {
            return owner;
        }

        /** Reports that it opened or closed, from whatever event says so. */
        public void changed(boolean open) {
            if (open) {
                // A dialog opens before it is attached: it attaches itself to
                // the current UI in the same round trip.
                var ui = owner.getUI().orElseGet(UI::getCurrent);
                if (ui == null) {
                    return;
                }
                openIn = BackClosable.of(ui);
                openIn.opened(this);
            } else if (openIn != null) {
                if (!closingByBack) {
                    openIn.closed(this);
                }
                openIn = null;
            }
        }

        private void forget() {
            if (openIn != null) {
                openIn.forgotten(this);
                openIn = null;
            }
        }
    }
}
