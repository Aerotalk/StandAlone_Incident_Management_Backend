package com.grivetyglobals.invoiceiq.dto.error;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;
import lombok.Data;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * AUD-010: Standardized, non-leaking API error response with errorCode, timestamp, and correlationId.
 */
@Data
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ApiErrorResponse {
    private String errorCode;
    private String error;
    private String message;
    private int status;
    private String path;
    private String correlationId;

    @JsonFormat(shape = JsonFormat.Shape.STRING)
    private Instant timestamp;

    private Map<String, String> details;
    private List<ApiValidationError> validationErrors;
}
