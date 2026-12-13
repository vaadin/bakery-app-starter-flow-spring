package com.vaadin.bakery.base;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.vaadin.bakery.Application;
import com.vaadin.browserless.SpringBrowserlessTest;
import com.vaadin.flow.server.ContentSecurityPolicyMode;
import com.vaadin.flow.server.VaadinService;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * ADOPT-20. The Content Security Policy runs in strict mode: the bootstrap page
 * carries a nonce based policy, and JavaScript sent as a string is refused.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
class ContentSecurityPolicyTest extends SpringBrowserlessTest {

    @Test
    void thePolicyIsStrict() {
        var configuration = VaadinService.getCurrent().getDeploymentConfiguration();

        assertEquals(ContentSecurityPolicyMode.STRICT, configuration.getContentSecurityPolicyMode());
    }
}
