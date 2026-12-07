package com.vaadin.bakery.ordering.ui;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.Application;
import com.vaadin.bakery.TestLogin;
import com.vaadin.browserless.SpringBrowserlessTest;
import com.vaadin.flow.data.provider.Query;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * BRD-12. A click the grid can no longer put a name to.
 *
 * A click on a row that the grid has already let go of, because the filter
 * changed or the page moved under the pointer, arrives with no item. Opening
 * the band of nothing failed in the data communicator and reached the barista
 * as an internal error. A click on nothing does nothing.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
class OrderBandClickBrowserlessTest extends SpringBrowserlessTest {

    @BeforeEach
    void signIn() {
        TestLogin.asBarista();
    }

    @Test
    void aClickWithNoItemLeavesTheBoardAsItWas() {
        var view = navigate(OrderBoardView.class);

        assertDoesNotThrow(() -> view.toggleBand(null));
    }

    @Test
    void aClickOpensTheBandAndASecondOneClosesIt() {
        var view = navigate(OrderBoardView.class);
        var row = view.grid().getDataProvider()
                .fetch(new Query<>(0, 1, List.of(), null, null))
                .findFirst()
                .orElseThrow();

        view.toggleBand(row);
        assertTrue(view.grid().isDetailsVisible(row), "the band opens");

        view.toggleBand(row);
        assertFalse(view.grid().isDetailsVisible(row), "and closes on the second click");
    }
}
