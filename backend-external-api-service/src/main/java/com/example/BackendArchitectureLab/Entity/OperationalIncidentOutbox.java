package com.example.BackendArchitectureLab.Entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Date;
import java.util.UUID;

/**
 * 來源服務本地維運事件待報 Outbox（與業務終態失敗同一本地交易寫入）。
 */
@Entity
@Table(name = "operational_incident_outbox")
@Getter
@Setter
@NoArgsConstructor
public class OperationalIncidentOutbox extends BaseEntity {

    @Column(name = "source_event_id", nullable = false, unique = true, length = 255)
    private String sourceEventId;

    @Column(name = "incident_type", nullable = false, length = 64)
    private String incidentType;

    @Column(name = "error_code", nullable = false, length = 96)
    private String errorCode;

    @Column(name = "fault_scope", nullable = false, length = 128)
    private String faultScope;

    @Column(name = "summary", nullable = false, length = 500)
    private String summary;

    @Column(name = "diagnostic_sample", length = 2048)
    private String diagnosticSample;

    @Column(name = "occurred_at", nullable = false)
    private Date occurredAt;

    /**
     * PENDING / REPORTING / FAILED / REPORTED / AUTH_BLOCKED
     */
    @Column(name = "status", nullable = false, length = 24)
    private String status;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "next_attempt_at", nullable = false)
    private Date nextAttemptAt;

    @Column(name = "claim_id")
    private UUID claimId;

    @Column(name = "lease_expires_at")
    private Date leaseExpiresAt;

    @Column(name = "reported_at")
    private Date reportedAt;

    @Column(name = "last_error", length = 500)
    private String lastError;
}
