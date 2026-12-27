package com.selcukgulderen.ticketing.shared.validation;

/**
 * Patterns for text that comes from clients. They are written so that Java and JavaScript read them the same way,
 * because the OpenAPI spec publishes them. Lengths stand next to each field.
 */
public final class TextRules {

    /** Any language and any symbol, but no control characters such as line breaks or NUL, which PostgreSQL refuses. */
    public static final String ONE_LINE = "^[^\\x00-\\x1F\\x7F]*$";
    public static final String ONE_LINE_MESSAGE = "must not contain control characters or line breaks";

    /** Something before the @, and a domain with a dot after it. Only a confirmation mail could prove more. */
    public static final String EMAIL = "^[^\\s@]+@[^\\s@.]+(\\.[^\\s@.]+)+$";
    public static final String EMAIL_MESSAGE = "must be an email address such as ada@example.com";

    public static final String IDEMPOTENCY_KEY = "^[A-Za-z0-9._:-]*$";
    public static final String IDEMPOTENCY_KEY_MESSAGE = "may contain letters, digits and . _ : -";

    public static final String REFRESH_TOKEN = "^[A-Za-z0-9_-]*$";
    public static final String REFRESH_TOKEN_MESSAGE = "is not a refresh token";
    public static final int REFRESH_TOKEN_LENGTH = 43;   // 32 random bytes in Base64

    private TextRules() {
    }
}
