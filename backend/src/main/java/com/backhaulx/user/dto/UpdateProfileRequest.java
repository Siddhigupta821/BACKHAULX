package com.backhaulx.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Safe editable profile fields for {@code PUT /api/v1/users/me}.
 * Excludes {@code id}, {@code email}, {@code role}, {@code status}, {@code passwordHash}, and ratings.
 */
public record UpdateProfileRequest(
        @NotBlank(message = "Full name is required.")
        @Size(max = 120, message = "Full name must not exceed 120 characters.")
        String fullName,

        @NotBlank(message = "Phone number is required.")
        @Pattern(regexp = PasswordPolicy.PHONE_REGEX, message = PasswordPolicy.PHONE_MESSAGE)
        String phone,

        @Size(max = 160, message = "Business name must not exceed 160 characters.")
        String businessName,

        @Size(max = 100, message = "City must not exceed 100 characters.")
        String city,

        @Size(max = 300, message = "Address must not exceed 300 characters.")
        String address
) {
}

