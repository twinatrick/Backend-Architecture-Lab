package com.example.BackendArchitectureLab.DataAccess.Impl;

import com.example.BackendArchitectureLab.DataAccess.IApiUsageLogDataAccess;
import com.example.BackendArchitectureLab.Dto.Query.ApiUsageSearchQuery;
import com.example.BackendArchitectureLab.Entity.ApiUsageLog;
import com.example.BackendArchitectureLab.Repository.ApiUsageLogRepository;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * IApiUsageLogDataAccess 實作。
 * 委派 ApiUsageLogRepository 執行資料存取。
 */
@Component
@RequiredArgsConstructor
public class ApiUsageLogDataAccessImpl implements IApiUsageLogDataAccess {

    private final ApiUsageLogRepository apiUsageLogRepository;

    @Override
    public ApiUsageLog save(ApiUsageLog log) {
        return apiUsageLogRepository.save(log);
    }

    @Override
    public List<ApiUsageLog> findByServiceAndCreatedTimeBetween(String service, Date start, Date end) {
        return apiUsageLogRepository.findByServiceAndCreatedTimeBetweenOrderByCreatedTimeDesc(service, start, end);
    }

    @Override
    public List<ApiUsageLog> findByCreatedTimeBetween(Date start, Date end) {
        return apiUsageLogRepository.findByCreatedTimeBetweenOrderByCreatedTimeDesc(start, end);
    }

    @Override
    public Page<ApiUsageLog> search(ApiUsageSearchQuery query) {
        int safePage = Math.max(0, query.getPage());
        int safeSize = Math.max(1, Math.min(query.getSize(), 100));
        Sort sort = Sort.by(
                "asc".equalsIgnoreCase(query.getNormalizedSortDir())
                        ? Sort.Direction.ASC
                        : Sort.Direction.DESC,
                query.getSortBy()
        );
        PageRequest pageRequest = PageRequest.of(safePage, safeSize, sort);
        Specification<ApiUsageLog> spec = (root, cq, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (query.getStart() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdTime"), query.getStart()));
            }
            if (query.getEnd() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdTime"), query.getEnd()));
            }
            if (query.getService() != null && !query.getService().isBlank()) {
                predicates.add(cb.equal(root.get("service"), query.getService().trim()));
            }
            if (query.getCallType() != null && !query.getCallType().isBlank()) {
                predicates.add(cb.equal(root.get("callType"), query.getCallType().trim()));
            }
            if (query.getUserId() != null && !query.getUserId().isBlank()) {
                predicates.add(cb.equal(root.get("userId"), query.getUserId().trim()));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
        return apiUsageLogRepository.findAll(spec, pageRequest);
    }

    @Override
    public Page<ApiUsageLog> findAllPaged(Pageable pageable) {
        return apiUsageLogRepository.findAll(pageable);
    }

    @Override
    public long countInRange(Date start, Date end, String service) {
        String normalizedService = (service != null && !service.isBlank()) ? service.trim() : null;
        return apiUsageLogRepository.countInRange(start, end, normalizedService);
    }

    @Override
    public BigDecimal sumEstimatedCostInRange(Date start, Date end, String service) {
        String normalizedService = (service != null && !service.isBlank()) ? service.trim() : null;
        BigDecimal sum = apiUsageLogRepository.sumEstimatedCostInRange(start, end, normalizedService);
        return sum != null ? sum : BigDecimal.ZERO;
    }

    @Override
    public long sumInputAmountInRange(Date start, Date end, String service) {
        String normalizedService = (service != null && !service.isBlank()) ? service.trim() : null;
        return apiUsageLogRepository.sumInputAmountInRange(start, end, normalizedService);
    }
}
