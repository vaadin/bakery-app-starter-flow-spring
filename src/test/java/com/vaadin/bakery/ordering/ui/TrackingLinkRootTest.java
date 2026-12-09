package com.vaadin.bakery.ordering.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.URI;
import java.net.URL;
import org.junit.jupiter.api.Test;

/**
 * The tracking link is rebuilt from the browser's URL, so a prefix a proxy
 * strips before the server sees the request stays in the link.
 */
class TrackingLinkRootTest {

    private static URL url(String spec) throws Exception {
        return URI.create(spec).toURL();
    }

    @Test
    void keepsAProxyPrefix() throws Exception {
        assertEquals("https://v-herd.eu/bakery-pwa/",
                CheckoutDoneView.applicationRoot(url("https://v-herd.eu/bakery-pwa/checkout/done"), "checkout/done"));
    }

    @Test
    void worksAtTheHostRoot() throws Exception {
        assertEquals("http://localhost:8080/",
                CheckoutDoneView.applicationRoot(url("http://localhost:8080/checkout/done?x=1"), "checkout/done"));
    }

    @Test
    void fallsBackToTheLastSegmentWhenTheRouteIsNotInThePath() throws Exception {
        assertEquals("https://v-herd.eu/bakery-pwa/",
                CheckoutDoneView.applicationRoot(url("https://v-herd.eu/bakery-pwa/elsewhere"), "checkout/done"));
    }
}
