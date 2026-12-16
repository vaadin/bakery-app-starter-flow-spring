package com.vaadin.bakery.base.security;

import com.vaadin.bakery.people.Role;
import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import org.springframework.security.core.Authentication;

/**
 * Where each role lands after a plain login.
 *
 * A baker works the kitchen board, a barista the order board, an administrator
 * reads the dashboard, and before 25.4 all three landed on the storefront and
 * took one more click to get to work. A login that interrupted a deep link
 * still returns to that link, which is what the saved request is for: only a
 * login with nothing saved, or with the application root saved, is sent on.
 *
 * The URL is relative, like every URL this application hands the browser, so
 * it resolves against the login page wherever the application is mounted.
 */
public final class RoleLanding {

    private RoleLanding() {
    }

    public static String resolve(HttpServletRequest request, Authentication authentication, String savedUrl) {
        if (savedUrl != null && !isRoot(request, savedUrl)) {
            return null;
        }
        for (var role : new Role[] { Role.BAKER, Role.BARISTA, Role.ADMIN }) {
            var authority = role.authority();
            if (authentication.getAuthorities().stream().anyMatch(a -> authority.equals(a.getAuthority()))) {
                return landingOf(role);
            }
        }
        return null;
    }

    /** Where a person of this role starts, relative to the application root. */
    public static String landingOf(Role role) {
        return switch (role) {
            case BAKER -> "kitchen";
            case BARISTA -> "orders";
            case ADMIN -> "admin/dashboard";
        };
    }

    private static boolean isRoot(HttpServletRequest request, String savedUrl) {
        var path = URI.create(savedUrl).getPath();
        var root = request.getContextPath() + "/";
        return path == null || path.isEmpty() || path.equals(root) || path.equals(request.getContextPath());
    }
}
