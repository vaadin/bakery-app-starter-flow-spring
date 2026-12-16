package com.vaadin.bakery.base.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.Application;
import com.vaadin.bakery.TestLogin;
import com.vaadin.bakery.catalogue.ui.StorefrontView;
import com.vaadin.browserless.SpringBrowserlessTest;
import com.vaadin.flow.component.sidenav.SideNav;
import com.vaadin.flow.component.sidenav.SideNavItem;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * The navigation, built from the 25.4 route tree.
 *
 * The groups are what a person sees, so they are what is asserted: each parent
 * and the paths under it, in order.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
class NavigationTreeBrowserlessTest extends SpringBrowserlessTest {

    private Map<String, List<String>> groups() {
        var nav = find(SideNav.class).single();
        return nav.getItems().stream().collect(Collectors.toMap(
                group -> group.getPath() == null ? group.getLabel() : group.getPath(),
                group -> group.getItems().stream().map(SideNavItem::getPath).toList(),
                (a, b) -> a, java.util.LinkedHashMap::new));
    }

    /** ADOPT-01. The Shop group is the storefront and the two entries that name it as their parent. */
    @Test
    void theShopGroupIsTheStorefrontAndItsChildren() {
        TestLogin.out();
        navigate(StorefrontView.class);

        assertEquals(Map.of("shop", List.of("hours")), groups());
    }

    /**
     * ADOPT-02, in the fast tier. Signed in from the test body, the layout the
     * first navigation built is still the anonymous one, and navigating inside
     * it reuses that instance, so the route is refreshed with its whole chain
     * first: then the layout is built again, for the baker. This used to be recorded as a
     * browserless bug, and it was ours; see specs/issues/README.md.
     */
    @Test
    void aBakerSeesTheOperationsEntriesSideBySide() {
        TestLogin.asBaker();
        // Rebuilt with its layout, rather than through the login view, which
        // now sends a signed in person on to their landing page.
        com.vaadin.flow.component.UI.getCurrent().refreshCurrentRoute(true);
        navigate(StorefrontView.class);

        var groups = groups();
        assertEquals(List.of("hours"), groups.get("shop"));
        assertEquals(List.of("orders", "kitchen"), groups.values().stream()
                .filter(paths -> paths.contains("orders")).findFirst().orElseThrow(),
                "the board and the kitchen side by side, as before: " + groups);
    }

    /** Back to the login page while signed in lands where the role starts, not on the form. */
    @Test
    void aSignedInPersonIsSentFromTheLoginPageToTheirLanding() {
        TestLogin.asBarista();
        navigate(StorefrontView.class);

        com.vaadin.flow.component.UI.getCurrent().navigate("login");

        assertEquals("orders",
                com.vaadin.flow.component.UI.getCurrent().getInternals().getActiveViewLocation().getPath());
        assertTrue(find(LoginView.class).all().isEmpty(), "and no login form");
    }
}
