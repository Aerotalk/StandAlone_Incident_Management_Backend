package com.grivetyglobals.invoiceiq.dto.ticket;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Data Transfer Object for KBDto.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KBDto {
    private UUID id;

    @Size(max = 50)
    private String articleNo;

    @NotBlank(message = "Article title is required")
    @Size(max = 200, message = "Title must not exceed 200 characters")
    private String title;

    @NotBlank(message = "Article category is required")
    @Size(max = 100, message = "Category must not exceed 100 characters")
    private String category;

    @NotBlank(message = "Article content is required")
    @Size(max = 50000, message = "Content exceeds maximum allowed length")
    private String content;

    @Size(max = 100)
    private String author;

    @Size(max = 50)
    private String status;

    private List<@Size(max = 50) String> tags;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
