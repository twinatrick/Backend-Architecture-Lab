package com.example.BackendArchitectureLab.DataAccess;

import com.example.BackendArchitectureLab.Dto.Query.ApiUsageSearchQuery;
import com.example.BackendArchitectureLab.Entity.ApiUsageLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;

/**
 * ApiUsageLog 資料存取介面。
 * 抽象 ApiUsageLogRepository 供 Service 層使用。
 */
public interface IApiUsageLogDataAccess {

    ApiUsageLog save(ApiUsageLog log);

    List<ApiUsageLog> findByServiceAndCreatedTimeBetween(String service, Date start, Date end);

    List<ApiUsageLog> findByCreatedTimeBetween(Date start, Date end);

    Page<ApiUsageLog> search(ApiUsageSearchQuery query);

    Page<ApiUsageLog> findAllPaged(Pageable pageable);

    long countInRange(Date start, Date end, String service);

    BigDecimal sumEstimatedCostInRange(Date start, Date end, String service);

    long sumInputAmountInRange(Date start, Date end, String service);
}
