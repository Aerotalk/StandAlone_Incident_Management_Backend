package com.grivetyglobals.invoiceiq.validation;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.*;

/**
 * AUD-009 / AUD-019: Enforces ISO 27001 / SOC 2 password complexity:
 * minimum 12 characters with uppercase, lowercase, digit, and special character.
 */
@Documented
@Constraint(validatedBy = StrongPasswordValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface StrongPassword {
    String message() default "Password must be at least 12 characters long and include uppercase, lowercase, digit, and special character.";
    Class<?>[] groups() default {};
    Class<? extends Payload>[] payload() default {};
}
