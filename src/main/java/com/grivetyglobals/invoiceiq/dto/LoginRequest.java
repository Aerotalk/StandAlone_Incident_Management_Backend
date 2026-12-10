package com.grivetyglobals.invoiceiq.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class LoginRequest {

    @NotBlank(message = "Email is required")
    @Email(message = "Must be a valid email format")
    @Size(max = 255)
    private String email;

    @NotBlank(message = "Password is required")
    @Size(max = 128)
    private String password;

    // Optional 6-digit TOTP MFA verification code
    @Size(max = 10)
    private String mfaCode;
}
