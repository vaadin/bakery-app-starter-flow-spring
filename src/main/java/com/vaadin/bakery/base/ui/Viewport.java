package com.vaadin.bakery.base.ui;

import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.page.WindowSize;
import com.vaadin.flow.signals.Signal;
import com.vaadin.flow.signals.local.ValueSignal;
import java.io.Serializable;
import java.util.Optional;

/**
 * Which kind of device a UI is on, as signals.
 *
 * One per UI, derived from {@code Page.windowSizeSignal()}, so a view binds a
 * column's visibility or a layout switch to {@link #phone()} instead of
 * reading the window size itself. The numbers are the breakpoints of
 * {@code specs/features/19-mobile-pwa.md}, and the shell's stylesheet uses the
 * same ones, so a view never disagrees with its own CSS about the device.
 *
 * A browserless test has no window: the page reports nothing and the signal
 * stays at its initial size. {@link #simulate(int, int)} stands in for the
 * browser there, and is what every responsive test drives.
 */
public final class Viewport implements Serializable {

    /** Narrower than this is a phone. */
    public static final int PHONE_WIDTH = 600;
    /** Lower than this is a phone too: a phone in landscape. */
    public static final int PHONE_HEIGHT = 500;
    /** Up to this wide, and not a phone, is a tablet. */
    public static final int TABLET_WIDTH = 1024;

    private final ValueSignal<Optional<WindowSize>> simulated = new ValueSignal<>(Optional.empty());
    private final Signal<WindowSize> size;
    private final Signal<Boolean> phone;
    private final Signal<Boolean> tablet;

    private Viewport(UI ui) {
        var window = ui.getPage().windowSizeSignal();
        size = Signal.computed(() -> simulated.get().orElseGet(window::get));
        phone = Signal.computed(() -> isPhone(size.get()));
        tablet = Signal.computed(() -> isTablet(size.get()));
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

    /** True under 600 pixels wide, or under 500 high. */
    public Signal<Boolean> phone() {
        return phone;
    }

    /** True from 600 to 1024 pixels wide, when it is not a phone. */
    public Signal<Boolean> tablet() {
        return tablet;
    }

    /** The size the two signals are derived from. */
    public Signal<WindowSize> size() {
        return size;
    }

    /**
     * Fixes the size, as if the browser had reported it. For tests: browserless
     * has no window, and {@code Page.setWindowSize} is not public.
     */
    public void simulate(int width, int height) {
        simulated.set(Optional.of(new WindowSize(width, height)));
    }

    /** Back to whatever the browser reports. */
    public void stopSimulating() {
        simulated.set(Optional.empty());
    }

    /**
     * The page starts its signal at 0 by 0 until the browser has said anything,
     * which is not a phone but an unknown: treated as a desktop, which is what
     * the application was before this class existed.
     */
    static boolean isKnown(WindowSize size) {
        return size.width() > 0 && size.height() > 0;
    }

    static boolean isPhone(WindowSize size) {
        return isKnown(size) && (size.width() < PHONE_WIDTH || size.height() < PHONE_HEIGHT);
    }

    static boolean isTablet(WindowSize size) {
        return isKnown(size) && !isPhone(size) && size.width() <= TABLET_WIDTH;
    }
}
