package com.grivetyglobals.invoiceiq.exception;

import com.grivetyglobals.invoiceiq.dto.error.ApiErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.LockedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.time.Instant;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * AUD-010 (ISO A.8.26, A.8.28 / SOC 2 CC6.6, CC7.2):
 * NEVER echoes raw RuntimeException, SQL, AWS S3, or stack trace messages to clients.
 * Always returns { errorCode, message, timestamp, correlationId }.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private String correlationId() {
        String cid = MDC.get("correlationId");
        return cid != null ? cid : "";
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidationExceptions(
            MethodArgumentNotValidException ex, HttpServletRequest request) {
        Map<String, String> errors = ex.getBindingResult().getFieldErrors().stream()
                .collect(Collectors.toMap(
                        FieldError::getField,
                        error -> error.getDefaultMessage() != null ? error.getDefaultMessage() : "Invalid value",
                        (m1, m2) -> m1 + "; " + m2));

        ApiErrorResponse body = ApiErrorResponse.builder()
                .errorCode("VALIDATION_ERROR")
                .error("Validation Failed")
                .message("One or more fields failed validation.")
                .status(HttpStatus.BAD_REQUEST.value())
                .path(request.getRequestURI())
                .correlationId(correlationId())
                .timestamp(Instant.now())
                .details(errors)
                .build();
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    @ExceptionHandler(AppException.class)
    public ResponseEntity<ApiErrorResponse> handleAppException(AppException ex, HttpServletRequest request) {
        HttpStatus status = ex.getStatus() != null ? ex.getStatus() : HttpStatus.BAD_REQUEST;
        ApiErrorResponse body = ApiErrorResponse.builder()
                .errorCode(status == HttpStatus.NOT_FOUND ? "RESOURCE_NOT_FOUND" : "BUSINESS_ERROR")
                .error(status.getReasonPhrase())
                .message(ex.getMessage())
                .status(status.value())
                .path(request.getRequestURI())
                .correlationId(correlationId())
                .timestamp(Instant.now())
                .build();
        return ResponseEntity.status(status).body(body);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiErrorResponse> handleIllegalArgument(IllegalArgumentException ex, HttpServletRequest request) {
        log.warn("invalid_argument path={} correlationId={}", request.getRequestURI(), correlationId());
        ApiErrorResponse body = ApiErrorResponse.builder()
                .errorCode("BAD_REQUEST")
                .error("Bad Request")
                .message("The request contains invalid parameters.")
                .status(HttpStatus.BAD_REQUEST.value())
                .path(request.getRequestURI())
                .correlationId(correlationId())
                .timestamp(Instant.now())
                .build();
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiErrorResponse> handleMaxUploadSize(MaxUploadSizeExceededException ex, HttpServletRequest request) {
        ApiErrorResponse body = ApiErrorResponse.builder()
                .errorCode("PAYLOAD_TOO_LARGE")
                .error("Payload Too Large")
                .message("Uploaded file exceeds the maximum allowed size.")
                .status(HttpStatus.PAYLOAD_TOO_LARGE.value())
                .path(request.getRequestURI())
                .correlationId(correlationId())
                .timestamp(Instant.now())
                .build();
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(body);
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ApiErrorResponse> handleAccessDeniedException(AccessDeniedException ex, HttpServletRequest request) {
        log.warn("access_denied path={} correlationId={}", request.getRequestURI(), correlationId());
        ApiErrorResponse body = ApiErrorResponse.builder()
                .errorCode("ACCESS_DENIED")
                .error("Access Denied")
                .message("You do not have permission to perform this action.")
                .status(HttpStatus.FORBIDDEN.value())
                .path(request.getRequestURI())
                .correlationId(correlationId())
                .timestamp(Instant.now())
                .build();
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(body);
    }

    @ExceptionHandler(LockedException.class)
    public ResponseEntity<ApiErrorResponse> handleLockedException(LockedException ex, HttpServletRequest request) {
        ApiErrorResponse body = ApiErrorResponse.builder()
                .errorCode("ACCOUNT_LOCKED")
                .error("Account Locked")
                .message("Account is temporarily locked due to repeated failed sign-in attempts. Please try again later.")
                .status(HttpStatus.LOCKED.value())
                .path(request.getRequestURI())
                .correlationId(correlationId())
                .timestamp(Instant.now())
                .build();
        return ResponseEntity.status(HttpStatus.LOCKED).body(body);
    }

    @ExceptionHandler(DisabledException.class)
    public ResponseEntity<ApiErrorResponse> handleDisabledException(DisabledException ex, HttpServletRequest request) {
        ApiErrorResponse body = ApiErrorResponse.builder()
                .errorCode("ACCOUNT_DISABLED")
                .error("Account Disabled")
                .message("Your account is disabled. Please contact an administrator.")
                .status(HttpStatus.FORBIDDEN.value())
                .path(request.getRequestURI())
                .correlationId(correlationId())
                .timestamp(Instant.now())
                .build();
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(body);
    }

    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ApiErrorResponse> handleBadCredentialsException(BadCredentialsException ex, HttpServletRequest request) {
        ApiErrorResponse body = ApiErrorResponse.builder()
                .errorCode("INVALID_CREDENTIALS")
                .error("Unauthorized")
                .message("Invalid email, password, or MFA verification code.")
                .status(HttpStatus.UNAUTHORIZED.value())
                .path(request.getRequestURI())
                .correlationId(correlationId())
                .timestamp(Instant.now())
                .build();
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(body);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleDataIntegrity(DataIntegrityViolationException ex, HttpServletRequest request) {
        log.warn("data_integrity_violation path={} correlationId={}", request.getRequestURI(), correlationId());
        ApiErrorResponse body = ApiErrorResponse.builder()
                .errorCode("DATA_CONFLICT")
                .error("Conflict")
                .message("The operation could not be completed due to a data constraint conflict.")
                .status(HttpStatus.CONFLICT.value())
                .path(request.getRequestURI())
                .correlationId(correlationId())
                .timestamp(Instant.now())
                .build();
        return ResponseEntity.status(HttpStatus.CONFLICT).body(body);
    }

    @ExceptionHandler({RuntimeException.class, Exception.class})
    public ResponseEntity<ApiErrorResponse> handleAllUncaughtException(Exception ex, HttpServletRequest request) {
        log.error("unhandled_exception path={} type={} correlationId={}",
                request.getRequestURI(), ex.getClass().getSimpleName(), correlationId(), ex);
        ApiErrorResponse body = ApiErrorResponse.builder()
                .errorCode("INTERNAL_SERVER_ERROR")
                .error("Internal Server Error")
                .message("An unexpected error occurred. Reference correlationId for support.")
                .status(HttpStatus.INTERNAL_SERVER_ERROR.value())
                .path(request.getRequestURI())
                .correlationId(correlationId())
                .timestamp(Instant.now())
                .build();
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(body);
    }
}
