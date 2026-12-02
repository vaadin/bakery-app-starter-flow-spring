package com.vaadin.bakery.ordering;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.vaadin.bakery.Application;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/**
 * A conversation's attachments are served to the people in it and to nobody
 * else: staff signed in, or the customer with their order's tracking token.
 * Everything else is a 404, so a guessed id says nothing.
 *
 * A real servlet container, because the rule is about what a request without a
 * session gets. Disposed afterwards, like the other test that starts one,
 * because its Vaadin service would otherwise outlive it.
 */
@SpringBootTest(classes = Application.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class AttachmentAccessTest {

    @LocalServerPort
    private int port;

    @Autowired
    private OrderService orders;

    @Autowired
    private OrderRepository repository;

    private Order order;
    private Order other;
    private Long id;

    @BeforeEach
    void postAnAttachment() {
        var open = repository.findAll().stream().filter(candidate -> candidate.getState().isOpen()).toList();
        order = open.get(0);
        other = open.get(1);
        var attachment = new OrderMessageAttachment();
        attachment.setFilename("note.png");
        attachment.setContentType("image/png");
        attachment.setData(new byte[] { 1, 2, 3 });
        attachment.setSizeBytes(3);
        orders.post(order.getReference(), "Marta", false, null, "Here", List.of(attachment));
        // Read back rather than taken from what post returns: the identifier
        // is assigned when the transaction flushes, after that line was built.
        id = orders.messages(order.getReference()).stream()
                .flatMap(message -> message.attachments().stream())
                .filter(file -> "note.png".equals(file.filename()))
                .reduce((first, second) -> second).orElseThrow().id();
    }

    private int status(String path) throws Exception {
        try (var client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build()) {
            return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build(),
                    HttpResponse.BodyHandlers.discarding()).statusCode();
        }
    }

    @Test
    void theCustomerWithTheTokenGetsIt() throws Exception {
        assertEquals(200, status("/attachments/" + order.getReference() + "/" + id + "?t=" + order.getTrackingToken()));
    }

    @Test
    void withoutTheTokenItDoesNotExist() throws Exception {
        assertEquals(404, status("/attachments/" + order.getReference() + "/" + id));
        assertEquals(404, status("/attachments/" + order.getReference() + "/" + id + "?t=wrong"));
    }

    @Test
    void anotherOrdersTokenDoesNotReachIt() throws Exception {
        assertEquals(404, status("/attachments/" + other.getReference() + "/" + id + "?t=" + other.getTrackingToken()));
    }

    /**
     * The old path, by id alone. It answers 200, because the Vaadin servlet
     * takes any path nothing else claims and serves the application shell, so
     * what is asserted is that the file is not what comes back.
     */
    @Test
    void theOldPathByIdAloneIsGone() throws Exception {
        try (var client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build()) {
            var response = client.send(HttpRequest.newBuilder(
                    URI.create("http://localhost:" + port + "/attachments/" + id)).GET().build(),
                    HttpResponse.BodyHandlers.discarding());
            var type = response.headers().firstValue("content-type").orElse("");
            assertTrue(!type.startsWith("image/png"), "a bare id does not serve the file, got " + type);
        }
    }

    @Test
    void staffNeedNoToken() {
        assertTrue(orders.attachment(order.getReference(), id, null, true).isPresent());
    }
}
