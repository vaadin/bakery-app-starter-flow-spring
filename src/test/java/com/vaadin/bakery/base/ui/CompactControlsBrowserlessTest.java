package com.vaadin.bakery.base.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.Application;
import com.vaadin.bakery.TestLogin;
import com.vaadin.bakery.billing.ui.InvoiceListView;
import com.vaadin.bakery.catalogue.ui.StorefrontView;
import com.vaadin.bakery.ordering.ui.CheckoutContactView;
import com.vaadin.browserless.SpringBrowserlessTest;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.select.Select;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;

/**
 * Forms and toolbars that take no more room than they need, feature 19, AC4:
 * MOB-23 to MOB-26. What they look like in a browser, the 44 pixels and the
 * selects as wide as their items, is {@code MobileReflowIT}'s.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
@WithMockUser(username = "admin@bakery.test", roles = { "ADMIN" })
class CompactControlsBrowserlessTest extends SpringBrowserlessTest {

    @BeforeEach
    void signIn() {
        TestLogin.asAdmin();
    }

    @AfterEach
    void signOut() {
        TestLogin.out();
    }

    private static void narrow() {
        Viewport.of(UI.getCurrent()).simulate(360, 800);
    }

    private static void wide() {
        Viewport.of(UI.getCurrent()).simulate(1400, 900, false);
    }

    /** MOB-23. A form without steps chooses its own columns, labels beside the fields only when wide. */
    @Test
    void aFormWithoutStepsIsAutoResponsiveWithLabelsAsideOnlyWhenWide() {
        wide();
        navigate(CheckoutContactView.class);
        var form = find(FormLayout.class).single();
        assertTrue(form.getElement().getProperty("autoResponsive", false), "auto responsive");
        assertEquals(Forms.COLUMN_WIDTH, form.getColumnWidth());
        assertTrue(form.isExpandFields(), "each field fills its column");
        assertTrue(form.isLabelsAside(), "labels aside where the form has room");

        narrow();
        assertFalse(form.isLabelsAside(), "labels above on a narrow screen");

        wide();
        assertTrue(form.isLabelsAside(), "and beside again");
    }

    /** MOB-24. A toolbar button is an icon with its words as tooltip and name on a narrow screen, and shows them when wide. */
    @Test
    void aToolbarButtonIsAnIconOnANarrowScreen() {
        wide();
        navigate(InvoiceListView.class);
        var export = find(Button.class).all().stream()
                .filter(button -> "Export as CSV".equals(button.getAriaLabel().orElse(null)))
                .findFirst().orElseThrow();
        assertEquals("Export as CSV", export.getText(), "the words on a desktop");
        assertNotNull(export.getIcon(), "and the icon");

        narrow();
        assertEquals("", export.getText(), "no words on a narrow screen");
        assertEquals("Export as CSV", export.getAriaLabel().orElse(null), "but the accessible name");
        assertEquals("Export as CSV", export.getTooltip().getText(), "and the tooltip");
    }

    /** MOB-25. A toolbar select has an icon and no label, its label is its name, and its width is its items'. */
    @Test
    void aToolbarSelectHasAnIconInsteadOfALabelAndItsItemsWidth() {
        wide();
        navigate(InvoiceListView.class);
        Select<?> status = find(Select.class).single();
        assertNull(status.getLabel(), "no label to make it wider than its items");
        assertNotNull(status.getPrefixComponent(), "an icon in its place");
        assertEquals("Status", status.getAriaLabel().orElse(null));
        // "Every status" is the longest thing it can show: twelve characters.
        assertTrue(status.getWidth().startsWith("calc(12 * " + Toolbars.CHARACTER), "as wide as its longest item: " + status.getWidth());
        assertEquals("100%", status.getMaxWidth());
    }

    /**
     * MOB-26. The storefront's filters: the form with its labels on a wide
     * screen, a row of fields with icons and no labels on a narrow one, the
     * same fields either way.
     */
    @Test
    void theStorefrontFiltersLoseTheirLabelsOnANarrowScreen() {
        wide();
        navigate(StorefrontView.class);
        var bar = find(FormLayout.class).single();
        assertTrue(bar.isVisible());
        assertEquals(4, bar.getChildren().count(), "four labelled filters");
        assertEquals(3, bar.getResponsiveSteps().size(), "the steps it always had");

        narrow();
        assertFalse(bar.isVisible(), "the form gives way");
        assertEquals(0, bar.getChildren().count());
        Select<?> sort = find(Select.class).all().stream()
                .filter(select -> "Sort by".equals(select.getAriaLabel().orElse(null)))
                .findFirst().orElseThrow();
        assertTrue(sort.getParent().orElseThrow().getClassNames().contains("storefront-view__filters-compact"),
                "the fields are in the narrow row");
        assertNotNull(sort.getPrefixComponent());

        wide();
        assertTrue(bar.isVisible());
        assertEquals(4, bar.getChildren().count(), "back in the form");
    }
}
