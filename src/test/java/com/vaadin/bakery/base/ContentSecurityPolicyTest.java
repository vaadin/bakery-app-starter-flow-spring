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
 * ADOPT-20. The Content Security Policy runs in warn mode: nothing is refused,
 * and everything strict would refuse is logged, which is the list a decision on
 * strict starts from.
 */
@SpringBootTest(classes = Application.class)
@ActiveProfiles("test")
class ContentSecurityPolicyTest extends SpringBrowserlessTest {

    @Test
    void thePolicyWarnsAndDoesNotRefuse() {
        var configuration = VaadinService.getCurrent().getDeploymentConfiguration();

        assertEquals(ContentSecurityPolicyMode.WARN, configuration.getContentSecurityPolicyMode());
    }
}
