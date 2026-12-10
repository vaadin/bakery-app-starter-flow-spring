package com.vaadin.bakery.ordering.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * The tracking link is rebuilt from the document's base URL, which Flow pins to
 * the application's root, so a prefix a proxy strips before the server sees the
 * request stays in the link.
 */
class TrackingLinkRootTest {

    @Test
    void keepsAProxyPrefix() {
        assertEquals("https://v-herd.eu/bakery-pwa/", CheckoutDoneView.applicationRoot("https://v-herd.eu/bakery-pwa/"));
    }

    @Test
    void worksAtTheHostRoot() {
        assertEquals("http://localhost:8080/", CheckoutDoneView.applicationRoot("http://localhost:8080/"));
    }

    @Test
    void dropsQueryAndFragment() {
        assertEquals("http://localhost:8080/", CheckoutDoneView.applicationRoot("http://localhost:8080/?x=1#top"));
    }

    @Test
    void keepsOnlyTheDirectoryOfABaseThatNamesAFile() {
        assertEquals("http://localhost:8080/app/", CheckoutDoneView.applicationRoot("http://localhost:8080/app/index.html"));
    }
}
