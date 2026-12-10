package com.grivetyglobals.invoiceiq.dto.ticket;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Data Transfer Object for TicketDto.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TicketDto {
    private UUID id;

    @Size(max = 50)
    private String ticketNo;

    private UUID serviceCatalogId;

    @Size(max = 150)
    private String serviceCatalogName;

    @Size(max = 255)
    private String shortDescription;

    @Size(max = 20000)
    private String description;

    @Size(max = 100)
    private String module;

    @Size(max = 100)
    private String category;

    @Size(max = 100)
    private String subCategory;

    @Size(max = 100)
    private String assignmentGroup;

    @Size(max = 100)
    private String assignedTo;

    @Size(max = 100)
    private String reportedBy;

    @Email(message = "Contact email must be a valid email address")
    @Size(max = 255)
    private String contactEmail;

    @Size(max = 50)
    private String contactNumber;

    @Size(max = 255)
    private String customerCompany;

    @Size(max = 100)
    private String organization;

    @Size(max = 100)
    private String location;

    @Size(max = 100)
    private String environment;

    @Size(max = 50)
    private String impact;

    @Size(max = 50)
    private String urgency;

    @Size(max = 50)
    private String priority;

    @Size(max = 50)
    private String state;

    @Size(max = 50)
    private String incidentType;

    @Size(max = 50)
    private String source;

    @Size(max = 50)
    private String severity;

    @Size(max = 100)
    private String slaPolicy;

    private LocalDateTime dueDate;

    @Size(max = 100)
    private String resolutionCode;

    @Size(max = 20000)
    private String resolutionNotes;

    @Size(max = 20000)
    private String rootCause;

    @Size(max = 20000)
    private String workNotes;

    @Size(max = 20000)
    private String customerComments;

    @Size(max = 100)
    private String relatedChange;

    @Size(max = 100)
    private String relatedProblem;

    @Size(max = 100)
    private String parentIncident;

    @Size(max = 100)
    private String duplicateOf;

    @Size(max = 4000)
    private String watchList;

    @Size(max = 100)
    private String browser;

    @Size(max = 100)
    private String operatingSystem;

    @Size(max = 100)
    private String deviceType;

    @Size(max = 50)
    private String ipAddress;

    private LocalDateTime resolvedOn;
    private LocalDateTime closedOn;

    @Size(max = 100)
    private String closedBy;

    private Integer reopenCount;

    @Size(max = 50)
    private String escalationLevel;

    @Size(max = 4000)
    private String tags;

    @Size(max = 100)
    private String knowledgeArticle;

    @Size(max = 100)
    private String businessService;

    @Size(max = 100)
    private String configurationItem;

    private Boolean isMajorIncident;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
