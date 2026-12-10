package com.grivetyglobals.invoiceiq.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.grivetyglobals.invoiceiq.security.AesGcmAttributeConverter;
import jakarta.persistence.*;
import lombok.*;

import java.util.UUID;

/**
 * AUD-007: Encrypts sensitive financial identifiers (accountNumber, upiId) at rest using AES-256-GCM.
 */
@Entity
@Table(name = "company_bank_accounts")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CompanyBankAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "bank_account_id")
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id", nullable = false)
    @JsonIgnore
    private Company company;

    @Column(name = "bank_name", length = 150)
    private String bankName;

    @Column(name = "account_holder_name", length = 255)
    private String accountHolderName;

    @Convert(converter = AesGcmAttributeConverter.class)
    @Column(name = "account_number", length = 512)
    private String accountNumber;

    @Column(name = "ifsc_code", length = 20)
    private String ifscCode;

    @Column(name = "swift_code", length = 20)
    private String swiftCode;

    @Convert(converter = AesGcmAttributeConverter.class)
    @Column(name = "upi_id", length = 512)
    private String upiId;

    @Column(name = "is_primary")
    private Boolean isPrimary;
}
