package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Dto.Query.AlertCheckLimitSearchQuery;
import com.example.BackendArchitectureLab.Dto.Request.CreateAlertCheckLimitRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateAlertCheckLimitRequest;
import com.example.BackendArchitectureLab.Util.CacheExecutor;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Service.Impl.AlertCheckLimitService;
import com.example.BackendArchitectureLab.DataAccess.IAlertCheckLimitDataAccess;
import com.example.BackendArchitectureLab.Exception.AppException;
import com.example.BackendArchitectureLab.Mapper.AlertCheckLimitMapper;
import com.example.BackendArchitectureLab.Vo.AlertCheckLimitVo;
import com.example.BackendArchitectureLab.Entity.AlertCheckLimit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;
import reactor.test.StepVerifier;

import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.example.BackendArchitectureLab.Util.TransactionExecutor;

/**
 * Unit tests for AlertCheckLimitService.
 * Uses Mockito to mock DataAccess dependencies.
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AlertCheckLimitServiceTest {

    @Mock
    private TransactionExecutor transactionExecutor;

    @Mock
    private IAlertCheckLimitDataAccess alertCheckLimitDataAccess;

    @Mock
    private AlertCheckLimitMapper alertCheckLimitMapper;

    @Mock
    private CacheExecutor cacheExecutor;

    @InjectMocks
    private AlertCheckLimitService alertCheckLimitService;

    private AlertCheckLimit existingLimit;

    @BeforeEach
    void setUp() {
        lenient().when(transactionExecutor.executeReadOnly(any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(0);
            return supplier.get();
        });
        lenient().when(transactionExecutor.executeWritable(any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(0);
            return supplier.get();
        });

        existingLimit = new AlertCheckLimit();
        existingLimit.setId(UUID.randomUUID());
        existingLimit.setTableName("aquark_data");
        existingLimit.setColumnName("rain_d");
        existingLimit.setLimitValue(10.5);

        when(alertCheckLimitMapper.toVo(any(AlertCheckLimit.class))).thenAnswer(invocation -> {
            AlertCheckLimit limit = invocation.getArgument(0);
            AlertCheckLimitVo vo = new AlertCheckLimitVo(limit.getId(), limit.getTableName(), limit.getColumnName(), limit.getLimitValue());
            return vo;
        });
    }

    @Test
    void testGetLimit_NotFound() {
        when(alertCheckLimitDataAccess.findByTableNameAndColumnName("aquark_data", "rain_d"))
                .thenReturn(List.of());

        AlertCheckLimitVo result = alertCheckLimitService.getLimit("aquark_data", "rain_d");

        assertNull(result);
        verify(alertCheckLimitDataAccess, times(1))
                .findByTableNameAndColumnName("aquark_data", "rain_d");
    }

    @Test
    void testGetLimit_Found() {
        AlertCheckLimit other = new AlertCheckLimit();
        other.setId(UUID.randomUUID());
        when(alertCheckLimitDataAccess.findByTableNameAndColumnName("aquark_data", "rain_d"))
                .thenReturn(List.of(existingLimit, other));

        AlertCheckLimitVo result = alertCheckLimitService.getLimit("aquark_data", "rain_d");

        assertNotNull(result);
        assertEquals(existingLimit.getId(), result.getId());
    }

    @Test
    void testInsertLimit_NewLimit() {
        when(alertCheckLimitDataAccess.findByTableNameAndColumnName("aquark_data", "rain_d"))
                .thenReturn(List.of());
        when(alertCheckLimitDataAccess.save(any(AlertCheckLimit.class))).thenAnswer(invocation -> {
            AlertCheckLimit saved = invocation.getArgument(0);
            saved.setId(UUID.randomUUID());
            return saved;
        });

        AlertCheckLimitVo result = alertCheckLimitService.insertLimit("aquark_data", "rain_d", 12.3);

        assertNotNull(result);
        assertEquals("aquark_data", result.getTableName());
        assertEquals("rain_d", result.getColumnName());
        assertEquals(12.3, result.getLimitValue());
        verify(alertCheckLimitDataAccess, times(1)).save(any(AlertCheckLimit.class));
    }

    @Test
    void testInsertLimit_ExistingLimit() {
        when(alertCheckLimitDataAccess.findByTableNameAndColumnName("aquark_data", "rain_d"))
                .thenReturn(List.of(existingLimit));
        when(alertCheckLimitDataAccess.save(any(AlertCheckLimit.class))).thenAnswer(invocation -> invocation.getArgument(0));

        AlertCheckLimitVo result = alertCheckLimitService.insertLimit("aquark_data", "rain_d", 99.9);

        ArgumentCaptor<AlertCheckLimit> captor = ArgumentCaptor.forClass(AlertCheckLimit.class);
        verify(alertCheckLimitDataAccess).save(captor.capture());

        AlertCheckLimit saved = captor.getValue();
        assertEquals(existingLimit.getId(), saved.getId());
        assertEquals(99.9, saved.getLimitValue());
        assertEquals(saved.getId(), result.getId());
    }

    @Test
    void testAddLimit_RequiresExplicitLimitValueAndUpsertsExisting() {
        when(alertCheckLimitDataAccess.findByTableNameAndColumnName("aquark_data", "rain_d"))
                .thenReturn(List.of(existingLimit));
        when(alertCheckLimitDataAccess.save(any(AlertCheckLimit.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CreateAlertCheckLimitRequest request = new CreateAlertCheckLimitRequest();
        request.setTableName("aquark_data");
        request.setColumnName("rain_d");
        request.setLimitValue(0.0);

        AlertCheckLimitVo result = alertCheckLimitService.addLimit(request);

        assertEquals(existingLimit.getId(), result.getId());
        assertEquals(0.0, result.getLimitValue());

        CreateAlertCheckLimitRequest missingValue = new CreateAlertCheckLimitRequest();
        missingValue.setTableName("aquark_data");
        missingValue.setColumnName("rain_d");
        assertThrows(IllegalArgumentException.class, () -> alertCheckLimitService.addLimit(missingValue));
    }

    @Test
    void testUpdate() {
        existingLimit.setCreatedBy("admin");
        when(alertCheckLimitDataAccess.findById(existingLimit.getId()))
                .thenReturn(Optional.of(existingLimit));
        when(alertCheckLimitDataAccess.save(any(AlertCheckLimit.class))).thenAnswer(invocation -> invocation.getArgument(0));

        UpdateAlertCheckLimitRequest request = new UpdateAlertCheckLimitRequest();
        request.setTableName("aquark_data");
        request.setColumnName("temperature");
        request.setLimitValue(22.2);

        AlertCheckLimitVo result = alertCheckLimitService.updateLimit(existingLimit.getId(), request);

        assertEquals(22.2, result.getLimitValue());
        assertEquals("temperature", result.getColumnName());
        assertEquals("admin", existingLimit.getCreatedBy());
        verify(alertCheckLimitDataAccess, times(1)).save(existingLimit);
        verify(cacheExecutor).evict("alertCheckLimit", "aquark_data.rain_d");
    }

    @Test
    void testUpdate_NotFound() {
        UUID missingId = UUID.randomUUID();
        when(alertCheckLimitDataAccess.findById(missingId)).thenReturn(Optional.empty());
        UpdateAlertCheckLimitRequest request = new UpdateAlertCheckLimitRequest();
        request.setTableName("aquark_data");
        request.setColumnName("rain_d");
        request.setLimitValue(15.0);

        AppException ex = assertThrows(AppException.class, () -> alertCheckLimitService.updateLimit(missingId, request));
        assertEquals(404, ex.getHttpStatus());
        verify(alertCheckLimitDataAccess, never()).save(any());
    }

    @Test
    void testGetLimit_All() {
        when(alertCheckLimitDataAccess.findAll()).thenReturn(List.of(existingLimit));

        List<AlertCheckLimitVo> result = alertCheckLimitService.getLimit();

        assertEquals(1, result.size());
        assertEquals(existingLimit.getId(), result.getFirst().getId());
    }

    @Test
    void testDeleteLimit() {
        when(alertCheckLimitDataAccess.findById(existingLimit.getId()))
                .thenReturn(Optional.of(existingLimit));

        alertCheckLimitService.deleteLimit(existingLimit.getId());

        verify(alertCheckLimitDataAccess, times(1)).delete(existingLimit);
        verify(cacheExecutor).evict("alertCheckLimit", "aquark_data.rain_d");
    }

    @Test
    void testDeleteLimit_NotFound() {
        UUID missingId = UUID.randomUUID();
        when(alertCheckLimitDataAccess.findById(missingId)).thenReturn(Optional.empty());

        AppException ex = assertThrows(AppException.class, () -> alertCheckLimitService.deleteLimit(missingId));
        assertEquals(404, ex.getHttpStatus());
        verify(alertCheckLimitDataAccess, never()).delete(any());
    }

    @Test
    void testSearchAlertCheckLimits_Success() {
        // Arrange
        AlertCheckLimitSearchQuery query = new AlertCheckLimitSearchQuery();
        query.setPage(0);
        query.setSize(20);
        query.setSortBy("createdTime");
        query.setSortDir("desc");
        query.setTableName("aquark_data");

        List<AlertCheckLimit> limits = List.of(existingLimit);
        Page<AlertCheckLimit> limitPage = new PageImpl<>(limits, PageRequest.of(0, 20), 1);

        when(alertCheckLimitDataAccess.searchAlertCheckLimits(any(AlertCheckLimitSearchQuery.class)))
                .thenReturn(limitPage);

        // Act
        PageResult<AlertCheckLimitVo> result = alertCheckLimitService.searchAlertCheckLimits(query);

        // Assert
        assertNotNull(result);
        assertEquals(1, result.getContent().size());
        assertEquals(1L, result.getTotalElements());
        assertEquals("aquark_data", result.getContent().get(0).getTableName());
        verify(alertCheckLimitDataAccess).searchAlertCheckLimits(any(AlertCheckLimitSearchQuery.class));
    }

    @Test
    void testSearchAlertCheckLimits_WithLimitValueRange() {
        // Arrange
        AlertCheckLimitSearchQuery query = new AlertCheckLimitSearchQuery();
        query.setPage(0);
        query.setSize(20);
        query.setSortBy("limitValue");
        query.setSortDir("asc");
        query.setLimitValueMin(5.0);
        query.setLimitValueMax(15.0);

        AlertCheckLimit limit1 = new AlertCheckLimit();
        limit1.setId(UUID.randomUUID());
        limit1.setTableName("aquark_data");
        limit1.setColumnName("rain_d");
        limit1.setLimitValue(10.5);

        AlertCheckLimit limit2 = new AlertCheckLimit();
        limit2.setId(UUID.randomUUID());
        limit2.setTableName("aquark_data");
        limit2.setColumnName("temp_avg");
        limit2.setLimitValue(8.0);

        List<AlertCheckLimit> limits = List.of(limit1, limit2);
        Page<AlertCheckLimit> limitPage = new PageImpl<>(limits, PageRequest.of(0, 20), 2);

        when(alertCheckLimitDataAccess.searchAlertCheckLimits(any(AlertCheckLimitSearchQuery.class)))
                .thenReturn(limitPage);

        // Act
        PageResult<AlertCheckLimitVo> result = alertCheckLimitService.searchAlertCheckLimits(query);

        // Assert
        assertNotNull(result);
        assertEquals(2, result.getContent().size());
        assertEquals(2L, result.getTotalElements());
        verify(alertCheckLimitDataAccess).searchAlertCheckLimits(any(AlertCheckLimitSearchQuery.class));
    }

    @Test
    void testSearchAlertCheckLimits_InvalidSortField() {
        // Arrange
        AlertCheckLimitSearchQuery query = new AlertCheckLimitSearchQuery();
        query.setPage(0);
        query.setSize(20);
        query.setSortBy("invalidField");
        query.setSortDir("desc");

        // Act & Assert
        assertThrows(AppException.class, () -> alertCheckLimitService.searchAlertCheckLimits(query));
    }

    @Test
    void testSearchAlertCheckLimits_InvalidSortDirection() {
        // Arrange
        AlertCheckLimitSearchQuery query = new AlertCheckLimitSearchQuery();
        query.setPage(0);
        query.setSize(20);
        query.setSortBy("createdTime");
        query.setSortDir("invalid");

        // Act & Assert
        assertThrows(AppException.class, () -> alertCheckLimitService.searchAlertCheckLimits(query));
    }

    @Test
    void testSearchAlertCheckLimits_EmptyResult() {
        // Arrange
        AlertCheckLimitSearchQuery query = new AlertCheckLimitSearchQuery();
        query.setPage(0);
        query.setSize(20);
        query.setSortBy("createdTime");
        query.setSortDir("desc");
        query.setTableName("non_existent");

        Page<AlertCheckLimit> emptyPage = new PageImpl<>(Collections.emptyList(), PageRequest.of(0, 20), 0);

        when(alertCheckLimitDataAccess.searchAlertCheckLimits(any(AlertCheckLimitSearchQuery.class)))
                .thenReturn(emptyPage);

        // Act
        PageResult<AlertCheckLimitVo> result = alertCheckLimitService.searchAlertCheckLimits(query);

        // Assert
        assertNotNull(result);
        assertEquals(0, result.getContent().size());
        assertEquals(0L, result.getTotalElements());
    }

    @Test
    @DisplayName("streamAlertCheckLimitsChunked 應正確分塊串流並在最後發送 complete 事件")
    void testStreamAlertCheckLimitsChunked_Success() {
        AlertCheckLimit entity = new AlertCheckLimit();
        entity.setId(UUID.randomUUID());
        AlertCheckLimitVo vo = new AlertCheckLimitVo();

        Page<AlertCheckLimit> page0 = new PageImpl<>(List.of(entity), PageRequest.of(0, 10), 1);
        when(alertCheckLimitDataAccess.findAllPaged(any())).thenReturn(page0);
        when(alertCheckLimitMapper.toVo(entity)).thenReturn(vo);

        Flux<ServerSentEvent<List<AlertCheckLimitVo>>> flux = alertCheckLimitService.streamAlertCheckLimitsChunked(10);

        StepVerifier.create(flux)
                .expectNextMatches(sse -> "chunk".equals(sse.event()) && sse.data() != null && sse.data().size() == 1)
                .expectNextMatches(sse -> "complete".equals(sse.event()))
                .verifyComplete();
    }

    @Test
    @DisplayName("streamAlertCheckLimitsChunked 當資料為空時應直接發送 complete 事件")
    void testStreamAlertCheckLimitsChunked_Empty() {
        Page<AlertCheckLimit> emptyPage = new PageImpl<>(Collections.emptyList(), PageRequest.of(0, 10), 0);
        when(alertCheckLimitDataAccess.findAllPaged(any())).thenReturn(emptyPage);

        Flux<ServerSentEvent<List<AlertCheckLimitVo>>> flux = alertCheckLimitService.streamAlertCheckLimitsChunked(10);

        StepVerifier.create(flux)
                .expectNextMatches(sse -> "complete".equals(sse.event()))
                .verifyComplete();
    }

    @Test
    @DisplayName("streamAlertCheckLimitsChunked 當底層異常時應發送 error 事件並終止")
    void testStreamAlertCheckLimitsChunked_Error() {
        when(alertCheckLimitDataAccess.findAllPaged(any())).thenThrow(new RuntimeException("DB Connection failed"));

        Flux<ServerSentEvent<List<AlertCheckLimitVo>>> flux = alertCheckLimitService.streamAlertCheckLimitsChunked(10);

        StepVerifier.create(flux)
                .expectNextMatches(sse -> "error".equals(sse.event()))
                .verifyComplete();
    }
}
