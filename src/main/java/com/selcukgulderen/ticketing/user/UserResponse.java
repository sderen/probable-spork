package com.selcukgulderen.ticketing.user;

import com.selcukgulderen.ticketing.shared.security.Role;
import java.util.Set;
import java.util.UUID;

public record UserResponse(UUID id, String email, Set<Role> roles) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getRoles());
    }
}
