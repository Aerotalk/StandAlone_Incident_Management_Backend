package com.grivetyglobals.invoiceiq.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;
import java.util.Set;
import java.util.UUID;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class AuthResponse {
    private String token;
    private String refreshToken;
    private String username;
    private String email;
    private List<String> roles;
    private UUID organizationId;
    private String organizationName;
    private UUID companyId;
    private String companyName;
    private Set<String> effectivePermissions;
    private UUID profilePhotoId;
    private UUID companyLogoId;
    private String primaryColor;
    private String secondaryColor;
    private String sidebarColor;
    private boolean mfaEnabled;
    private boolean mfaRequired;
}
