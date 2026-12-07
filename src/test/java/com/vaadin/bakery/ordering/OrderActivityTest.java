package com.vaadin.bakery.ordering;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.vaadin.bakery.Application;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * CHK-08, the half the browserless tracking test cannot see.
 *
 * A screen hearing the signal goes and reads the order from the database, in
 * its own session and so in its own transaction. Told before the commit, it
 * read the order as it was and drew the old state, and the customer's tracking
 * page showed a change only after a reload, some of the time. The browserless
 * test missed it because there the effect runs inside the writer's own
 * transaction and sees the uncommitted row.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
class OrderActivityTest {

    @Autowired
    private OrderActivity activity;

    @Autowired
    private TransactionTemplate transactions;

    @Test
    void insideATransactionTheSignalMovesOnlyOnceItCommits() {
        var signal = activity.forOrder("ORD-ACTIVITY-COMMIT");
        long before = signal.peek();

        transactions.executeWithoutResult(status -> {
            activity.changed("ORD-ACTIVITY-COMMIT");
            assertEquals(before, signal.peek(), "nobody hears of a change that is not committed yet");
        });

        assertEquals(before + 1, signal.peek(), "and everybody hears once it is");
    }

    @Test
    void aRolledBackChangeIsNeverHeard() {
        var signal = activity.forOrder("ORD-ACTIVITY-ROLLBACK");
        long before = signal.peek();

        transactions.executeWithoutResult(status -> {
            activity.changed("ORD-ACTIVITY-ROLLBACK");
            status.setRollbackOnly();
        });

        assertEquals(before, signal.peek(), "a change that did not happen moves nothing");
    }

    @Test
    void withoutATransactionTheSignalMovesAtOnce() {
        var signal = activity.forOrder("ORD-ACTIVITY-PLAIN");
        long before = signal.peek();

        activity.changed("ORD-ACTIVITY-PLAIN");

        assertEquals(before + 1, signal.peek());
    }
}
