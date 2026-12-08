package com.vaadin.bakery.base.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.vaadin.bakery.Application;
import com.vaadin.bakery.TestLogin;
import com.vaadin.bakery.catalogue.ui.StorefrontView;
import com.vaadin.browserless.SpringBrowserlessTest;
import com.vaadin.flow.component.UI;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * The connection indicator speaks the reader's language: feature 19, PWA-04
 * and PWA-05.
 *
 * What reaches the browser is the three texts the binding last sent, which it
 * keeps beside the UI. Whether the client puts them on the indicator, and
 * whether the layer shows them, is {@code OfflineOverlayIT}'s question.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
class ConnectionTextsBrowserlessTest extends SpringBrowserlessTest {

    @AfterEach
    void signOut() {
        TestLogin.out();
    }

    private static ConnectionIndicatorBinding.Texts texts() {
        return ConnectionIndicatorBinding.texts(UI.getCurrent())
                .orElseThrow(() -> new AssertionError("no texts were sent to the browser"));
    }

    /** PWA-04. */
    @Test
    void aSpanishPageGetsTheSpanishTexts() {
        UI.getCurrent().setLocale(Locale.of("es"));
        navigate(StorefrontView.class);

        assertEquals(new ConnectionIndicatorBinding.Texts("Conectado de nuevo",
                "Sin conexión con la panadería. Nada de lo que hagas aquí se guarda hasta que vuelva.",
                "Conexión perdida. Intentando reconectar..."), texts());
    }

    /** PWA-05. */
    @Test
    void switchingToSpanishSendsTheTextsAgain() {
        UI.getCurrent().setLocale(Locale.ENGLISH);
        navigate(StorefrontView.class);
        assertEquals("Connection lost. Trying to reconnect...", texts().reconnecting(), "English first");

        UI.getCurrent().setLocale(Locale.of("es"));

        assertEquals(new ConnectionIndicatorBinding.Texts("Conectado de nuevo",
                "Sin conexión con la panadería. Nada de lo que hagas aquí se guarda hasta que vuelva.",
                "Conexión perdida. Intentando reconectar..."), texts());
    }
}
