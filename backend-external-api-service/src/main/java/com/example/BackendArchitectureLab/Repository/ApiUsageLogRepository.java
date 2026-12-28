package com.example.BackendArchitectureLab.Repository;

import com.example.BackendArchitectureLab.Entity.ApiUsageLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;
import java.util.UUID;

@Repository
public interface ApiUsageLogRepository extends JpaRepository<ApiUsageLog, UUID>, JpaSpecificationExecutor<ApiUsageLog> {

    List<ApiUsageLog> findByCreatedTimeBetweenOrderByCreatedTimeDesc(Date createdTime, Date createdTime2);

    List<ApiUsageLog> findByServiceAndCreatedTimeBetweenOrderByCreatedTimeDesc(
            String service,
            Date createdTime,
            Date createdTime2
    );

    @Query("SELECT COUNT(u) FROM ApiUsageLog u WHERE u.createdTime >= :start AND u.createdTime <= :end "
            + "AND (:service IS NULL OR u.service = :service)")
    long countInRange(
            @Param("start") Date start,
            @Param("end") Date end,
            @Param("service") String service
    );

    @Query("SELECT COALESCE(SUM(u.estimatedCost), 0) FROM ApiUsageLog u "
            + "WHERE u.createdTime >= :start AND u.createdTime <= :end "
            + "AND (:service IS NULL OR u.service = :service)")
    BigDecimal sumEstimatedCostInRange(
            @Param("start") Date start,
            @Param("end") Date end,
            @Param("service") String service
    );

    @Query("SELECT COALESCE(SUM(u.inputAmount), 0) FROM ApiUsageLog u "
            + "WHERE u.createdTime >= :start AND u.createdTime <= :end "
            + "AND (:service IS NULL OR u.service = :service)")
    long sumInputAmountInRange(
            @Param("start") Date start,
            @Param("end") Date end,
            @Param("service") String service
    );
}
