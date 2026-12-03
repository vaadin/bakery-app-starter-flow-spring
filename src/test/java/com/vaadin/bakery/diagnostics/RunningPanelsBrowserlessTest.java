package com.vaadin.bakery.diagnostics;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.Application;
import com.vaadin.bakery.TestLogin;
import com.vaadin.browserless.SpringBrowserlessTest;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Table;
import com.vaadin.flow.router.RouteConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;

/**
 * POL-04. What is running is the first thing to read when a demo behaves
 * strangely, so it has to be right. It used to be a page of its own at
 * {@code /about}; it is the first three panels of the diagnostics page now.
 * It is also the one Kotlin file in the repository, which this test
 * incidentally proves compiles and runs inside the same application.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
@WithMockUser(username = "admin@bakery.test", roles = { "ADMIN" })
class RunningPanelsBrowserlessTest extends SpringBrowserlessTest {

    @BeforeEach
    void signIn() {
        // After the browserless environment is up, see TestLogin for why.
        TestLogin.asAdmin();
    }

    @Test
    void thePlatformTheFlagsAndTheCapabilitiesComeFirst() {
        navigate(DiagnosticsView.class);

        var titles = find(H3.class).all().stream().map(H3::getText).toList();
        assertEquals("Platform", titles.get(0), titles.toString());
        assertEquals("Feature flags this application depends on", titles.get(1), titles.toString());
        assertEquals("What this machine can do", titles.get(2), titles.toString());
    }

    @Test
    void theFlagTableCoversEveryFlagWeDependOnAndTakesTwoColumns() {
        navigate(DiagnosticsView.class);

        var flags = find(Table.class).withClassName("diagnostics__flags").single();
        var text = flags.getElement().getTextRecursively();
        assertTrue(text.contains("copilotExperimentalFeatures"), text);
        var panel = (Div) flags.getParent().orElseThrow();
        assertTrue(panel.hasClassName("diagnostics__panel--wide"), "the flags panel spans two columns");
    }

    @Test
    void itNamesTheAssistantThatIsActuallyRunning() {
        navigate(DiagnosticsView.class);

        // With no key there is no provider, and the panel says off rather than
        // naming a stand in. That is the whole point of the row: somebody
        // opening this page during a demo needs to know which it is.
        var text = find(Div.class).withClassName("diagnostics__capabilities").single()
                .getElement().getTextRecursively();
        assertTrue(text.contains("off") || text.contains("SpringAI"),
                "the panel says which provider is answering, got: " + text);
    }

    @Test
    void theAboutPageIsGone() {
        assertFalse(RouteConfiguration.forApplicationScope().isPathAvailable("about"),
                "what is running is for staff, on the diagnostics page");
    }
}
