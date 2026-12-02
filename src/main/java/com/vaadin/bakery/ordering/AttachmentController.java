package com.vaadin.bakery.ordering;

import com.vaadin.bakery.base.security.CurrentUser;
import java.time.Duration;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * A conversation's attachments, for the people in that conversation.
 *
 * The path is permitted in the security configuration, because a customer has
 * no account and reaches their order through the tracking link, so the rule is
 * here: staff signed in, or the order's tracking token in `t`, the same token
 * the tracking page and the printable invoice ask for. It used to be
 * `/attachments/{id}` with no rule at all, and the ids are consecutive.
 *
 * Every refusal is a 404, so a guess cannot tell a file it may not read from a
 * file that does not exist.
 */
@RestController
public class AttachmentController {

    private final OrderService orders;
    private final CurrentUser currentUser;

    public AttachmentController(OrderService orders, CurrentUser currentUser) {
        this.orders = orders;
        this.currentUser = currentUser;
    }

    @GetMapping("/attachments/{reference}/{id}")
    public ResponseEntity<byte[]> attachment(@PathVariable String reference, @PathVariable Long id,
            @RequestParam(name = "t", required = false) String token) {
        return orders.attachment(reference, id, token, currentUser.get().isPresent())
                .map(file -> ResponseEntity.ok()
                        .contentType(MediaType.parseMediaType(file.contentType()))
                        // Private: a shared cache must not hand one customer's
                        // photograph to the next person who asks for the URL.
                        .cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePrivate())
                        .body(file.data()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
