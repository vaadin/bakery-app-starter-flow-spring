package com.vaadin.bakery;

import com.vaadin.bakery.people.Role;
import java.util.List;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Signs a test in.
 *
 * `@WithMockUser` is the documented way, and it was replaced by this because a
 * test passed alone and landed on the login view in a full run. The browserless
 * documentation names the likely cause: a `@MockitoBean` makes Spring cache a
 * separate context, and the simulated user may then not be applied, sometimes
 * in other test classes. This suite has several contexts.
 *
 * One consequence of signing in here, from the test body: the first navigation
 * already happened, anonymously, and a later navigation inside the same router
 * layout reuses the layout built then. Anything the layout decided for the
 * anonymous user, the menu above all, stays decided until a navigation leaves
 * the layout and comes back.
 */
public final class TestLogin {

    private TestLogin() {
    }

    public static void as(String email, Role role) {
        var authentication = new UsernamePasswordAuthenticationToken(email, "password",
                List.of(new SimpleGrantedAuthority(role.authority())));
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }

    public static void asAdmin() {
        as("admin@bakery.test", Role.ADMIN);
    }

    public static void asBarista() {
        as("barista@bakery.test", Role.BARISTA);
    }

    public static void asBaker() {
        as("baker@bakery.test", Role.BAKER);
    }

    public static void out() {
        SecurityContextHolder.clearContext();
    }
}
