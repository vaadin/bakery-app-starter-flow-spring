package com.vaadin.bakery.base.ui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.BrowserIT;
import com.vaadin.testbench.BrowserTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.openqa.selenium.Keys;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WrapsDriver;
import org.openqa.selenium.chromium.ChromiumDriver;
import org.openqa.selenium.interactions.Actions;

/**
 * The page is blocked while the connection is lost: feature 19, PWA-06 to
 * PWA-08.
 *
 * The network goes away through the DevTools protocol, which is what the
 * browser's own offline switch does: requests fail and the window gets its
 * {@code offline} event, which Flow's client answers by giving the connection
 * up. That this happens is part of what is tested, since the layer listens to
 * Flow's connection state and nothing else.
 *
 * The button is the storefront's Add, because what it does is visible
 * afterwards: the cart badge counts. A click that reached it while the
 * connection was lost would be queued and sent on reconnect, so the count is
 * read after the connection is back, not while it is gone.
 */
class OfflineOverlayIT extends BrowserIT {

    private static final String ADD = "vaadin-button.product-card__add";
    private static final String SHOWN = "return !!window.Vaadin.bakeryConnection"
            + " && window.Vaadin.bakeryConnection.shown();";

    private ChromiumDriver chrome() {
        WebDriver driver = getDriver();
        while (driver instanceof WrapsDriver wrapper) {
            driver = wrapper.getWrappedDriver();
        }
        return (ChromiumDriver) driver;
    }

    private void network(boolean online) {
        chrome().executeCdpCommand("Network.enable", Map.of());
        chrome().executeCdpCommand("Network.emulateNetworkConditions", Map.of("offline", !online,
                "latency", 0, "downloadThroughput", -1, "uploadThroughput", -1));
    }

    @AfterEach
    void backOnline() {
        network(true);
    }

    private long inCart() {
        var number = script("var b = document.querySelector('a.cart-badge vaadin-badge');"
                + " return b && b.number ? b.number : 0;");
        return ((Number) number).longValue();
    }

    /**
     * The shop, settled, with what the cart holds. The browser may be the one
     * the previous test used, with its session and its cart, and the badge is
     * drawn a moment after the cards: the count is read once it stops moving.
     */
    private long openTheShop() {
        open("/shop");
        waitUntil("return document.querySelectorAll('" + ADD + "').length > 0"
                + " && !!window.Vaadin.bakeryConnection"
                + " && window.Vaadin.connectionState.state === 'connected';");
        return settled(this::inCart);
    }

    private void goOffline() {
        network(false);
        waitUntil(SHOWN);
    }

    /** Back online, the layer gone and the server answering again. */
    private void goOnline() {
        network(true);
        waitUntil("return !window.Vaadin.bakeryConnection.shown()"
                + " && window.Vaadin.connectionState.state === 'connected';");
    }

    /** The centre of the first Add button, in the window. */
    @SuppressWarnings("unchecked")
    private List<Number> centreOfAdd() {
        return (List<Number>) script("var r = document.querySelector('" + ADD + "').getBoundingClientRect();"
                + " return [Math.round(r.x + r.width / 2), Math.round(r.y + r.height / 2)];");
    }

    private void clickAt(List<Number> point) {
        // A pointer at a place, not a click on an element: Selenium refuses to
        // click an element something else covers, and covering it is the point.
        new Actions(getDriver()).moveToLocation(point.get(0).intValue(), point.get(1).intValue()).click()
                .perform();
    }

    /** PWA-06. */
    @BrowserTest
    void theLayerTakesAClickWhileTheNetworkIsOff() {
        var before = openTheShop();
        var add = centreOfAdd();

        goOffline();

        Assertions.assertEquals("connection-lost", script("return window.Vaadin.connectionState.state;"),
                "Flow gave the connection up on the browser's offline event");
        Assertions.assertEquals("DIALOG", script("return document.elementFromPoint(" + add.get(0) + ", "
                + add.get(1) + ").tagName;"), "the layer is what is under the pointer, at " + whereAmI());
        assertTrue(((String) script("return document.querySelector('.connection-scrim__text').textContent;"))
                .startsWith("No connection"), "the layer says why");
        clickAt(add);

        goOnline();
        Assertions.assertEquals(before, inCart(), "the click never reached the button");
    }

    /** PWA-07. */
    @BrowserTest
    void theLayerGoesAndTheButtonWorksAgain() {
        var before = openTheShop();
        goOffline();

        goOnline();
        clickAt(centreOfAdd());

        waitUntil("var b = document.querySelector('a.cart-badge vaadin-badge');"
                + " return !!b && b.number === " + (before + 1) + ";");
        Assertions.assertEquals(Boolean.FALSE, script("return document.body.hasAttribute('inert');"),
                "nothing is left inert");
    }

    /** PWA-08. */
    @BrowserTest
    void tabAndEnterDoNothingWhileTheLayerShows() {
        var before = openTheShop();
        script("document.querySelector('" + ADD + "').focus();");
        goOffline();

        new Actions(getDriver()).sendKeys(Keys.TAB).sendKeys(Keys.ENTER).sendKeys(Keys.SPACE).perform();

        Assertions.assertEquals(Boolean.TRUE, script("var a = document.activeElement;"
                + " return !a || a === document.body || !!a.closest('dialog.connection-scrim');"),
                "focus stayed out of the page, at " + script("var a = document.activeElement;"
                        + " return a ? a.tagName + '.' + a.className : 'nothing';"));

        goOnline();
        Assertions.assertEquals(before, inCart(), "Enter and Space never reached the button");
    }

    /**
     * PWA-06 over an open dialog, the edge case of the same name: the layer is
     * above it, and typing into its field goes nowhere. A modal Vaadin dialog
     * turns pointer events off on the body, which the layer lives in, so this
     * is also what keeps that from letting a click through.
     */
    @BrowserTest
    void theLayerCoversAnOpenDialogToo() {
        signIn("admin@bakery.test", "admin");
        open("/admin/products");
        waitUntil("return [...document.querySelectorAll('vaadin-button')].some(b => b.querySelector('vaadin-icon')"
                + " && b.querySelector('vaadin-icon').icon === 'vaadin:edit');");
        script("[...document.querySelectorAll('vaadin-button')].find(b => b.querySelector('vaadin-icon')"
                + " && b.querySelector('vaadin-icon').icon === 'vaadin:edit').click();");
        var field = "[...document.querySelectorAll('vaadin-text-field')].find(t => t.closest('vaadin-dialog[opened]')"
                + " && t.getBoundingClientRect().width > 0)";
        waitUntil("return !!" + field + " && window.Vaadin.connectionState.state === 'connected';");
        var name = (String) script("return " + field + ".value;");
        @SuppressWarnings("unchecked")
        var point = (List<Number>) script("var r = " + field + ".getBoundingClientRect();"
                + " return [Math.round(r.x + r.width / 2), Math.round(r.y + r.height / 2)];");

        goOffline();

        Assertions.assertEquals("DIALOG", script("return document.elementFromPoint(" + point.get(0) + ", "
                + point.get(1) + ").tagName;"), "the layer is above the dialog, at " + whereAmI());
        clickAt(point);
        new Actions(getDriver()).sendKeys("xyz").perform();

        // Typing is answered in the browser, so it is read while the network
        // is still off: had a key reached the field, its value would show it.
        Assertions.assertEquals(name, script("return " + field + ".value;"), "nothing was typed into the dialog");
        goOnline();
    }

    /**
     * The edge case of a short drop: the network goes and comes back as soon
     * as Flow has noticed, well inside the delay, and the layer is never
     * created, let alone shown. It is created on its first showing, so its
     * absence afterwards is the proof that it never appeared.
     */
    @BrowserTest
    void aBlipShorterThanTheDelayShowsNothing() {
        openTheShop();

        network(false);
        waitUntil("return window.Vaadin.connectionState.state !== 'connected';");
        network(true);
        waitUntil("return window.Vaadin.connectionState.state === 'connected';");

        Assertions.assertEquals(Boolean.FALSE, script("return !!document.querySelector('dialog.connection-scrim');"),
                "the layer never appeared");
    }
}
