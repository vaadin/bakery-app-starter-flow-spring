package com.vaadin.bakery.base;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.BrowserIT;
import com.vaadin.testbench.BrowserTest;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WrapsDriver;
import org.openqa.selenium.chromium.ChromiumDriver;

/**
 * The bakery installs as an application: feature 19, PWA-01 to PWA-03.
 *
 * The manifest is there in every mode, so PWA-01 runs in every browser run.
 * The service worker is not: Flow registers it only in production mode, and
 * {@code ./mvnw verify -Pit} starts the application in development mode. So
 * PWA-02 and PWA-03 are skipped, saying why, unless the run asks for
 * production, which starts the same application from the production bundle
 * the ordinary build already makes:
 *
 * <pre>
 * ./mvnw verify -Pit -Dit.production=true -Dit.test=PwaInstallIT \
 *     -Dtest=NoSuchTest -Dsurefire.failIfNoSpecifiedTests=false
 * </pre>
 */
class PwaInstallIT extends BrowserIT {

    private static final boolean PRODUCTION = Boolean.getBoolean("it.production");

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

    private static void needsProduction() {
        Assumptions.assumeTrue(PRODUCTION, "The service worker exists only in production mode."
                + " Run with -Dit.production=true, see the class comment.");
    }

    /** PWA-01. */
    @BrowserTest
    @SuppressWarnings("unchecked")
    void theManifestIsLinkedAndDescribesAnInstallableApp() {
        open("/");
        var manifest = (Map<String, Object>) ((org.openqa.selenium.JavascriptExecutor) getDriver())
                .executeAsyncScript("var done = arguments[arguments.length - 1];"
                        + " var link = document.querySelector('link[rel=manifest]');"
                        + " if (!link) { done(null); return; }"
                        + " fetch(link.href).then(r => r.json()).then(done, () => done(null));");

        Assertions.assertNotNull(manifest, "a manifest is linked and parses, at " + whereAmI());
        Assertions.assertEquals("Bakery", manifest.get("name"));
        Assertions.assertEquals("Bakery", manifest.get("short_name"));
        assertTrue(manifest.get("description") instanceof String text && !text.isBlank(), "it has a description");
        Assertions.assertEquals("standalone", manifest.get("display"));
        Assertions.assertEquals("#b4541f", manifest.get("theme_color"));
        var sizes = ((List<Map<String, Object>>) manifest.get("icons")).stream()
                .map(icon -> icon.get("sizes")).toList();
        assertTrue(sizes.contains("192x192"), "a 192 pixel icon, among " + sizes);
        assertTrue(sizes.contains("512x512"), "a 512 pixel icon, among " + sizes);
        // AC7: nothing locks the orientation, and the viewport leaves zoom to the reader.
        Assertions.assertNull(manifest.get("orientation"), "the manifest locks no orientation");
        var viewport = (String) script("return document.querySelector('meta[name=viewport]').content;");
        assertTrue(!viewport.contains("maximum-scale") && !viewport.contains("user-scalable"),
                "the viewport does not limit zoom: " + viewport);
    }

    /** PWA-02. */
    @BrowserTest
    void theServiceWorkerPrecachesTheOfflinePage() {
        needsProduction();
        open("/");
        var cached = (String) ((org.openqa.selenium.JavascriptExecutor) getDriver())
                .executeAsyncScript("var done = arguments[arguments.length - 1];"
                        + " navigator.serviceWorker.ready"
                        + "  .then(() => caches.keys())"
                        + "  .then(names => Promise.all(names.map(n => caches.open(n).then(c => c.keys()))))"
                        + "  .then(lists => done(lists.flat().map(r => r.url).join('\\n')), e => done('error ' + e));");

        assertTrue(cached.contains("/offline.html"), "offline.html is precached, in:\n" + cached);
        assertTrue(cached.contains("/images/products/sourdough-loaf.webp"), "its image is precached");
        assertTrue(cached.contains("/icons/icon.png"), "the icon is precached");
    }

    /** PWA-03. */
    @BrowserTest
    void withTheNetworkOffTheOfflinePageRendersInTheBrowsersLanguage() {
        needsProduction();
        open("/");
        waitUntil("return !!navigator.serviceWorker.controller;");

        network(false);
        getDriver().get(url("/orders"));
        waitUntil("return document.title.indexOf('no connection') > 0;");
        var english = (String) script("return document.body.innerText;");
        assertTrue(english.contains("No connection") && !english.contains("Sin conexión"),
                "the English page and only that, at " + whereAmI());
        Assertions.assertEquals(Boolean.TRUE, script("var i = document.querySelector('img');"
                + " return !!i && i.complete && i.naturalWidth > 0;"), "and its photo, from the cache");

        // A Spanish reader: navigator.language follows the accept language.
        chrome().executeCdpCommand("Network.setUserAgentOverride", Map.of(
                "userAgent", (String) script("return navigator.userAgent;"), "acceptLanguage", "es-ES"));
        getDriver().get(url("/orders"));
        waitUntil("return document.title.indexOf('sin conexión') > 0;");
        var spanish = (String) script("return document.body.innerText;");
        assertTrue(spanish.contains("Sin conexión") && !spanish.contains("No connection"),
                "the Spanish page and only that, at " + whereAmI());
    }
}
