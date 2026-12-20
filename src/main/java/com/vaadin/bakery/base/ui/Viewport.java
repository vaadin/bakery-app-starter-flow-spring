package com.vaadin.bakery.base.ui;

import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.page.PendingJavaScriptResult;
import com.vaadin.flow.component.page.WindowSize;
import com.vaadin.flow.js.JsDefinition;
import com.vaadin.flow.js.JsExpression;
import com.vaadin.flow.js.JsInvokers;
import com.vaadin.flow.signals.Signal;
import com.vaadin.flow.signals.local.ValueSignal;
import java.io.Serializable;
import java.util.Optional;

/**
 * Which kind of device a UI is on, as signals.
 *
 * One per UI, derived from {@code Page.windowSizeSignal()} and from whether the
 * primary pointer is coarse, so a view binds a column's visibility or a layout
 * switch to {@link #phone()} instead of reading the window size itself.
 *
 * A phone is AppLayout's own touch optimised condition, the media query
 * {@code (pointer: coarse) and (max-width: 800px) and (min-height: 500px)}
 * that decides when the layout moves a touch optimised navbar item to the
 * bottom. The shell's bottom bar, its compact header and its full screen
 * overlays all switch on that one condition, so the bar is never shown where
 * the layout keeps it at the top. The stylesheet uses the same query, written
 * out in {@code styles/base/layout.css}.
 *
 * Content reflow is a different question, and {@link #narrow()} answers it:
 * the available width alone, whatever the pointer. A desktop browser zoomed to
 * 400% is 320 CSS pixels wide with a mouse, which is not a phone to AppLayout
 * and still has no room for an eight column table. WCAG 1.4.10 measures reflow
 * at that width, so the order board's cards and the admin grids' reduced
 * columns follow the width, and the shell follows the pointer.
 *
 * A browserless test has no window and no pointer: the page reports nothing
 * and the signals stay at their initial values. {@link #simulate(int, int)}
 * stands in for the browser there, and is what every responsive test drives.
 */
public final class Viewport implements Serializable {

    /** Up to this wide, with a coarse pointer, is a phone. AppLayout's number. */
    public static final int PHONE_MAX_WIDTH = 800;
    /** At least this high, too: AppLayout keeps the bar at the top below it. */
    public static final int PHONE_MIN_HEIGHT = 500;
    /** Under this wide is narrow, with any pointer: content reflows. */
    public static final int NARROW_WIDTH = 600;
    /** Up to this wide, and not a phone, is a tablet. */
    public static final int TABLET_WIDTH = 1024;

    private final ValueSignal<Optional<WindowSize>> simulated = new ValueSignal<>(Optional.empty());
    private final ValueSignal<Optional<Boolean>> simulatedCoarse = new ValueSignal<>(Optional.empty());
    private final ValueSignal<Boolean> coarse = new ValueSignal<>(false);
    private final Signal<WindowSize> size;
    private final Signal<Boolean> phone;
    private final Signal<Boolean> tablet;
    private final Signal<Boolean> narrow;

    private Viewport(UI ui) {
        var window = ui.getPage().windowSizeSignal();
        size = Signal.computed(() -> simulated.get().orElseGet(window::get));
        var pointer = Signal.computed(() -> simulatedCoarse.get().orElseGet(coarse::get));
        phone = Signal.computed(() -> isPhone(size.get(), pointer.get()));
        tablet = Signal.computed(() -> isTablet(size.get(), pointer.get()));
        narrow = Signal.computed(() -> isNarrow(size.get()));
        // The window size has a signal of its own; the pointer is asked when
        // the page starts and then reported whenever it changes, as it does
        // when a desktop browser's device emulation is switched on or off, or
        // a tablet gets a keyboard and a mouse. It is the same media feature
        // AppLayout reads, so the two agree. On the UI's own element, which a
        // modal dialog does not make inert for a reported state like this.
        ui.getElement().addEventListener(POINTER_EVENT,
                event -> coarse.set(event.getEventData().get(POINTER_DATA).asBoolean()))
                .addEventData(POINTER_DATA)
                .allowInert();
        ui.getPage().executeJs(PointerJs.class).coarse().then(Boolean.class, coarse::set);
    }

    /** The one for this UI, created the first time it is asked for. */
    public static Viewport of(UI ui) {
        var viewport = ComponentUtil.getData(ui, Viewport.class);
        if (viewport == null) {
            viewport = new Viewport(ui);
            ComponentUtil.setData(ui, Viewport.class, viewport);
        }
        return viewport;
    }

    /** True with a coarse pointer, up to 800 pixels wide and at least 500 high. */
    public Signal<Boolean> phone() {
        return phone;
    }

    /** True up to 1024 pixels wide, when it is not a phone. */
    public Signal<Boolean> tablet() {
        return tablet;
    }

    /**
     * True under 600 CSS pixels wide, with any pointer. What a view's content
     * reflows on: cards instead of a table, fewer columns. A phone in portrait,
     * a narrow window and a desktop zoomed to 200% and more are all narrow.
     */
    public Signal<Boolean> narrow() {
        return narrow;
    }

    /** The size the signals are derived from. */
    public Signal<WindowSize> size() {
        return size;
    }

    /**
     * Fixes the size, as if the browser had reported it, on a touch screen.
     * For tests: browserless has no window, and {@code Page.setWindowSize} is
     * not public.
     */
    public void simulate(int width, int height) {
        simulate(width, height, true);
    }

    /** Fixes the size and whether the pointer is coarse, a finger, or fine, a mouse. */
    public void simulate(int width, int height, boolean coarsePointer) {
        simulated.set(Optional.of(new WindowSize(width, height)));
        simulatedCoarse.set(Optional.of(coarsePointer));
    }

    /** Fixes the size only, leaving the pointer to what the page reports. */
    public void simulateSize(int width, int height) {
        simulated.set(Optional.of(new WindowSize(width, height)));
        simulatedCoarse.set(Optional.empty());
    }

    /** Back to whatever the browser reports. */
    public void stopSimulating() {
        simulated.set(Optional.empty());
        simulatedCoarse.set(Optional.empty());
    }

    /**
     * The page starts its signal at 0 by 0 until the browser has said anything,
     * which is not a phone but an unknown: treated as a desktop, which is what
     * the application was before this class existed.
     */
    static boolean isKnown(WindowSize size) {
        return size.width() > 0 && size.height() > 0;
    }

    static boolean isPhone(WindowSize size, boolean coarsePointer) {
        return isKnown(size) && coarsePointer
                && size.width() <= PHONE_MAX_WIDTH && size.height() >= PHONE_MIN_HEIGHT;
    }

    static boolean isNarrow(WindowSize size) {
        return isKnown(size) && size.width() < NARROW_WIDTH;
    }

    static boolean isTablet(WindowSize size, boolean coarsePointer) {
        return isKnown(size) && !isPhone(size, coarsePointer) && size.width() <= TABLET_WIDTH;
    }

    /** The DOM event the page fires on the UI element when the pointer changes. */
    static final String POINTER_EVENT = "bakery-pointer";
    private static final String POINTER_DATA = "event.detail.coarse";

    /**
     * The pointer media feature, read the way AppLayout's stylesheet reads it,
     * and watched from then on: each change is fired as {@link #POINTER_EVENT}
     * on the body, the UI's element. Watched once per page.
     */
    @JsDefinition
    public interface PointerJs extends JsInvokers {

        @JsExpression("""
                const query = window.matchMedia('(pointer: coarse)');
                if (!window.__bakeryPointer) {
                  window.__bakeryPointer = true;
                  query.addEventListener('change', (event) => document.body.dispatchEvent(
                      new CustomEvent('bakery-pointer', { detail: { coarse: event.matches } })));
                }
                return query.matches""")
        PendingJavaScriptResult coarse();
    }
}
