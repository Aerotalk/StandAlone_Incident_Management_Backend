package com.grivetyglobals.invoiceiq.repository;

import com.grivetyglobals.invoiceiq.entity.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Repository
public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {
    Page<AuditLog> findByOrganizationIdOrderByCreatedAtDesc(UUID organizationId, Pageable pageable);

    @Query("""
            SELECT a FROM AuditLog a
            WHERE (:orgId IS NULL OR a.organizationId = :orgId)
              AND (:action IS NULL OR a.action = :action)
              AND (:entityName IS NULL OR a.entityName = :entityName)
              AND (:fromDate IS NULL OR a.createdAt >= :fromDate)
              AND (:toDate IS NULL OR a.createdAt <= :toDate)
            ORDER BY a.createdAt DESC
            """)
    Page<AuditLog> searchAuditLogs(
            @Param("orgId") UUID orgId,
            @Param("action") String action,
            @Param("entityName") String entityName,
            @Param("fromDate") LocalDateTime fromDate,
            @Param("toDate") LocalDateTime toDate,
            Pageable pageable);

    @Query("""
            SELECT a FROM AuditLog a
            WHERE (:orgId IS NULL OR a.organizationId = :orgId)
              AND (:action IS NULL OR a.action = :action)
              AND (:entityName IS NULL OR a.entityName = :entityName)
              AND (:fromDate IS NULL OR a.createdAt >= :fromDate)
              AND (:toDate IS NULL OR a.createdAt <= :toDate)
            ORDER BY a.createdAt DESC
            """)
    List<AuditLog> searchForExport(
            @Param("orgId") UUID orgId,
            @Param("action") String action,
            @Param("entityName") String entityName,
            @Param("fromDate") LocalDateTime fromDate,
            @Param("toDate") LocalDateTime toDate,
            Pageable pageable);
}
