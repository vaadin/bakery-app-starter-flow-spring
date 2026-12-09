package com.vaadin.bakery.base.ui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.BrowserIT;
import com.vaadin.testbench.BrowserTest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WrapsDriver;
import org.openqa.selenium.chromium.ChromiumDriver;

/**
 * Nothing spills sideways, in a real browser: feature 19, MOB-12 to MOB-17,
 * MOB-29 and MOB-30.
 *
 * A width is the device metrics override of the DevTools protocol rather than
 * a window size: a headless window has a minimum width above 320, and the
 * override is what the page reads as {@code innerWidth}, which is what the
 * application's {@code Viewport} and every media and container query answer to.
 *
 * The page itself never scrolls in this application: {@code AppLayout} scrolls
 * its content inside its own area, so {@code scrollingElement.scrollWidth} is
 * the window's width whatever the view does. That check is kept, because it is
 * what WCAG 1.4.10 names, and a second one does the real work: no element of
 * the page reaches past the right edge of the window, unless it sits inside a
 * data table or inside something that scrolls sideways on purpose, the kitchen
 * row and a shell command in diagnostics.
 *
 * Which rows are this story's, and which wait for a later one, is said on each
 * test. A row that waits is written and disabled with the story it waits for,
 * rather than left out or made to pass by asking less.
 */
class MobileReflowIT extends BrowserIT {

    private static final Map<String, String[]> PEOPLE = new LinkedHashMap<>();
    private static final Map<String, List<String>> ROUTES = new LinkedHashMap<>();

    static {
        PEOPLE.put("visitor", null);
        PEOPLE.put("barista", new String[] { "barista@bakery.test", "barista" });
        PEOPLE.put("baker", new String[] { "baker@bakery.test", "baker" });
        PEOPLE.put("admin", new String[] { "admin@bakery.test", "admin" });
        // The tracking page needs an order's token: a seeded order that no
        // test touches, still new, so it shows the customer's three buttons.
        ROUTES.put("visitor", List.of("/", "/shop", "/hours", "/cart", "/login",
                "/shop/product/sourdough-loaf", "/track/ORD-2026-001400?t=tk001400602916"));
        ROUTES.put("barista", List.of("/orders", "/orders/new", "/orders/new-counter", "/admin/dashboard",
                "/admin/invoices"));
        ROUTES.put("baker", List.of("/orders", "/kitchen"));
        ROUTES.put("admin", List.of("/orders", "/admin/products", "/admin/users", "/admin/locations",
                "/admin/closures", "/admin/dashboard", "/admin/diagnostics", "/admin/invoices"));
    }

    /**
     * Everything of the page that ends past the window's right edge, outside a
     * data table and outside anything that scrolls sideways itself. Light DOM
     * only: what is inside a component is the component's business.
     */
    private static final String SPILLS = """
            const width = window.innerWidth;
            const allowed = e => e.closest('vaadin-grid, vaadin-grid-pro, vaadin-virtual-list');
            const scrolledAway = e => {
              for (let a = e.parentElement; a && a !== document.body; a = a.parentElement) {
                const x = getComputedStyle(a).overflowX;
                if ((x === 'auto' || x === 'scroll' || x === 'hidden' || x === 'clip')
                    && a.getBoundingClientRect().right <= width + 1) return true;
              }
              return false;
            };
            const out = [];
            for (const e of document.body.querySelectorAll('*')) {
              const box = e.getBoundingClientRect();
              if (!box.width || !box.height || box.right <= width + 1) continue;
              if (allowed(e) || scrolledAway(e)) continue;
              out.push(e.tagName.toLowerCase() + '.' + [...e.classList].join('.') + ' ends at ' + Math.round(box.right));
            }
            if (document.scrollingElement.scrollWidth > width) {
              out.push('the page scrolls sideways: ' + document.scrollingElement.scrollWidth + ' > ' + width);
            }
            return out.slice(0, 5).join(', ');
            """;

    private ChromiumDriver chrome() {
        WebDriver driver = getDriver();
        while (driver instanceof WrapsDriver wrapper) {
            driver = wrapper.getWrappedDriver();
        }
        return (ChromiumDriver) driver;
    }

    /** The page as a screen of this size, with a finger for a pointer. */
    private void screen(int width, int height) {
        chrome().executeCdpCommand("Emulation.setDeviceMetricsOverride", Map.of(
                "width", width, "height", height, "deviceScaleFactor", 1, "mobile", true));
        touchScreen();
    }

    private void as(String who) {
        getDriver().manage().deleteAllCookies();
        var credentials = PEOPLE.get(who);
        if (credentials != null) {
            signIn(credentials[0], credentials[1]);
        }
    }

    /** Opens a route and waits until what is measured stops moving. */
    private String spillsOn(String route) {
        open(route);
        return settled(() -> (String) script(SPILLS));
    }

    /**
     * MOB-12. Every route, as every role, at 320, 360 and 800 by 360, and at
     * the other two sizes of the sweep, 390 by 844 and 768 by 1024.
     */
    @BrowserTest
    void noRouteSpillsSideways() {
        List<String> failures = new ArrayList<>();
        for (int[] size : new int[][] { { 320, 568 }, { 360, 800 }, { 800, 360 }, { 390, 844 }, { 768, 1024 } }) {
            screen(size[0], size[1]);
            for (var who : PEOPLE.keySet()) {
                as(who);
                for (var route : ROUTES.get(who)) {
                    var spills = spillsOn(route);
                    if (!spills.isEmpty()) {
                        failures.add(who + " at " + size[0] + "x" + size[1] + " on " + route + ": " + spills);
                    }
                }
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    /**
     * MOB-13, for the surfaces this story built: the board's cards and the
     * kitchen's tickets and buttons at 360. The sweep of every button, link and
     * field of every route is US-19.4's, below.
     */
    @BrowserTest
    void theCardsAndTheTicketsAreBigEnoughForAFinger() {
        screen(360, 800);
        as("baker");
        open("/orders");
        waitUntil("return !!document.querySelector('vaadin-card.order-board__card');");
        var small = (String) script("""
                return [...document.querySelectorAll('.order-board__card-open')]
                  .map(b => b.getBoundingClientRect())
                  .filter(r => r.width < 44 || r.height < 44)
                  .map(r => Math.round(r.width) + 'x' + Math.round(r.height)).join(', ');""");
        assertTrue(small.isEmpty(), "every card's open button is 44 pixels at least: " + small);

        open("/kitchen");
        waitUntil("return !!document.querySelector('.kitchen-board__ticket');");
        var tickets = (String) script("""
                return [...document.querySelectorAll('.kitchen-board__ticket, .kitchen-board__ticket-actions vaadin-button')]
                  .map(e => e.getBoundingClientRect())
                  .filter(r => r.height < 44)
                  .map(r => Math.round(r.height)).join(', ');""");
        assertTrue(tickets.isEmpty(), "every ticket and its buttons are 44 pixels high at least: " + tickets);
    }

    /**
     * Every visible button, link and field of the page that is under 44 pixels
     * in either direction. A link inside a paragraph is text, which WCAG 2.5.8
     * exempts, and something off the screen, the closed drawer, is not visible.
     */
    private static final String SMALL_TARGETS = """
            const targets = 'vaadin-button, a, vaadin-menu-bar-button, vaadin-drawer-toggle, vaadin-checkbox,'
              + ' vaadin-text-field, vaadin-email-field, vaadin-password-field, vaadin-number-field,'
              + ' vaadin-integer-field, vaadin-text-area, vaadin-combo-box, vaadin-multi-select-combo-box,'
              + ' vaadin-select, vaadin-date-picker, vaadin-time-picker';
            return [...document.querySelectorAll(targets)]
              .filter(e => e.checkVisibility() && !e.closest('p'))
              .map(e => [e, e.getBoundingClientRect()])
              .filter(([e, r]) => r.width > 0 && r.right > 0 && r.left < innerWidth)
              .filter(([e, r]) => r.width < 44 || r.height < 44)
              .map(([e, r]) => e.tagName.toLowerCase() + '.' + [...e.classList].join('.')
                + '[' + (e.getAttribute('aria-label') || e.textContent.trim().slice(0, 20)) + '] '
                + Math.round(r.width) + 'x' + Math.round(r.height))
              .slice(0, 5).join(', ');
            """;

    /** MOB-13, the whole sweep: every route, as every role, at 360 with a finger. */
    @BrowserTest
    void everyTargetIsBigEnoughForAFinger() {
        screen(360, 800);
        var failures = smallTargets(false);
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    /**
     * MOB-30. The same sweep under Aura, which pads, sizes and sets its fields
     * in a face of its own. The theme a visitor chose is read from the
     * browser's storage on the login page, before signing in, and the session
     * keeps it through the sign in.
     */
    @BrowserTest
    void everyTargetIsBigEnoughForAFingerUnderAura() {
        screen(360, 800);
        var failures = smallTargets(true);
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    private List<String> smallTargets(boolean aura) {
        List<String> failures = new ArrayList<>();
        for (var who : PEOPLE.keySet()) {
            getDriver().manage().deleteAllCookies();
            if (aura) {
                open("/login");
                script("localStorage.setItem('bakery.theme', 'BAKERY_AURA');");
            }
            as(who);
            if (aura) {
                open(ROUTES.get(who).getFirst());
                waitUntil("return [...document.querySelectorAll('link[rel=stylesheet]')]"
                        + ".some(l => l.href.includes('aura'));");
            }
            for (var route : ROUTES.get(who)) {
                open(route);
                var small = settled(() -> (String) script(SMALL_TARGETS));
                if (!small.isEmpty()) {
                    failures.add((aura ? "Aura, " : "") + who + " on " + route + ": " + small);
                }
            }
        }
        if (aura) {
            script("localStorage.removeItem('bakery.theme');");
        }
        return failures;
    }

    /**
     * The text spacing WCAG 1.4.12 asks content to survive, the values of its
     * bookmarklet: line height 1.5, letters .12em apart, words .16em, and 2em
     * after a paragraph. Important on purpose, as the bookmarklet is, so it
     * wins over the themes; it is the test's stylesheet, not the application's.
     */
    private static final String TEXT_SPACING = """
            const style = document.createElement('style');
            style.textContent = '* { line-height: 1.5 !important; letter-spacing: .12em !important;'
              + ' word-spacing: .16em !important; } p { margin-bottom: 2em !important; }';
            document.head.appendChild(style);
            document.documentElement.style.fontSize = '200%';
            """;

    /**
     * MOB-14. A desktop window, 1400 by 900, with the root font at 200% and
     * the text spacing of WCAG 1.4.12 on top: large text on a computer does
     * not push anything past the window, for any role.
     */
    @BrowserTest
    void largeTextOnADesktopDoesNotSpill() {
        chrome().executeCdpCommand("Emulation.clearDeviceMetricsOverride", Map.of());
        getDriver().manage().window().setSize(new org.openqa.selenium.Dimension(1400, 900));
        List<String> failures = new ArrayList<>();
        for (var who : PEOPLE.keySet()) {
            as(who);
            for (var route : ROUTES.get(who)) {
                open(route);
                script(TEXT_SPACING);
                var spills = settled(() -> (String) script(SPILLS));
                if (!spills.isEmpty()) {
                    failures.add(who + " on " + route + ": " + spills);
                }
            }
        }
        assertTrue(failures.isEmpty(), String.join("\n", failures));
    }

    /** MOB-15. The product grid at 360: two or three columns and the desktop notice. */
    @BrowserTest
    void theProductGridKeepsTwoOrThreeColumnsAndSaysWhy() {
        screen(360, 800);
        as("admin");
        open("/admin/products");
        waitUntil("return !!document.querySelector('vaadin-grid-pro');");

        var columns = settled(() -> (Long) script("""
                return [...document.querySelector('vaadin-grid-pro')
                    .querySelectorAll('vaadin-grid-column, vaadin-grid-pro-edit-column')]
                  .filter(c => !c.hidden).length;"""));
        assertTrue(columns >= 2 && columns <= 3, "two or three columns, counted " + columns);
        assertTrue(Boolean.TRUE.equals(script("""
                const notice = document.querySelector('.desktop-notice');
                return !!notice && !notice.hidden && notice.getBoundingClientRect().height > 0;""")),
                "the notice that bulk editing is for a desktop shows, at " + whereAmI());
    }

    /**
     * MOB-16. A dialog at 360 with a finger fills the screen: as wide as the
     * viewport, and as high less the theme's gap at the bottom. Built in
     * US-19.2, measured here with the rest of the reflow.
     */
    @BrowserTest
    void aDialogFillsAPhoneScreen() {
        screen(360, 800);
        as("admin");
        open("/admin/products");
        waitUntil("return [...document.querySelectorAll('vaadin-button')].some(b => b.querySelector('vaadin-icon')"
                + " && b.querySelector('vaadin-icon').icon === 'vaadin:edit');");
        script("[...document.querySelectorAll('vaadin-button')].find(b => b.querySelector('vaadin-icon')"
                + " && b.querySelector('vaadin-icon').icon === 'vaadin:edit').click();");
        waitUntil("return !!document.querySelector('vaadin-dialog[opened]');");

        var size = settled(() -> (String) script("""
                const dialog = document.querySelector('vaadin-dialog[opened]');
                const overlay = dialog.shadowRoot && dialog.shadowRoot.querySelector('[part=overlay]')
                  || dialog.$ && dialog.$.overlay && dialog.$.overlay.shadowRoot.querySelector('[part=overlay]');
                // The layout size, not the painted box: the theme opens a dialog
                // with a scale animation, and a headless browser can be caught at
                // 95% of it however long it is watched.
                const sized = overlay || dialog;
                return sized.offsetWidth + 'x' + sized.offsetHeight + ' in ' + innerWidth + 'x' + innerHeight;"""));
        var parts = size.split("[x ]");
        var width = Integer.parseInt(parts[0]);
        var height = Integer.parseInt(parts[1]);
        assertTrue(width >= 359, "as wide as the screen: " + size);
        assertTrue(height >= 800 - 16 && height <= 800, "as high, less the theme's bottom gap: " + size);
    }

    /**
     * MOB-17. The storefront at 360: each filter select is an icon and its
     * value, with no label above it, and no wider than its widest item and its
     * icon. The width is counted from the items' characters in Java, so it is
     * an estimate that errs wide: a word of short letters comes out up to a
     * quarter wider than it is drawn, and never narrower. Measured here against
     * the drawn width of the widest item, in the value's own font.
     */
    @BrowserTest
    void theStorefrontFiltersAreNoWiderThanTheirItems() {
        screen(360, 800);
        as("visitor");
        open("/shop");
        waitUntil("return document.querySelectorAll('.storefront-view__filters-compact vaadin-select').length === 2;");
        var report = settled(() -> (String) script("""
                return [...document.querySelectorAll('.storefront-view__filters-compact vaadin-select')].map(s => {
                  const value = s.querySelector('vaadin-select-value-button');
                  const pen = document.createElement('canvas').getContext('2d');
                  pen.font = getComputedStyle(value).font;
                  const widest = Math.max(...[...s.querySelectorAll('vaadin-select-item')]
                    .map(i => pen.measureText(i.textContent.trim()).width));
                  const icon = s.querySelector('[slot=prefix]');
                  const ok = !s.hasAttribute('has-label') && !!icon
                    && value.getBoundingClientRect().width <= widest * 1.3
                    && s.getBoundingClientRect().width <= widest * 1.3 + icon.getBoundingClientRect().width + 48;
                  return (ok ? 'ok ' : 'too wide ') + s.getAttribute('aria-label') + ': '
                    + Math.round(s.getBoundingClientRect().width) + ' for an item of ' + Math.round(widest);
                }).join(', ');"""));
        assertTrue(!report.isEmpty() && !report.contains("too wide"), report);
    }

    /**
     * MOB-29. The kitchen on a phone on its side, 800 by 360: the three
     * columns in one row, each at least half the screen high, rather than two
     * rows of columns a ticket high.
     */
    @BrowserTest
    void theKitchenKeepsItsColumnsTallOnAPhoneOnItsSide() {
        screen(800, 360);
        as("baker");
        open("/kitchen");
        waitUntil("return document.querySelectorAll('.kitchen-board__column').length === 3;");
        var report = settled(() -> (String) script("""
                const columns = [...document.querySelectorAll('.kitchen-board__column')]
                  .map(c => c.getBoundingClientRect());
                const rows = new Set(columns.map(r => Math.round(r.top))).size;
                const lowest = Math.round(Math.min(...columns.map(r => r.height)));
                return rows + ' ' + lowest + ' ' + innerHeight;"""));
        var parts = report.split(" ");
        assertTrue(parts[0].equals("1"), "one row of columns, counted " + parts[0] + " at " + whereAmI());
        assertTrue(Integer.parseInt(parts[1]) * 2 >= Integer.parseInt(parts[2]),
                "each column half the screen high at least: " + parts[1] + " of " + parts[2]);
    }
}
