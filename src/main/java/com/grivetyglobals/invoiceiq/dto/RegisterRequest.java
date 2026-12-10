package com.grivetyglobals.invoiceiq.dto;

import com.grivetyglobals.invoiceiq.validation.StrongPassword;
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
public class RegisterRequest {
    @NotBlank(message = "Username is required")
    @Size(min = 2, max = 100)
    private String username;

    @Size(max = 200)
    private String companyName;

    @NotBlank(message = "Email is required")
    @Email(message = "Must be a valid email address")
    @Size(max = 255)
    private String email;

    @NotBlank(message = "Password is required")
    @StrongPassword
    private String password;

    private String country;
    private String state;
    private String district;
    private String pincode;
    private String gst;
    private String address;
    private String companyPhoneNo;
}
