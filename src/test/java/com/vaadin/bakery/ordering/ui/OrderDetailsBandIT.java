package com.vaadin.bakery.ordering.ui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.BrowserIT;
import com.vaadin.testbench.BrowserTest;

/**
 * BOARD-13. The tiles in an expanded row answer to the table, not to the window.
 *
 * This is the container query in the application, and the only test that can
 * see it. The table can be narrower than the window, beside a panel or in a
 * narrower layout, while the browser window never moves, so a media query would
 * notice nothing and the tiles would keep a layout meant for twice the width.
 * Nothing on the server can tell the difference; the numbers only exist in the
 * browser. The order panel used to be what narrowed the table; it opens over
 * the board now, so the test narrows the grid itself.
 */
class OrderDetailsBandIT extends BrowserIT {

    /**
     * A row is expanded the way a person expands one: by clicking the cell they
     * can see. Clicking the {@code td} in the grid's shadow root does nothing,
     * because the item click event comes from the slotted cell content.
     */
    private void expandTheFirstRow() {
        script("var g = document.querySelector('vaadin-grid');"
                + "var cells = [...g.querySelectorAll('vaadin-grid-cell-content')];"
                + "var reference = cells.filter(function (c) {"
                + "  return /^ORD-/.test(c.innerText.trim()); })[0];"
                + "reference.click();");
    }

    /**
     * Boxes per row, read from where they actually sit. Every box in the band
     * counts, the order lines, the allergens and the history, because they
     * share one grid: counting order lines alone made the test depend on which
     * order the shifted dataset put first, and an order of one line reflows
     * nothing.
     */
    private long tilesPerRow() {
        return (Long) script("var tiles = [...document.querySelectorAll("
                + "'.order-board__tile, .order-board__band-allergens, .order-board__band-history')];"
                + "if (tiles.length === 0) { return 0; }"
                + "var top = Math.round(tiles[0].getBoundingClientRect().top);"
                + "return tiles.filter(function (t) {"
                + "  return Math.round(t.getBoundingClientRect().top) === top; }).length;");
    }

    @BrowserTest
    void narrowingTheTableReflowsTheTilesWithTheWindowUnmoved() {
        signIn("barista@bakery.test", "barista");
        open("/orders");
        var windowWidth = script("return window.innerWidth;");

        expandTheFirstRow();
        waitUntil("return document.querySelectorAll('.order-board__tile').length > 0;");
        long wide = tilesPerRow();
        assertTrue(wide >= 2, "the band lays its tiles out in a row, found " + wide + " at " + whereAmI());

        // The table loses most of its width and the window does not move.
        script("document.querySelector('vaadin-grid').style.width = '40%';");
        waitUntil("var t = document.querySelector('.order-board__tile');"
                + "return t && t.closest('.order-board__band').getBoundingClientRect().width"
                + " < document.querySelector('.order-board__master').getBoundingClientRect().width * 0.5;");

        assertTrue(script("return window.innerWidth;").equals(windowWidth),
                "the browser window never moved");
        long narrow = tilesPerRow();
        assertTrue(narrow > 0, "the band is still there at " + whereAmI());
        assertTrue(narrow < wide,
                "the tiles reflowed to the narrower table: " + wide + " per row became " + narrow);
    }
}
