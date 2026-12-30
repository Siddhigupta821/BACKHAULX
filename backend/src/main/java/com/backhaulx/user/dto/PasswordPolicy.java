package com.backhaulx.user.dto;

/**
 * Shared validation constants for password strength and phone numbers.
 * Password max length is capped at 72 chars to stay within BCrypt's input limit.
 */
public final class PasswordPolicy {

    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 72;
    public static final String REGEX = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9]).{8,72}$";
    public static final String MESSAGE =
            "Password must be 8–72 characters and include uppercase, lowercase, digit, and special character.";

    public static final String PHONE_REGEX = "^\\+?[0-9]{10,15}$";
    public static final String PHONE_MESSAGE = "Phone number must contain 10 to 15 digits (optional leading +).";

    private PasswordPolicy() {
    }
}

