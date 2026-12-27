package com.selcukgulderen.ticketing.auth;

record TokenResponse(String accessToken, String refreshToken, String tokenType, long expiresInSeconds) {
}
