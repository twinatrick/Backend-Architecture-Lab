package com.example.BackendArchitectureLab.Repository;

import com.example.BackendArchitectureLab.Entity.OperationalDeadLetterRecord;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface OperationalDeadLetterRecordRepository extends JpaRepository<OperationalDeadLetterRecord, UUID> {

    Optional<OperationalDeadLetterRecord> findByDedupKey(String dedupKey);

    List<OperationalDeadLetterRecord> findByIncidentIdOrderByReceivedAtDesc(UUID incidentId, Pageable pageable);

    @Query("""
            SELECT r.id FROM OperationalDeadLetterRecord r
            WHERE r.receivedAt <= :cutoff
            ORDER BY r.receivedAt ASC
            """)
    List<UUID> findExpiredIds(@Param("cutoff") Date cutoff, Pageable pageable);

    @Query("SELECT r.id FROM OperationalDeadLetterRecord r ORDER BY r.receivedAt ASC")
    List<UUID> findOldestIds(Pageable pageable);
}
