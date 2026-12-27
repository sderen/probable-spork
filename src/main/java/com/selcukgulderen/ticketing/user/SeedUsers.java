package com.selcukgulderen.ticketing.user;

import com.selcukgulderen.ticketing.shared.security.Role;
import java.time.Clock;
import java.util.Set;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/** Demo accounts with a public password. Only for local use, so it is off unless switched on. */
@Component
@ConditionalOnBooleanProperty("app.seed.enabled")
class SeedUsers implements ApplicationRunner {

    private static final String DEMO_PASSWORD = "Password123!";

    private final UserRepository users;
    private final PasswordEncoder passwords;
    private final Clock clock;

    SeedUsers(UserRepository users, PasswordEncoder passwords, Clock clock) {
        this.users = users;
        this.passwords = passwords;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) {
        seed("admin@ticketing.local", Role.ADMIN);
        seed("organizer@ticketing.local", Role.ORGANIZER);
        seed("customer@ticketing.local", Role.CUSTOMER);
    }

    private void seed(String email, Role role) {
        if (!users.existsByEmail(email)) {
            users.save(new User(email, passwords.encode(DEMO_PASSWORD), Set.of(role), clock.instant()));
        }
    }
}
