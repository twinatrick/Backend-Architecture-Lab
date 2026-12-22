package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.DataAccess.IAlertCheckLimitDataAccess;
import com.example.BackendArchitectureLab.Dto.Request.CreateAlertCheckLimitRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateAlertCheckLimitRequest;
import com.example.BackendArchitectureLab.Entity.AlertCheckLimit;
import com.example.BackendArchitectureLab.Mapper.AlertCheckLimitMapper;
import com.example.BackendArchitectureLab.Service.IAlertCheckLimitService;
import com.example.BackendArchitectureLab.Util.CacheExecutor;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import com.example.BackendArchitectureLab.Vo.AlertCheckLimitVo;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AlertCheckLimitCacheContractTest {

    @Configuration(proxyBeanMethods = false)
    @EnableCaching
    @Import(AlertCheckLimitService.class)
    static class CacheTestConfiguration {
    }

    @Test
    void upsertRenameAndDeleteKeepIdAndColumnCachesConsistent() {
        IAlertCheckLimitDataAccess dataAccess = mock(IAlertCheckLimitDataAccess.class);
        TransactionExecutor transactionExecutor = mock(TransactionExecutor.class);
        when(transactionExecutor.executeReadOnly(any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(0);
            return supplier.get();
        });
        when(transactionExecutor.executeWritable(any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(0);
            return supplier.get();
        });

        UUID id = UUID.fromString("4e28569a-055e-459e-acd7-d76f014fd801");
        UUID unrelatedId = UUID.fromString("4e28569a-055e-459e-acd7-d76f014fd899");
        AlertCheckLimit stored = new AlertCheckLimit();
        stored.setId(id);
        stored.setTableName("aquark_data");
        stored.setColumnName("rain_d");
        stored.setLimitValue(10.0);

        when(dataAccess.findByTableNameAndColumnName("aquark_data", "rain_d")).thenReturn(List.of(stored));
        when(dataAccess.findById(id)).thenReturn(Optional.of(stored));
        when(dataAccess.save(any(AlertCheckLimit.class))).thenAnswer(invocation -> invocation.getArgument(0));

        CacheManager cacheManager = new ConcurrentMapCacheManager("alertCheckLimits", "alertCheckLimit");
        new ApplicationContextRunner()
                .withUserConfiguration(CacheTestConfiguration.class)
                .withBean(CacheManager.class, () -> cacheManager)
                .withBean(CacheExecutor.class, () -> new CacheExecutor(cacheManager))
                .withBean(TransactionExecutor.class, () -> transactionExecutor)
                .withBean(IAlertCheckLimitDataAccess.class, () -> dataAccess)
                .withBean(AlertCheckLimitMapper.class, () -> Mappers.getMapper(AlertCheckLimitMapper.class))
                .run(context -> {
                    IAlertCheckLimitService service = context.getBean(IAlertCheckLimitService.class);
                    Cache idCache = cacheManager.getCache("alertCheckLimits");
                    Cache columnCache = cacheManager.getCache("alertCheckLimit");
                    assertThat(idCache).isNotNull();
                    assertThat(columnCache).isNotNull();

                    idCache.put(id, new AlertCheckLimitVo(id, "aquark_data", "rain_d", 10.0));
                    idCache.put(unrelatedId, new AlertCheckLimitVo(unrelatedId, "aquark_data", "v1", 5.0));
                    columnCache.put("aquark_data.rain_d", new AlertCheckLimitVo(id, "aquark_data", "rain_d", 10.0));
                    columnCache.put("aquark_data.v1", new AlertCheckLimitVo(unrelatedId, "aquark_data", "v1", 5.0));

                    CreateAlertCheckLimitRequest upsert = new CreateAlertCheckLimitRequest();
                    upsert.setTableName("aquark_data");
                    upsert.setColumnName("rain_d");
                    upsert.setLimitValue(30.0);
                    service.addLimit(upsert);

                    assertThat(idCache.get(id, AlertCheckLimitVo.class).getLimitValue()).isEqualTo(30.0);
                    assertThat(columnCache.get("aquark_data.rain_d", AlertCheckLimitVo.class).getLimitValue()).isEqualTo(30.0);

                    UpdateAlertCheckLimitRequest rename = new UpdateAlertCheckLimitRequest();
                    rename.setTableName("aquark_data");
                    rename.setColumnName("temperature");
                    rename.setLimitValue(40.0);
                    columnCache.put("aquark_data.temperature", new AlertCheckLimitVo(id, "aquark_data", "temperature", 99.0));
                    service.updateLimit(id, rename);

                    assertThat(idCache.get(id)).isNull();
                    assertThat(columnCache.get("aquark_data.rain_d")).isNull();
                    assertThat(columnCache.get("aquark_data.temperature")).isNull();
                    assertThat(idCache.get(unrelatedId)).isNotNull();
                    assertThat(columnCache.get("aquark_data.v1")).isNotNull();

                    idCache.put(id, new AlertCheckLimitVo(id, "aquark_data", "temperature", 40.0));
                    columnCache.put("aquark_data.temperature", new AlertCheckLimitVo(id, "aquark_data", "temperature", 40.0));
                    service.deleteLimit(id);

                    assertThat(idCache.get(id)).isNull();
                    assertThat(columnCache.get("aquark_data.temperature")).isNull();
                    assertThat(columnCache.get("aquark_data.v1")).isNotNull();
                });
    }
}
