package com.selcukgulderen.ticketing.auth;

import com.selcukgulderen.ticketing.shared.error.ErrorCode;
import com.selcukgulderen.ticketing.shared.error.FailsWith;
import com.selcukgulderen.ticketing.shared.validation.MaxBytes;
import com.selcukgulderen.ticketing.shared.validation.TextRules;
import com.selcukgulderen.ticketing.user.UserResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/auth")
@SecurityRequirements   // no token needed
class AuthController {

    private static final int MAX_PASSWORD = 72;   // the limit of BCrypt

    private final AuthService auth;

    AuthController(AuthService auth) {
        this.auth = auth;
    }

    record RegisterRequest(
            @NotNull @Size(min = 6, max = 254)
            @Pattern(regexp = TextRules.EMAIL, message = TextRules.EMAIL_MESSAGE) String email,
            @NotNull @Size(min = 10, max = MAX_PASSWORD) @MaxBytes(MAX_PASSWORD)
            @Pattern(regexp = TextRules.ONE_LINE, message = TextRules.ONE_LINE_MESSAGE) String password) {
    }

    /** Only limits the size. Telling a stranger which password rules they missed would help them guess. */
    record LoginRequest(
            @NotNull @Size(min = 6, max = 254)
            @Pattern(regexp = TextRules.EMAIL, message = TextRules.EMAIL_MESSAGE) String email,
            @NotNull @Size(min = 1, max = MAX_PASSWORD) String password) {
    }

    record RefreshRequest(
            @NotNull @Size(min = TextRules.REFRESH_TOKEN_LENGTH, max = TextRules.REFRESH_TOKEN_LENGTH)
            @Pattern(regexp = TextRules.REFRESH_TOKEN, message = TextRules.REFRESH_TOKEN_MESSAGE)
            String refreshToken) {
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @FailsWith(ErrorCode.EMAIL_ALREADY_USED)
    UserResponse register(@Valid @RequestBody RegisterRequest request) {
        return auth.register(request.email(), request.password());
    }

    @PostMapping("/login")
    @FailsWith(ErrorCode.INVALID_CREDENTIALS)
    TokenResponse login(@Valid @RequestBody LoginRequest request) {
        return auth.login(request.email(), request.password());
    }

    @PostMapping("/refresh")
    @FailsWith(ErrorCode.INVALID_REFRESH_TOKEN)
    TokenResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return auth.refresh(request.refreshToken());
    }
}
