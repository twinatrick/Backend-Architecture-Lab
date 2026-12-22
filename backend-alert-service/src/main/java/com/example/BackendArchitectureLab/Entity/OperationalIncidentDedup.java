package com.example.BackendArchitectureLab.Entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.Setter;

import java.util.Date;
import java.util.UUID;

@Entity
@Table(
        name = "operational_incident_dedup",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_op_incident_dedup_source_event",
                columnNames = {"source_service", "source_event_id"}
        )
)
@Getter
@Setter
public class OperationalIncidentDedup {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "source_service", nullable = false, length = 64)
    private String sourceService;

    @Column(name = "source_event_id", nullable = false, length = 160)
    private String sourceEventId;

    @Column(name = "incident_id", nullable = false)
    private UUID incidentId;

    @Column(name = "received_at", nullable = false)
    private Date receivedAt;
}
