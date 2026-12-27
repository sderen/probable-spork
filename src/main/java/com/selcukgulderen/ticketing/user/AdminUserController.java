package com.selcukgulderen.ticketing.user;

import com.selcukgulderen.ticketing.shared.error.ErrorCode;
import com.selcukgulderen.ticketing.shared.error.FailsWith;
import com.selcukgulderen.ticketing.shared.security.CurrentUser;
import com.selcukgulderen.ticketing.shared.security.Role;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/users")
@PreAuthorize("hasRole('ADMIN')")
class AdminUserController {

    private final UserService users;

    AdminUserController(UserService users) {
        this.users = users;
    }

    record ChangeRolesRequest(@NotEmpty Set<Role> roles) {
    }

    @PutMapping("/{id}/roles")
    @FailsWith(ErrorCode.USER_NOT_FOUND)
    UserResponse changeRoles(@PathVariable UUID id, @Valid @RequestBody ChangeRolesRequest request,
                             @AuthenticationPrincipal Jwt jwt) {
        return users.changeRoles(id, request.roles(), CurrentUser.from(jwt));
    }
}
