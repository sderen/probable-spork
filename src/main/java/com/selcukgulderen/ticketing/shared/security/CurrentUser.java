package com.selcukgulderen.ticketing.shared.security;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.security.oauth2.jwt.Jwt;

/** Who is calling. Services take this instead of a token, so they know nothing about HTTP or JWT. */
public record CurrentUser(UUID id, Set<Role> roles) {

    public static CurrentUser from(Jwt jwt) {
        Set<Role> roles = jwt.getClaimAsStringList(JwtConfig.ROLES_CLAIM).stream()
                .map(Role::valueOf)
                .collect(Collectors.toUnmodifiableSet());
        return new CurrentUser(UUID.fromString(jwt.getSubject()), roles);
    }

    public boolean isAdmin() {
        return roles.contains(Role.ADMIN);
    }

    /** Admins may act on anything, everyone else only on what they own. */
    public boolean canActFor(UUID ownerId) {
        return isAdmin() || id.equals(ownerId);
    }
}
