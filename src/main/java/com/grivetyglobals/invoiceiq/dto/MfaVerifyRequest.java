package com.grivetyglobals.invoiceiq.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class MfaVerifyRequest {
    @NotBlank(message = "MFA verification code is required")
    @Pattern(regexp = "^\\d{6}$", message = "MFA code must be a 6-digit numeric code")
    private String code;
}
