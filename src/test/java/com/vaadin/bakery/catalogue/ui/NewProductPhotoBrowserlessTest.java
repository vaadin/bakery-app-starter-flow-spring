package com.vaadin.bakery.catalogue.ui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.Application;
import com.vaadin.bakery.TestLogin;
import com.vaadin.bakery.catalogue.CatalogueService;
import com.vaadin.bakery.catalogue.Product;
import com.vaadin.bakery.catalogue.ProductRepository;
import com.vaadin.browserless.SpringBrowserlessTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * ADM-03. A photo chosen for a product that is not saved yet.
 *
 * The upload stored the image straight away, against a product with no row,
 * and Hibernate refused it with a transient instance error that reached the
 * administrator as an internal error. The photo now waits in the editor and is
 * stored with the product when it is saved.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
class NewProductPhotoBrowserlessTest extends SpringBrowserlessTest {

    @Autowired
    private CatalogueService catalogue;

    @Autowired
    private ProductRepository products;

    @BeforeEach
    void signIn() {
        TestLogin.asAdmin();
    }

    private static byte[] png(int size) {
        var data = new byte[Math.max(size, 12)];
        data[0] = (byte) 0x89;
        data[1] = 'P';
        data[2] = 'N';
        data[3] = 'G';
        return data;
    }

    @Test
    void aPhotoForAnUnsavedProductIsStoredWithIt() {
        navigate(ProductAdminView.class);
        var editor = find(ProductAdminView.class).single().editor();
        var product = new Product();
        product.setName("Fig and walnut loaf");
        product.setCategory(catalogue.categories().getFirst());
        product.setPriceCents(520);
        editor.editProduct(product);

        editor.receivePhoto("fig.png", "image/png", png(1024));

        assertTrue(editor.photoSource().startsWith("data:image/png;base64,"),
                "the editor shows the photo it is holding: " + editor.photoSource());

        editor.saveIfValid();

        var saved = products.findBySlug("fig-and-walnut-loaf").orElseThrow();
        assertTrue(catalogue.image(saved).isPresent(), "and the photo was stored with the product");
    }
}
