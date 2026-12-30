package com.backhaulx.user.dto;

import com.backhaulx.user.entity.ShipperType;
import com.backhaulx.user.entity.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Public registration payload for {@code POST /api/v1/auth/register}.
 * Never accepts {@code id}, {@code passwordHash}, {@code status}, or rating fields.
 */
public record RegisterRequest(
        @NotBlank(message = "Full name is required.")
        @Size(max = 120, message = "Full name must not exceed 120 characters.")
        String fullName,

        @NotBlank(message = "Email is required.")
        @Email(message = "Email must be a valid email address.")
        @Size(max = 160, message = "Email must not exceed 160 characters.")
        String email,

        @NotBlank(message = "Phone number is required.")
        @Pattern(regexp = PasswordPolicy.PHONE_REGEX, message = PasswordPolicy.PHONE_MESSAGE)
        String phone,

        @NotBlank(message = "Password is required.")
        @Pattern(regexp = PasswordPolicy.REGEX, message = PasswordPolicy.MESSAGE)
        String password,

        @NotNull(message = "Role is required.")
        UserRole role,

        ShipperType shipperType,

        @Size(max = 160, message = "Business name must not exceed 160 characters.")
        String businessName,

        @Size(max = 100, message = "City must not exceed 100 characters.")
        String city,

        @Size(max = 300, message = "Address must not exceed 300 characters.")
        String address
) {
}

