package com.example.BackendArchitectureLab.DataAccess.Impl;

import com.example.BackendArchitectureLab.Dto.Query.AlertCheckLimitSearchQuery;
import com.example.BackendArchitectureLab.Repository.AlertCheckLimitRepository;
import com.example.BackendArchitectureLab.DataAccess.IAlertCheckLimitDataAccess;
import com.example.BackendArchitectureLab.DataAccess.specification.AlertCheckLimitSpecification;
import com.example.BackendArchitectureLab.Entity.AlertCheckLimit;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Implementation of IAlertCheckLimitDataAccess.
 * Delegates to Spring Data JPA AlertCheckLimitRepository.
 */
@Component
@RequiredArgsConstructor
public class AlertCheckLimitDataAccessImpl implements IAlertCheckLimitDataAccess {

    private final AlertCheckLimitRepository alertCheckLimitRepository;

    @Override
    public Optional<AlertCheckLimit> findById(UUID id) {
        return alertCheckLimitRepository.findById(id);
    }

    @Override
    public List<AlertCheckLimit> findAllById(List<UUID> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return alertCheckLimitRepository.findAllById(ids);
    }

    @Override
    public List<AlertCheckLimit> findAll() {
        return alertCheckLimitRepository.findAll();
    }

    @Override
    public List<AlertCheckLimit> findByTableNameAndColumnName(String tableName, String columnName) {
        return alertCheckLimitRepository.findAlertCheckLimitByTableNameAndColumnName(tableName, columnName);
    }

    @Override
    public List<AlertCheckLimit> findByTableName(String tableName) {
        if (tableName == null || tableName.isBlank()) {
            return List.of();
        }
        return alertCheckLimitRepository.findByTableName(tableName);
    }

    @Override
    public AlertCheckLimit save(AlertCheckLimit alertCheckLimit) {
        return alertCheckLimitRepository.save(alertCheckLimit);
    }

    @Override
    public void delete(AlertCheckLimit alertCheckLimit) {
        alertCheckLimitRepository.delete(alertCheckLimit);
    }
    
    @Override
    public Page<AlertCheckLimit> searchAlertCheckLimits(AlertCheckLimitSearchQuery query) {
        Sort sort = Sort.by(
            "asc".equalsIgnoreCase(query.getSortDir()) 
                ? Sort.Direction.ASC 
                : Sort.Direction.DESC,
            query.getSortBy()
        );
        
        PageRequest pageRequest = PageRequest.of(query.getPage(), query.getSize(), sort);
        
        return alertCheckLimitRepository.findAll(
            AlertCheckLimitSpecification.buildSpecification(query),
            pageRequest
        );
    }

    @Override
    public Page<AlertCheckLimit> findAllPaged(Pageable pageable) {
        return alertCheckLimitRepository.findAll(pageable);
    }
}
