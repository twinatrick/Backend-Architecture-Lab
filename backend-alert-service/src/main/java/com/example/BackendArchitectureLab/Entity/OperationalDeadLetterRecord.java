package com.example.BackendArchitectureLab.Entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Date;
import java.util.UUID;

@Entity
@Table(name = "operational_dead_letter_record")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OperationalDeadLetterRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false, updatable = false)
    private UUID id;

    @Column(name = "dedup_key", nullable = false, unique = true, length = 192, updatable = false)
    private String dedupKey;

    @Column(name = "incident_id")
    private UUID incidentId;

    @Column(name = "dlt_topic", nullable = false, length = 128, updatable = false)
    private String dltTopic;

    @Column(name = "original_topic", nullable = false, length = 128, updatable = false)
    private String originalTopic;

    @Column(name = "partition_num", nullable = false, updatable = false)
    private int partitionNum;

    @Column(name = "record_offset", nullable = false, updatable = false)
    private long recordOffset;

    @Column(name = "error_code", nullable = false, length = 96, updatable = false)
    private String errorCode;

    @Column(name = "headers_summary", length = 1024, updatable = false)
    private String headersSummary;

    @Column(name = "raw_payload", updatable = false)
    private byte[] rawPayload;

    @Column(name = "payload_truncated", nullable = false, updatable = false)
    private boolean payloadTruncated;

    @Column(name = "received_at", nullable = false, updatable = false)
    private Date receivedAt;
}
