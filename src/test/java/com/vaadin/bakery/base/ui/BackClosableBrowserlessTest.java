package com.vaadin.bakery.base.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.Application;
import com.vaadin.bakery.TestLogin;
import com.vaadin.bakery.catalogue.ui.StorefrontView;
import com.vaadin.bakery.ordering.OrderRepository;
import com.vaadin.bakery.ordering.ui.OrderBoardView;
import com.vaadin.browserless.SpringBrowserlessTest;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.dom.DomEvent;
import com.vaadin.flow.internal.JacksonUtils;
import com.vaadin.flow.internal.nodefeature.ElementListenerMap;
import com.vaadin.flow.component.page.History;
import com.vaadin.flow.router.Location;
import com.vaadin.flow.router.NavigationTrigger;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Back closes the topmost overlay, feature 19, MOB-09 to MOB-11.
 *
 * Browserless has no browser and no history, so back is what the client half
 * sends when the browser goes back over an overlay's entry: the DOM event on
 * the topmost overlay, carrying the level that is left. What the server asks
 * the browser to do in return, push an entry or go back over one, is read from
 * the calls it recorded. Whether the browser and its router then behave is the
 * browser tier's question, {@code BackClosesOverlayIT}.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
class BackClosableBrowserlessTest extends SpringBrowserlessTest {

    @Autowired
    private OrderRepository orders;

    @AfterEach
    void signOut() {
        TestLogin.out();
    }

    private static BackClosable back() {
        return BackClosable.of(UI.getCurrent());
    }

    private static String route() {
        return UI.getCurrent().getInternals().getActiveViewLocation().getPath();
    }

    /** What the browser's back button sends, fired on the overlay on top. */
    private static void pressBack(Component topmost, int levelLeft) {
        var data = JacksonUtils.createObjectNode();
        data.put("event.detail.level", levelLeft);
        topmost.getElement().getNode().getFeature(ElementListenerMap.class)
                .fireEvent(new DomEvent(topmost.getElement(), BackClosable.EVENT, data));
    }

    private static Dialog openDialog() {
        var dialog = new Dialog();
        BackClosable.dialog(dialog);
        dialog.open();
        return dialog;
    }

    private static List<String> sentSince(int before) {
        var sent = back().sent();
        return sent.subList(Math.min(before, sent.size()), sent.size());
    }

    /** MOB-09. */
    @Test
    void backClosesTheDialogWithoutChangingTheRoute() {
        navigate(StorefrontView.class);
        var before = back().sent().size();
        var dialog = openDialog();

        assertEquals(List.of("push(1)"), sentSince(before), "opening it pushed one entry");
        assertEquals(1, back().depth());

        pressBack(dialog, 0);

        assertFalse(dialog.isOpened(), "back closed the dialog");
        assertEquals(0, back().depth());
        assertEquals(List.of("push(1)"), sentSince(before),
                "and nothing went back again: the browser already did");
        assertEquals(StorefrontView.ROUTE, route(), "the route did not change");
    }

    /** MOB-10. */
    @Test
    void closingFromTheScreenGoesBackOverItsOwnEntryOnce() {
        navigate(StorefrontView.class);
        var before = back().sent().size();
        var dialog = openDialog();

        // Its own close button, Escape and a click outside all end here.
        dialog.close();
        dialog.close();

        assertEquals(List.of("push(1)", "closed(1)"), sentSince(before),
                "one entry pushed, one went back over, none left behind");
        assertEquals(0, back().depth());
        assertEquals(StorefrontView.ROUTE, route());
    }

    /** MOB-11. */
    @Test
    void backOverAConfirmationOverADialogClosesOnlyTheConfirmation() {
        navigate(StorefrontView.class);
        var dialog = openDialog();
        var confirm = new ConfirmDialog();
        BackClosable.confirm(confirm);
        confirm.open();
        assertEquals(2, back().depth(), "two overlays, two entries");

        pressBack(confirm, 1);

        assertFalse(confirm.isOpened(), "the confirmation is closed");
        assertTrue(dialog.isOpened(), "the dialog under it is not");
        assertEquals(1, back().depth());
        assertTrue(back().isTopmost(BackClosable.track(dialog, dialog::close)), "and it is on top again");

        pressBack(dialog, 0);
        assertFalse(dialog.isOpened(), "a second back closes the dialog too");
    }

    /**
     * MOB-31. A Select's list is an overlay on a phone, docked to the bottom
     * like a native sheet. What the browser does is the {@code opened}
     * property changing, which the server hears as a property change.
     */
    @Test
    void backClosesASelectsListAndAChoiceLeavesNoEntry() {
        navigate(StorefrontView.class);
        var select = $(Select.class).first();
        var before = back().sent().size();

        select.getElement().setProperty("opened", true);
        assertEquals(List.of("push(1)"), sentSince(before), "opening it pushed one entry");

        pressBack(select, 0);
        assertFalse(select.getElement().getProperty("opened", false), "back closed it");
        assertEquals(0, back().depth());
        assertEquals(StorefrontView.ROUTE, route(), "and the route did not change");

        select.getElement().setProperty("opened", true);
        select.getElement().setProperty("opened", false);
        assertEquals(List.of("push(1)", "push(1)", "closed(1)"), sentSince(before),
                "closed by a choice, it went back over its own entry once");
    }

    /** An overlay removed with the page it was on has nothing to go back over. */
    @Test
    void aDialogDetachedByANavigationLeavesNoEntryToGoBackOver() {
        navigate(StorefrontView.class);
        var dialog = new Dialog();
        BackClosable.dialog(dialog);
        UI.getCurrent().add(dialog);
        dialog.open();
        var before = back().sent().size();

        UI.getCurrent().remove(dialog);

        assertEquals(0, back().depth());
        assertEquals(List.of(), sentSince(before), "the navigation took the entry, not a back");
    }

    /**
     * Three orders opened one from another replace each other's entry, and a
     * close lands on the board. The browser's back to the board it is already
     * showing does not render the board a second time.
     */
    @Test
    void closingADetailDoesNotRenderTheMasterTwice() {
        TestLogin.asBarista();
        var references = orders.findAll().stream().limit(3).map(order -> order.getReference()).toList();
        var ui = UI.getCurrent();
        navigate(OrderBoardView.class);
        var history = ui.getPage().getHistory();
        // The client router installs this on its first navigation; browserless has none.
        history.setHistoryStateChangeHandler(event -> ui.getInternals().getRouter()
                .navigate(ui, event.getLocation(), event.getTrigger()));

        Details.open(ui, OrderBoardView.ROUTE, OrderBoardView.ROUTE + "/" + references.get(0));
        Details.open(ui, OrderBoardView.ROUTE, OrderBoardView.ROUTE + "/" + references.get(1));
        Details.open(ui, OrderBoardView.ROUTE, OrderBoardView.ROUTE + "/" + references.get(2));
        assertEquals(OrderBoardView.ROUTE + "/" + references.get(2), route(), "the third order is open");

        Details.close(ui, OrderBoardView.ROUTE);
        assertEquals(OrderBoardView.ROUTE, route(), "closing it shows the board");

        var renders = new AtomicInteger();
        ui.addAfterNavigationListener(event -> renders.incrementAndGet());
        history.getHistoryStateChangeHandler().onHistoryStateChange(new History.HistoryStateChangeEvent(
                history, null, new Location(OrderBoardView.ROUTE), NavigationTrigger.HISTORY));
        assertEquals(0, renders.get(), "the browser's back to the board is not a second navigation");

        history.getHistoryStateChangeHandler().onHistoryStateChange(new History.HistoryStateChangeEvent(
                history, null, new Location(OrderBoardView.ROUTE + "/" + references.get(0)),
                NavigationTrigger.HISTORY));
        assertEquals(1, renders.get(), "while any other history navigation still is one");
    }

    /**
     * The kitchen's production summary is a detail that is not a route: its
     * button pushes an entry, back closes it, and its own close button goes
     * back over the entry once.
     */
    @Test
    void backClosesTheKitchenSummary() {
        TestLogin.asBaker();
        navigate(com.vaadin.bakery.ordering.ui.KitchenBoardView.class);
        var layout = $(com.vaadin.flow.component.masterdetaillayout.MasterDetailLayout.class).single();
        var toggle = $(com.vaadin.flow.component.button.Button.class).all().stream()
                .filter(button -> button.getIcon() instanceof com.vaadin.flow.component.icon.Icon icon
                        && "vaadin:clipboard-text".equals(icon.getElement().getAttribute("icon")))
                .findFirst().orElseThrow();
        var before = back().sent().size();

        test(toggle).click();
        assertTrue(layout.getDetail() != null, "the summary is open");
        assertEquals(List.of("push(1)"), sentSince(before), "opening it pushed one entry");

        pressBack(layout, 0);
        assertEquals(null, layout.getDetail(), "back closed it");
        assertEquals(0, back().depth());
        assertEquals("kitchen", route(), "and the route did not change");

        test(toggle).click();
        test(toggle).click();
        assertEquals(List.of("push(1)", "push(1)", "closed(1)"), sentSince(before),
                "closed from the screen, it went back over its own entry once");
    }
}
