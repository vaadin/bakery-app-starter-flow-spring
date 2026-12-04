package com.vaadin.bakery.billing;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * POL2-25. The server fetches a letterhead image only from a public https
 * address. None of these reach the network: each is refused before a request.
 */
class LetterheadImagesTest {

    private final LetterheadImages images = new LetterheadImages();

    @Test
    void plainHttpIsRefused() {
        assertTrue(images.fetch("http://example.com/logo.png").isEmpty());
    }

    @Test
    void theApplicationItselfIsRefused() {
        assertTrue(images.fetch("https://localhost:8080/icons/icon.png").isEmpty());
        assertTrue(images.fetch("https://127.0.0.1/icons/icon.png").isEmpty());
    }

    @Test
    void privateAndLinkLocalAddressesAreRefused() {
        assertTrue(images.fetch("https://10.0.0.1/logo.png").isEmpty());
        assertTrue(images.fetch("https://192.168.1.1/logo.png").isEmpty());
        assertTrue(images.fetch("https://169.254.169.254/latest/meta-data").isEmpty());
        assertTrue(images.fetch("https://[fd00::1]/logo.png").isEmpty());
    }

    @Test
    void somethingThatIsNotAUrlIsRefused() {
        assertTrue(images.fetch("not a url").isEmpty());
        assertTrue(images.fetch("file:///etc/passwd").isEmpty());
    }

    @Test
    void aPublicLiteralAddressPassesTheCheck() throws Exception {
        assertTrue(LetterheadImages.isPublic("93.184.215.14"));
        assertFalse(LetterheadImages.isPublic("127.0.0.1"));
    }

    /** The seeded letterhead's logo: one of the application's own files, read with no request. */
    @Test
    void anOwnFileIsReadFromTheApplication() {
        var icon = images.fetch("icons/icon.png");
        assertTrue(icon.isPresent(), "the application's icon is found");
        assertTrue(icon.get()[1] == 'P' && icon.get()[2] == 'N' && icon.get()[3] == 'G', "and it is the PNG");
    }

    @Test
    void anOwnPathCannotClimbOut() {
        assertTrue(images.fetch("../application.properties").isEmpty());
        assertTrue(images.fetch("icons/../../application.properties").isEmpty());
        assertTrue(images.fetch("icons/missing.png").isEmpty());
    }
}
