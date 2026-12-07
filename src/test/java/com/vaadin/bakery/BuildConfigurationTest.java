package com.vaadin.bakery;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/**
 * OPS-04. The production bundle comes from the ordinary build.
 *
 * From Vaadin 25 a Spring Boot project builds its frontend in the main build,
 * and the "production" profile it used to need is reported as deprecated by
 * the platform's own test runs. A jar from a plain package is the production
 * jar; running from the IDE or with spring-boot:run is still development mode,
 * because vaadin-dev is on that classpath and not in the jar.
 */
class BuildConfigurationTest {

    private static String pom() throws Exception {
        return Files.readString(Path.of("pom.xml"));
    }

    @Test
    void thereIsNoProductionProfile() throws Exception {
        assertFalse(Pattern.compile("<id>\\s*production\\s*</id>").matcher(pom()).find(),
                "a production build is a plain package, with no profile to remember");
    }

    @Test
    void theMainBuildBuildsTheFrontend() throws Exception {
        var pom = pom();
        var build = pom.substring(pom.indexOf("<build>"), pom.indexOf("</build>"));
        assertTrue(build.contains("<goal>build-frontend</goal>"),
                "the vaadin-maven-plugin in the main build runs build-frontend");
    }
}
