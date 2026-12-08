package com.vaadin.bakery.base.ui;

import com.vaadin.flow.component.ComponentUtil;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.page.History;
import com.vaadin.flow.router.Location;
import com.vaadin.flow.router.NavigationTrigger;
import java.io.Serializable;

/**
 * Navigation between a master and its details that does not pile up history.
 *
 * The order board and the shop put the detail in the route, so every detail
 * opened is a navigation, and {@code UI.navigate} always pushes: ten orders
 * looked at were ten backs to get off the board, and closing a detail pushed
 * the master on top of it, so back reopened the detail just closed. There is
 * no option on {@code navigate} to replace instead, in 25.4.0-rc3, and
 * {@code History.replaceState(state, location, true)} navigates only through
 * the browser, so nothing happens without one.
 *
 * So the server navigates without touching history, through the router's
 * programmatic trigger, which is the one that pushes nothing, and then puts the
 * URL right: a replace for a detail opened from a detail, and for a close, a
 * back when the entry under the detail is the master, which only the browser
 * knows, or a replace when it is not. The back comes to the server as a history
 * navigation to the view it is already showing, and is not rendered twice.
 */
public final class Details implements Serializable {

    /** The master a close went back to, until the browser's back arrives. */
    private String returning;

    private Details() {
    }

    private static Details of(UI ui) {
        var details = ComponentUtil.getData(ui, Details.class);
        if (details == null) {
            details = new Details();
            ComponentUtil.setData(ui, Details.class, details);
        }
        details.wrap(ui.getPage().getHistory());
        return details;
    }

    /**
     * Opens a detail. From another detail of the same master it replaces the
     * entry, so one back from any detail lands on the master however many
     * were opened in a row. From the master it pushes, as any navigation does.
     */
    public static void open(UI ui, String master, String location) {
        var current = ui.getInternals().getActiveViewLocation().getPath();
        if (!isDetailOf(master, current) || current.equals(location)) {
            ui.navigate(location);
            return;
        }
        ui.getInternals().getRouter().navigate(ui, new Location(location), NavigationTrigger.PROGRAMMATIC);
        ui.getPage().getHistory().replaceState(null, location);
    }

    /** Closes the detail: back to the master if it is under it, else a replace. */
    public static void close(UI ui, String master) {
        var current = ui.getInternals().getActiveViewLocation().getPath();
        if (!isDetailOf(master, current)) {
            ui.navigate(master);
            return;
        }
        var details = of(ui);
        BackClosable.of(ui);
        ui.getInternals().getRouter().navigate(ui, new Location(master), NavigationTrigger.PROGRAMMATIC);
        if (ui.getInternals().getActiveViewLocation().getPath().equals(master)) {
            details.returning = master;
            ui.getPage().executeJs(BackClosable.ClientJs.class).closeDetail(master);
        }
    }

    static boolean isDetailOf(String master, String path) {
        return path != null && path.startsWith(master + "/");
    }

    /**
     * The browser's back to the master the server already shows is not a
     * navigation: rendering it again runs every enter and after navigation
     * observer a second time. Anything else goes to the router as before.
     */
    private void wrap(History history) {
        var handler = history.getHistoryStateChangeHandler();
        if (handler == null || handler instanceof Skipping) {
            return;
        }
        history.setHistoryStateChangeHandler(new Skipping(this, handler));
    }

    private record Skipping(Details details, History.HistoryStateChangeHandler delegate)
            implements History.HistoryStateChangeHandler {

        @Override
        public void onHistoryStateChange(History.HistoryStateChangeEvent event) {
            var expected = details.returning;
            details.returning = null;
            var ui = event.getSource().getUI();
            var path = event.getLocation().getPath();
            if (expected != null && expected.equals(path)
                    && path.equals(ui.getInternals().getActiveViewLocation().getPath())) {
                return;
            }
            delegate.onHistoryStateChange(event);
        }
    }
}
