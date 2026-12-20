package com.vaadin.bakery.base.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.Application;
import com.vaadin.bakery.TestLogin;
import com.vaadin.bakery.catalogue.ui.StorefrontView;
import com.vaadin.bakery.ordering.ui.OrderBoardView;
import com.vaadin.browserless.SpringBrowserlessTest;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.applayout.DrawerToggle;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.contextmenu.MenuItem;
import com.vaadin.flow.component.menubar.MenuBar;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.router.RouterLink;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * The shell on a phone, feature 19, MOB-05 to MOB-08.
 *
 * Browserless has no window, so the phone is the viewport signal set by hand,
 * which is exactly what the views bind to.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
class MobileHeaderBrowserlessTest extends SpringBrowserlessTest {

    @AfterEach
    void signOut() {
        TestLogin.out();
    }

    private static void onAPhone() {
        Viewport.of(UI.getCurrent()).simulate(360, 800);
    }

    private HorizontalLayout bottomBar() {
        return find(HorizontalLayout.class).withClassName("bottom-nav").single();
    }

    /** The bar as a person reads it: each destination's path. */
    private List<String> destinations() {
        var bar = bottomBar();
        assertTrue(bar.isVisible(), "the bottom bar shows on a phone");
        return bar.getChildren().map(child -> child instanceof RouterLink link
                ? link.getHref()
                : child.getElement().getAttribute("aria-label")).toList();
    }

    /**
     * A layout built for the person signed in. The first navigation of a test
     * builds the anonymous one, and navigating inside it reuses it, so the
     * route is refreshed with its whole chain first.
     */
    private void signedInOn(Class<? extends Component> view) {
        onAPhone();
        UI.getCurrent().refreshCurrentRoute(true);
        navigate(view);
    }

    /** MOB-05. */
    @Test
    void aVisitorHasShopHoursAndCart() {
        onAPhone();
        UI.getCurrent().refreshCurrentRoute(true);
        navigate(StorefrontView.class);

        assertEquals(List.of("shop", "hours", "cart"), destinations());
    }

    /** MOB-06. */
    @Test
    void aBaristaHasTheBoardTheCounterAndTheDashboard() {
        TestLogin.asBarista();
        signedInOn(OrderBoardView.class);

        assertEquals(List.of("orders", "orders/new", "admin/dashboard"), destinations());
    }

    /** MOB-06. */
    @Test
    void aBakerHasTheBoardAndTheKitchen() {
        TestLogin.asBaker();
        signedInOn(OrderBoardView.class);

        assertEquals(List.of("orders", "kitchen", "shop", "hours"), destinations());
    }

    /** MOB-06. */
    @Test
    void anAdminHasTheBoardProductsAndTheDashboard() {
        TestLogin.asAdmin();
        signedInOn(OrderBoardView.class);

        assertEquals(List.of("orders", "orders/new", "kitchen", "admin/products", "admin/dashboard"), destinations());
    }

    /** The header's toggle opens the drawer on a phone too, which holds everything the bar does not. */
    @Test
    void theHeaderToggleOpensTheDrawerOnAPhone() {
        TestLogin.asAdmin();
        signedInOn(OrderBoardView.class);
        var layout = find(MainLayout.class).single();

        assertTrue(find(DrawerToggle.class).single().isVisible(), "the toggle is in the header");
        assertTrue(find(Button.class).withAriaLabel("More").all().isEmpty(), "and the bar has no More");
        layout.setDrawerOpened(true);
        assertTrue(layout.isDrawerOpened());
    }

    /**
     * Off a phone there is no bottom bar, and the header keeps its inline
     * controls. A query only finds what is visible, so hidden reads as absent.
     */
    @Test
    void aDesktopHasNoBottomBar() {
        TestLogin.asAdmin();
        Viewport.of(UI.getCurrent()).simulate(1400, 900);
        UI.getCurrent().refreshCurrentRoute(true);
        navigate(OrderBoardView.class);

        assertTrue(find(HorizontalLayout.class).withClassName("bottom-nav").all().isEmpty(),
                "the bottom bar is hidden off a phone");
        assertTrue(find(Button.class).withAriaLabel("Toggle dark mode").single().isVisible());
    }

    /**
     * AppLayout moves the bar to the bottom only with a coarse pointer, up to
     * 800 pixels wide and at least 500 high, and keeps it at the top otherwise.
     * Where it would be at the top it is hidden, and the drawer toggle is back.
     */
    @Test
    void aNarrowWindowWithAMouseHasNoBottomBar() {
        TestLogin.asAdmin();
        Viewport.of(UI.getCurrent()).simulate(360, 800, false);
        UI.getCurrent().refreshCurrentRoute(true);
        navigate(OrderBoardView.class);

        assertTrue(find(HorizontalLayout.class).withClassName("bottom-nav").all().isEmpty());
        assertTrue(find(DrawerToggle.class).single().isVisible());
    }

    /** A phone on its side is under AppLayout's 500 pixel height: no bottom bar. */
    @Test
    void aPhoneOnItsSideHasNoBottomBar() {
        TestLogin.asAdmin();
        Viewport.of(UI.getCurrent()).simulate(800, 360);
        UI.getCurrent().refreshCurrentRoute(true);
        navigate(OrderBoardView.class);

        assertTrue(find(HorizontalLayout.class).withClassName("bottom-nav").all().isEmpty());
        assertTrue(find(DrawerToggle.class).single().isVisible());
    }

    /**
     * The pointer is reported again whenever it changes, as when a desktop
     * browser's device emulation is switched on with the page open: the shell
     * follows it, and not only the stylesheet.
     */
    @Test
    void aPointerThatChangesWithThePageOpenSwitchesTheShell() {
        navigate(StorefrontView.class);
        var viewport = Viewport.of(UI.getCurrent());
        var element = UI.getCurrent().getElement();
        viewport.simulateSize(390, 844);

        firePointer(element, true);
        assertTrue(viewport.phone().peek(), "a finger on a phone sized window is a phone");

        firePointer(element, false);
        assertTrue(!viewport.phone().peek(), "the same window with a mouse is not");
        viewport.stopSimulating();
    }

    private static void firePointer(com.vaadin.flow.dom.Element element, boolean coarse) {
        var data = com.vaadin.flow.internal.JacksonUtils.createObjectNode();
        data.put("event.detail.coarse", coarse);
        element.getNode().getFeature(com.vaadin.flow.internal.nodefeature.ElementListenerMap.class)
                .fireEvent(new com.vaadin.flow.dom.DomEvent(element, Viewport.POINTER_EVENT, data));
    }

    /** A visitor's bar holds everything the drawer has, so on a phone there is no toggle to open it. */
    @Test
    void aVisitorHasNoDrawerToggleOnAPhone() {
        onAPhone();
        UI.getCurrent().refreshCurrentRoute(true);
        navigate(StorefrontView.class);

        assertTrue(find(DrawerToggle.class).all().isEmpty(), "everything is in the bottom bar");
    }

    /** The bottom bar has the cart for a visitor on a phone, so the header does not show it again. */
    @Test
    void aVisitorSeesTheCartOnceOnAPhone() {
        onAPhone();
        UI.getCurrent().refreshCurrentRoute(true);
        navigate(StorefrontView.class);

        var header = find(HorizontalLayout.class).withClassName("app-header").single();
        assertTrue(header.getChildren().filter(Component::isVisible)
                .noneMatch(child -> child.hasClassName("cart-badge")), "no cart in the header");
        assertTrue(destinations().contains("cart"), "it is in the bottom bar");
    }

    /** A dialog fills the screen on a phone through its own size, and gets its width back off one. */
    @Test
    void aDialogFillsThePhoneAndKeepsItsOwnWidthElsewhere() {
        onAPhone();
        UI.getCurrent().refreshCurrentRoute(true);
        navigate(StorefrontView.class);
        var dialog = new Dialog();
        PhoneOverlays.dialog(dialog);
        dialog.setWidth("30rem");
        dialog.open();
        roundTrip();
        runPendingSignalsTasks();

        assertEquals("100%", dialog.getWidth());
        assertEquals("100%", dialog.getHeight());

        Viewport.of(UI.getCurrent()).simulate(1400, 900);
        runPendingSignalsTasks();
        assertEquals("30rem", dialog.getWidth());
        assertEquals(null, dialog.getHeight());
        dialog.close();
    }

    /** MOB-07, signed in. */
    @Test
    void theAppearanceControlsMoveIntoTheUserMenu() {
        TestLogin.asBarista();
        signedInOn(OrderBoardView.class);

        assertAppearanceInUserMenu();
    }

    /** MOB-07, for a visitor: a person icon instead of an avatar, and Log in. */
    @Test
    void aVisitorGetsTheSameMenuWithLogIn() {
        onAPhone();
        UI.getCurrent().refreshCurrentRoute(true);
        navigate(StorefrontView.class);

        var entries = assertAppearanceInUserMenu();
        assertTrue(entries.contains("Log in"), "the way in is in the same menu: " + entries);
    }

    /**
     * Theme, dark mode and language are visible submenus of the user menu,
     * and the header row holds only that menu, after the cart where the bottom
     * bar has none.
     *
     * @return the user menu's entries as a person reads them
     */
    private List<String> assertAppearanceInUserMenu() {
        var header = find(HorizontalLayout.class).withClassName("app-header").single();
        var row = header.getChildren().filter(Component::isVisible).toList();
        assertTrue(row.size() <= 2 && row.stream().limit(row.size() - 1)
                .allMatch(child -> child.hasClassName("cart-badge")),
                "the user menu, after the cart where the bottom bar has none: " + row);
        assertTrue(row.getLast() instanceof MenuBar last && last.hasClassName("user-menu"),
                "the user menu ends the row");

        var menu = (MenuBar) row.getLast();
        var root = menu.getItems().stream().filter(MenuItem::isVisible).toList();
        assertEquals(1, root.size(), "one button, the person");
        var entries = root.getFirst().getSubMenu().getItems().stream()
                .filter(MenuItem::isVisible)
                .map(item -> item.getElement().getTextRecursively())
                .toList();
        assertTrue(entries.containsAll(List.of("Theme", "Dark mode", "Language")),
                "the three submenus are in the user menu: " + entries);
        for (String name : List.of("Theme", "Dark mode", "Language")) {
            var submenu = root.getFirst().getSubMenu().getItems().stream()
                    .filter(item -> name.equals(item.getElement().getTextRecursively()))
                    .findFirst().orElseThrow();
            assertFalse(submenu.getSubMenu().getItems().isEmpty(), name + " is a submenu with choices");
        }
        return entries;
    }

    /** MOB-08. */
    @Test
    void theBoardIsMarkedCurrentForABarista() {
        TestLogin.asBarista();
        signedInOn(OrderBoardView.class);

        var current = bottomBar().getChildren()
                .filter(child -> "page".equals(child.getElement().getAttribute("aria-current")))
                .map(child -> ((RouterLink) child).getHref())
                .toList();
        assertEquals(List.of("orders"), current, "Orders is the current destination, and only it");
    }

    /** The counter order is under the board, and standing on it marks it alone. */
    @Test
    void theNearestDestinationWins() {
        assertTrue(MainLayout.isCurrent("orders/new", "orders/new", List.of("orders", "orders/new")));
        assertFalse(MainLayout.isCurrent("orders", "orders/new", List.of("orders", "orders/new")));
        assertTrue(MainLayout.isCurrent("orders", "orders/ORD-1", List.of("orders", "orders/new")));
    }
}
