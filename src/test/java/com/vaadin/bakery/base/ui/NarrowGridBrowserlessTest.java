package com.vaadin.bakery.base.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.Application;
import com.vaadin.bakery.TestLogin;
import com.vaadin.bakery.billing.ui.InvoiceListView;
import com.vaadin.bakery.catalogue.ui.ProductAdminView;
import com.vaadin.bakery.ordering.ui.ClosureAdminView;
import com.vaadin.bakery.ordering.ui.LocationAdminView;
import com.vaadin.bakery.people.ui.UserAdminView;
import com.vaadin.browserless.SpringBrowserlessTest;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Div;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;

/**
 * The admin grids on a narrow screen, feature 19, AC3: two or three columns
 * stay, the rest move into the row's details, and the product grid, the one
 * edited in place, says that editing many rows is for a desktop.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
@WithMockUser(username = "admin@bakery.test", roles = { "ADMIN" })
class NarrowGridBrowserlessTest extends SpringBrowserlessTest {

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

    private Grid<?> gridOf(Class<? extends Component> view) {
        navigate(view);
        return find(Grid.class).single();
    }

    private static long visibleColumns(Grid<?> grid) {
        return grid.getColumns().stream().filter(Grid.Column::isVisible).count();
    }

    private void assertCollapses(Class<? extends Component> view, int narrowColumns) {
        wide();
        var grid = gridOf(view);
        var all = visibleColumns(grid);
        assertFalse(grid.isDetailsVisibleOnClick(), view.getSimpleName() + ": no details on a desktop");

        narrow();
        assertEquals(narrowColumns, visibleColumns(grid), view.getSimpleName() + " keeps " + narrowColumns);
        assertTrue(grid.isDetailsVisibleOnClick(), view.getSimpleName() + ": a tap opens the rest");

        wide();
        assertEquals(all, visibleColumns(grid), view.getSimpleName() + ": every column is back");
        assertFalse(grid.isDetailsVisibleOnClick());
    }

    @Test
    void productsKeepTheActionsAndTheName() {
        assertCollapses(ProductAdminView.class, 2);
    }

    @Test
    void staffKeepTheEmailAndTheEditButton() {
        assertCollapses(UserAdminView.class, 2);
    }

    @Test
    void locationsKeepTheNameAndTheEditButton() {
        assertCollapses(LocationAdminView.class, 2);
    }

    @Test
    void closuresKeepTheDateAndTheEditButton() {
        assertCollapses(ClosureAdminView.class, 2);
    }

    @Test
    void invoicesKeepTheNumberTheStatusAndTheActions() {
        assertCollapses(InvoiceListView.class, 3);
    }

    @Test
    void theProductGridSaysBulkEditingIsForADesktop() {
        narrow();
        navigate(ProductAdminView.class);
        // A query finds visible components only, so the notice is found while
        // it shows and kept to check that it goes.
        var notice = find(Div.class).withClassName("desktop-notice").single();
        assertEquals(UI.getCurrent().getTranslation("admin.desktopOnly"), notice.getElement().getTextRecursively());

        wide();

        assertFalse(notice.isVisible(), "nothing to say on a desktop");
    }
}
