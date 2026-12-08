package com.vaadin.bakery.base.ui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.BrowserIT;
import org.junit.jupiter.api.Assertions;
import com.vaadin.testbench.BrowserTest;
import org.openqa.selenium.Dimension;

/**
 * Back closes the topmost overlay, in a real browser: feature 19, MOB-18 to
 * MOB-20.
 *
 * The browserless tier proves what the server does with a back. This proves
 * what only a browser can: that the entry an overlay pushed is really there,
 * that the router does not take the back over it as a navigation, and above
 * all that the page is not reloaded. React Router answers a back between two
 * entries with the same index by reloading, which is the trap the client half
 * is built around, so each test marks the window and checks the mark survived.
 */
class BackClosesOverlayIT extends BrowserIT {

    private void markTheWindow() {
        script("window.__backIt = 'still here';");
    }

    private void assertNotReloaded() {
        Assertions.assertEquals("still here", script("return window.__backIt || 'reloaded';"),
                "the page was not reloaded, at " + whereAmI());
    }

    private String path() {
        return (String) script("return location.pathname;");
    }

    private void back() {
        getDriver().navigate().back();
    }

    /** MOB-18. */
    @BrowserTest
    void backClosesADialogAndTheUrlStays() {
        signIn("admin@bakery.test", "admin");
        open("/admin/products");
        waitUntil("return [...document.querySelectorAll('vaadin-button')].some(b => b.querySelector('vaadin-icon')"
                + " && b.querySelector('vaadin-icon').icon === 'vaadin:edit');");
        markTheWindow();

        script("[...document.querySelectorAll('vaadin-button')].find(b => b.querySelector('vaadin-icon')"
                + " && b.querySelector('vaadin-icon').icon === 'vaadin:edit').click();");
        waitUntil("return !!document.querySelector('vaadin-dialog[opened]')"
                + " && window.Vaadin.bakeryBack.depth() === 1;");
        var length = (Long) script("return history.length;");

        back();

        waitUntil("return !document.querySelector('vaadin-dialog[opened]');");
        Assertions.assertEquals("/admin/products", path(), "the URL did not change");
        assertNotReloaded();
        // Opening it again reuses the entry back left as a forward one, so the
        // history does not grow with every dialog.
        script("[...document.querySelectorAll('vaadin-button')].find(b => b.querySelector('vaadin-icon')"
                + " && b.querySelector('vaadin-icon').icon === 'vaadin:edit').click();");
        waitUntil("return !!document.querySelector('vaadin-dialog[opened]')"
                + " && window.Vaadin.bakeryBack.depth() === 1;");
        Assertions.assertEquals(length, script("return history.length;"), "and the entries did not pile up");
    }

    /** MOB-19. */
    @BrowserTest
    void oneBackFromTheThirdDetailLandsOnTheBoard() {
        signIn("barista@bakery.test", "barista");
        open("/orders");
        waitUntil("return document.querySelectorAll('vaadin-button.order-board__edit').length >= 3;");
        markTheWindow();

        for (int row = 0; row < 3; row++) {
            var before = path();
            // A detail opened from another: the board is inert behind an open
            // panel, so the click is the server's own handler, not a pointer.
            script("document.querySelectorAll('vaadin-button.order-board__edit')[" + row + "].click();");
            patiently(before);
        }
        assertTrue(path().startsWith("/orders/"), "the third order is open, at " + whereAmI());

        back();

        waitUntil("return location.pathname === '/orders'"
                + " && !document.querySelector('vaadin-master-detail-layout[has-detail]');");
        assertNotReloaded();
    }

    /** MOB-20. */
    @BrowserTest
    void backClosesTheDrawerOnAPhoneAndTheViewStays() {
        signIn("barista@bakery.test", "barista");
        touchScreen();
        getDriver().manage().window().setSize(new Dimension(390, 844));
        open("/orders");
        waitUntil("return !!document.querySelector('.bottom-nav vaadin-button[aria-label]')"
                + " && !!window.Vaadin.bakeryBack;");
        markTheWindow();

        script("document.querySelector('.bottom-nav vaadin-button:last-child').click();");
        waitUntil("return document.querySelector('vaadin-app-layout').drawerOpened"
                + " && window.Vaadin.bakeryBack.depth() === 1;");

        back();

        waitUntil("return !document.querySelector('vaadin-app-layout').drawerOpened"
                + " && window.Vaadin.bakeryBack.depth() === 0;");
        Assertions.assertEquals("/orders", path(), "the view did not change");
        assertNotReloaded();
    }

    /** Until the address moves on from where it was. */
    private void patiently(String from) {
        waitUntil("return location.pathname !== '" + from + "' && location.pathname.startsWith('/orders/');");
    }
}
