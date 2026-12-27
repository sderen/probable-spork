package com.selcukgulderen.ticketing.user;

import com.selcukgulderen.ticketing.audit.AuditAction;
import com.selcukgulderen.ticketing.audit.AuditService;
import com.selcukgulderen.ticketing.shared.error.BusinessException;
import com.selcukgulderen.ticketing.shared.error.ErrorCode;
import com.selcukgulderen.ticketing.shared.security.CurrentUser;
import com.selcukgulderen.ticketing.shared.security.Role;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private final UserRepository users;
    private final AuditService audit;

    UserService(UserRepository users, AuditService audit) {
        this.users = users;
        this.audit = audit;
    }

    /** Takes effect with the user's next access token, so within 15 minutes at most. */
    @Transactional
    public UserResponse changeRoles(UUID userId, Set<Role> roles, CurrentUser admin) {
        User user = users.findById(userId).orElseThrow(() ->
                new BusinessException(ErrorCode.USER_NOT_FOUND, "There is no user with this id."));
        user.changeRoles(roles);
        audit.record(admin.id(), AuditAction.ROLES_CHANGED, "User", userId);
        return UserResponse.from(user);
    }
}
