package com.grivetyglobals.invoiceiq.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.UUID;

@Data
public class UpdateProfileRequest {
    @Size(min = 2, max = 100, message = "Username must be between 2 and 100 characters")
    private String username;
    private UUID profilePhotoId;
}
