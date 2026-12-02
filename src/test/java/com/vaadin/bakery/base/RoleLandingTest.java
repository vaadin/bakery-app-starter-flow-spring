package com.vaadin.bakery.base;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.vaadin.bakery.base.security.RoleLanding;
import com.vaadin.bakery.people.Role;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/** Where a login lands, by role, and when a saved request wins. */
class RoleLandingTest {

    private static Authentication as(Role role) {
        return new UsernamePasswordAuthenticationToken("someone", "x",
                List.of(new SimpleGrantedAuthority(role.authority())));
    }

    private static MockHttpServletRequest request() {
        var request = new MockHttpServletRequest("POST", "/login");
        request.setContextPath("");
        return request;
    }

    /** ADOPT-10. */
    @Test
    void aBakerWithNothingSavedLandsOnTheKitchenBoard() {
        assertEquals("kitchen", RoleLanding.resolve(request(), as(Role.BAKER), null));
    }

    @Test
    void aBaristaAndAnAdministratorLandWhereTheyWork() {
        assertEquals("orders", RoleLanding.resolve(request(), as(Role.BARISTA), null));
        assertEquals("admin/dashboard", RoleLanding.resolve(request(), as(Role.ADMIN), null));
    }

    @Test
    void theApplicationRootSavedCountsAsNothingSaved() {
        assertEquals("kitchen", RoleLanding.resolve(request(), as(Role.BAKER), "http://localhost:8080/?continue"));
    }

    /** ADOPT-11. A deep link the login interrupted still wins. */
    @Test
    void aDeepLinkStillWins() {
        assertNull(RoleLanding.resolve(request(), as(Role.BARISTA), "http://localhost:8080/orders/ORD-1042?continue"));
    }

    @Test
    void underAPathPrefixTheRootIsTheContextPath() {
        var request = request();
        request.setContextPath("/bakery");
        assertEquals("orders", RoleLanding.resolve(request, as(Role.BARISTA), "http://localhost/bakery/"));
        assertNull(RoleLanding.resolve(request, as(Role.BARISTA), "http://localhost/bakery/admin/users"));
    }
}
