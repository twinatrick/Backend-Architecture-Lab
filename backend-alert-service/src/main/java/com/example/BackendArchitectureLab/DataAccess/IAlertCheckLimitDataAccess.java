package com.example.BackendArchitectureLab.DataAccess;

import com.example.BackendArchitectureLab.Dto.Query.AlertCheckLimitSearchQuery;
import com.example.BackendArchitectureLab.Entity.AlertCheckLimit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Data access interface for AlertCheckLimit entity operations.
 * Abstracts AlertCheckLimitRepository operations for service layer.
 */
public interface IAlertCheckLimitDataAccess {

    /**
     * Find alert check limit by ID.
     *
     * @param id limit UUID
     * @return optional containing matching limit if found
     */
    Optional<AlertCheckLimit> findById(UUID id);

    /**
     * Batch find alert check limits by IDs.
     *
     * @param ids list of limit UUIDs
     * @return list of matching limits
     */
    List<AlertCheckLimit> findAllById(List<UUID> ids);

    /**
     * Find all alert check limits.
     *
     * @return list of all alert check limits
     */
    List<AlertCheckLimit> findAll();

    /**
     * Find alert check limits by table and column.
     *
     * @param tableName table name
     * @param columnName column name
     * @return list of matching limits
     */
    List<AlertCheckLimit> findByTableNameAndColumnName(String tableName, String columnName);

    /**
     * 依資料表名稱批次取得所有告警門檻設定。
     *
     * @param tableName 資料表名稱
     * @return 該表所有欄位門檻清單
     */
    List<AlertCheckLimit> findByTableName(String tableName);

    /**
     * Save an alert check limit.
     *
     * @param alertCheckLimit limit to save
     * @return saved entity
     */
    AlertCheckLimit save(AlertCheckLimit alertCheckLimit);

    /**
     * Delete an alert check limit.
     *
     * @param alertCheckLimit limit to delete
     */
    void delete(AlertCheckLimit alertCheckLimit);
    
    /**
     * 搜尋告警檢查限制（支援分頁與條件查詢）
     *
     * @param query 搜尋查詢參數
     * @return 分頁結果
     */
    Page<AlertCheckLimit> searchAlertCheckLimits(AlertCheckLimitSearchQuery query);

    /**
     * 分頁查詢告警檢查限制（供分塊串流使用）
     *
     * @param pageable 分頁與排序參數
     * @return 分頁結果
     */
    Page<AlertCheckLimit> findAllPaged(Pageable pageable);
}
