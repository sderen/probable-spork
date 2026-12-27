package com.selcukgulderen.ticketing.shared.error;

/** An expected failure of a business rule. Anything else that is thrown is a bug or an outage. */
public class BusinessException extends RuntimeException {

    private final ErrorCode code;

    public BusinessException(ErrorCode code, String message) {
        super(message);
        this.code = code;
    }

    public ErrorCode code() {
        return code;
    }
}
