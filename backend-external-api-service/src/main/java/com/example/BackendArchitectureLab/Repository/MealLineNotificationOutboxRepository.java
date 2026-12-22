package com.example.BackendArchitectureLab.Repository;

import com.example.BackendArchitectureLab.Entity.MealLineNotificationOutbox;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MealLineNotificationOutboxRepository extends JpaRepository<MealLineNotificationOutbox, UUID> {
    Optional<MealLineNotificationOutbox> findByDedupKey(String dedupKey);

    List<MealLineNotificationOutbox> findTop20ByStatusInAndNextAttemptAtLessThanEqualOrderByNextAttemptAtAsc(
            List<String> statuses, Date now);

    @Query("""
            SELECT o FROM MealLineNotificationOutbox o
            WHERE (o.status IN ('PENDING', 'FAILED') AND o.nextAttemptAt <= :now)
               OR (o.status = 'PROCESSING' AND o.leaseExpiresAt <= :now)
            ORDER BY o.nextAttemptAt ASC, o.createdAt ASC
            """)
    List<MealLineNotificationOutbox> findClaimableOutbox(@Param("now") Date now, Pageable pageable);
}
