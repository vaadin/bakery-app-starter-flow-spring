package com.vaadin.bakery.catalogue.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.Application;
import com.vaadin.bakery.TestLogin;
import com.vaadin.bakery.catalogue.Product;
import com.vaadin.bakery.catalogue.ProductRepository;
import com.vaadin.browserless.SpringBrowserlessTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/**
 * ADM-04. Two changes to the same row, one after the other.
 *
 * The row kept the product as it was loaded, and saving it bumped the version
 * in the database and not in the row. The second change on that row, a switch
 * flipped back or a stock typed after a price, was refused as a concurrent edit
 * nobody had made, and reached the administrator as an internal error.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ProductRowEditsBrowserlessTest extends SpringBrowserlessTest {

    @Autowired
    private ProductRepository products;

    @BeforeEach
    void signIn() {
        TestLogin.asAdmin();
    }

    /** The row as the grid holds it right now, which is what the next click acts on. */
    private Product row(ProductAdminView view, String slug) {
        return view.grid().getGenericDataView().getItems()
                .filter(product -> slug.equals(product.getSlug()))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void aSwitchCanBeFlippedAndFlippedBack() {
        var view = navigate(ProductAdminView.class);

        view.toggleAvailable(row(view, "ciabatta"), false);
        view.toggleAvailable(row(view, "ciabatta"), true);

        assertTrue(products.findBySlug("ciabatta").orElseThrow().isAvailable(), "back on sale");
    }

    @Test
    void thePriceAndThenTheStockOfOneRowAreBothKept() {
        var view = navigate(ProductAdminView.class);

        view.updatePrice(row(view, "focaccia"), "4,95");
        view.updateStock(row(view, "focaccia"), "7");

        var saved = products.findBySlug("focaccia").orElseThrow();
        assertEquals(495, saved.getPriceCents());
        assertEquals(7, saved.getStockToday());
    }
}
