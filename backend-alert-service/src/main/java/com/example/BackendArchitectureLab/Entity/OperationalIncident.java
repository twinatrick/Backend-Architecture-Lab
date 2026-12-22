package com.example.BackendArchitectureLab.Entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.util.Date;
import java.util.UUID;

@Entity
@Table(name = "operational_incident")
@Getter
@Setter
public class OperationalIncident {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "incident_code", nullable = false, unique = true, length = 40)
    private String incidentCode;

    @Column(name = "group_key", nullable = false, length = 320)
    private String groupKey;

    @Column(name = "round_number", nullable = false)
    private int roundNumber;

    @Column(name = "source_service", nullable = false, length = 64)
    private String sourceService;

    @Column(name = "incident_type", nullable = false, length = 64)
    private String incidentType;

    @Column(name = "error_code", nullable = false, length = 64)
    private String errorCode;

    @Column(name = "fault_scope", nullable = false, length = 120)
    private String faultScope;

    @Column(name = "status", nullable = false, length = 24)
    private String status;

    @Column(name = "acknowledged", nullable = false)
    private boolean acknowledged;

    @Column(name = "acknowledged_by", length = 128)
    private String acknowledgedBy;

    @Column(name = "acknowledged_at")
    private Date acknowledgedAt;

    @Column(name = "resolved_by", length = 128)
    private String resolvedBy;

    @Column(name = "resolved_at")
    private Date resolvedAt;

    @Column(name = "resolution_note", length = 500)
    private String resolutionNote;

    @Column(name = "summary", nullable = false, length = 500)
    private String summary;

    @Column(name = "occurrence_count", nullable = false)
    private long occurrenceCount;

    @Column(name = "unnotified_count", nullable = false)
    private long unnotifiedCount;

    @Column(name = "window_started_at")
    private Date windowStartedAt;

    @Column(name = "window_occurrence_count", nullable = false)
    private int windowOccurrenceCount;

    @Column(name = "first_occurred_at", nullable = false)
    private Date firstOccurredAt;

    @Column(name = "last_occurred_at", nullable = false)
    private Date lastOccurredAt;

    @Column(name = "last_notified_at")
    private Date lastNotifiedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Date createdAt;

    @Column(name = "updated_at", nullable = false)
    private Date updatedAt;

    @PrePersist
    void onCreate() {
        Date now = lastOccurredAt != null ? lastOccurredAt : new Date();
        if (createdAt == null) {
            createdAt = now;
        }
        if (updatedAt == null) {
            updatedAt = now;
        }
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = lastOccurredAt != null ? lastOccurredAt : new Date();
    }
}
