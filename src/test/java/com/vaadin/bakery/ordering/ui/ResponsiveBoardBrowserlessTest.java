package com.vaadin.bakery.ordering.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.Application;
import com.vaadin.bakery.TestLogin;
import com.vaadin.bakery.base.ui.Viewport;
import com.vaadin.bakery.ordering.Order;
import com.vaadin.browserless.SpringBrowserlessTest;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.card.Card;
import com.vaadin.flow.component.virtuallist.VirtualListTester;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;

/**
 * The order board on a narrow screen, feature 19, MOB-01 to MOB-04.
 *
 * Browserless has no window, so the width is the viewport signal set by hand,
 * which is what the board binds to. Narrow is the width alone: a desktop
 * zoomed to 400% with a mouse gets the cards too, and one test says so.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
@WithMockUser(username = "barista@bakery.test", roles = { "BARISTA" })
class ResponsiveBoardBrowserlessTest extends SpringBrowserlessTest {

    @BeforeEach
    void signIn() {
        TestLogin.asBarista();
    }

    @AfterEach
    void signOut() {
        TestLogin.out();
    }

    private static Viewport viewport() {
        return Viewport.of(UI.getCurrent());
    }

    private OrderBoardView board() {
        return find(OrderBoardView.class).single();
    }

    private VirtualListTester<?, Order> cards() {
        return test(board().cards());
    }

    /** MOB-01. */
    @Test
    void aNarrowScreenShowsOneCardPerOrderAndNoGrid() {
        viewport().simulate(360, 800);
        navigate(OrderBoardView.class);

        assertFalse(board().grid().isVisible(), "no grid");
        assertTrue(board().cards().isVisible(), "cards instead");
        var cards = cards();
        assertTrue(cards.size() > 0, "the dataset has upcoming orders");
        assertEquals(board().grid().getDataProvider().size(new com.vaadin.flow.data.provider.Query<>()),
                cards.size(), "one card per order the grid would list");

        var first = cards.getItem(0);
        var card = (Card) cards.getItemComponent(0);
        // The tester renders the item afresh, outside the list, so the card is
        // read through its own API rather than through a tester.
        assertEquals(first.getCustomer().getFullName(), card.getTitleAsText(), "the customer is the title");
        var footer = java.util.Arrays.stream(card.getFooterComponents())
                .map(component -> component.getElement().getText()).toList();
        assertTrue(footer.contains(first.getReference()), "the reference is on the card: " + footer);
        assertTrue(footer.contains(first.gross().format(UI.getCurrent().getLocale())),
                "and the total: " + footer);
        assertTrue(card.getHeaderSuffix().getElement().getAttribute("data-state")
                .equals(first.getState().name()), "and the state");
    }

    /** A desktop zoomed far enough is narrow too: the width decides, not the pointer. */
    @Test
    void aZoomedDesktopIsNarrowToo() {
        viewport().simulate(320, 600, false);
        navigate(OrderBoardView.class);

        assertFalse(viewport().phone().peek(), "a mouse is not a phone to AppLayout");
        assertTrue(board().cards().isVisible(), "but the board still reflows");
        assertFalse(board().grid().isVisible());
    }

    /** MOB-02. */
    @Test
    void aWideScreenShowsTheGridAndNoCards() {
        viewport().simulate(1400, 900, false);
        navigate(OrderBoardView.class);

        assertTrue(board().grid().isVisible());
        assertFalse(board().cards().isVisible());
    }

    /** MOB-02, for a phone on its side: 800 wide is not narrow. */
    @Test
    void aPhoneOnItsSideShowsTheGrid() {
        viewport().simulate(800, 360);
        navigate(OrderBoardView.class);

        assertTrue(board().grid().isVisible());
        assertFalse(board().cards().isVisible());
    }

    /** MOB-03. */
    @Test
    void tappingACardOpensTheOrder() {
        viewport().simulate(360, 800);
        navigate(OrderBoardView.class);
        var order = cards().getItem(0);

        // The card the list renders for that order, clicked as a tap clicks it.
        var card = (Card) cards().getItemComponent(0);
        com.vaadin.flow.component.ComponentUtil.fireEvent(card,
                new com.vaadin.flow.component.ClickEvent<>(card));

        assertEquals(OrderBoardView.ROUTE + "/" + order.getReference(),
                UI.getCurrent().getInternals().getActiveViewLocation().getPath(), "the order's address");
        assertEquals(1, find(OrderDetailView.class).all().size(), "and its panel, as a row's pencil opens it");
    }

    /** MOB-04. */
    @Test
    void theSelectionSurvivesTheSwitchBackToTheGrid() {
        viewport().simulate(1400, 900, false);
        navigate(OrderBoardView.class);
        var grid = board().grid();
        var order = grid.getDataProvider()
                .fetch(new com.vaadin.flow.data.provider.Query<>(0, 1, java.util.List.of(), null, null))
                .findFirst().orElseThrow();
        grid.select(order);

        viewport().simulate(360, 800);
        assertTrue(board().cards().isVisible(), "the cards show");
        viewport().simulate(1400, 900, false);

        assertTrue(grid.isVisible(), "the grid is back");
        assertEquals(Set.of(order), grid.getSelectedItems(), "with the same order selected");
    }
}
