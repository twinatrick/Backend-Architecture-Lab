package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Aop.LocalPermissionValidator;
import com.example.BackendArchitectureLab.Aop.PermissionCheck;
import com.example.BackendArchitectureLab.Config.ApiResolverWebMvcConfig;
import com.example.BackendArchitectureLab.Controller.AquarkDataController;
import com.example.BackendArchitectureLab.DataAccess.IAquarkDataDataAccess;
import com.example.BackendArchitectureLab.Entity.AquarkData;
import com.example.BackendArchitectureLab.Exception.GlobalExceptionHandler;
import com.example.BackendArchitectureLab.Mapper.AquarkDataMapper;
import com.example.BackendArchitectureLab.Security.IgnoreUrlsProvider;
import com.example.BackendArchitectureLab.Security.JwtAuthenticationToken;
import com.example.BackendArchitectureLab.Security.JwtSecurityConfig;
import com.example.BackendArchitectureLab.Service.IAquarkDataCommandService;
import com.example.BackendArchitectureLab.Service.IAquarkDataQueryService;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import com.example.BackendArchitectureLab.Vo.AquarkUse.AquarkDataRaw;
import com.example.BackendArchitectureLab.Vo.AquarkUse.AverageAquark;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.http.MediaType;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AquarkResilienceContractTest {

    private static final String TEST_JWT_SECRET = "aquark-contract-test-secret-key-at-least-32-bytes-long";

    @Configuration
    @EnableCaching
    static class AquarkCacheTestConfig {
        @Bean
        CacheManager cacheManager() {
            return new ConcurrentMapCacheManager("aquarkData", "aquarkAverages");
        }

        @Bean
        IAquarkDataDataAccess aquarkDataDataAccess() {
            return mock(IAquarkDataDataAccess.class);
        }

        @Bean
        AquarkDataMapper aquarkDataMapper() {
            return Mappers.getMapper(AquarkDataMapper.class);
        }

        @Bean
        TransactionExecutor transactionExecutor() {
            TransactionExecutor executor = mock(TransactionExecutor.class);
            when(executor.executeReadOnly(any())).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(0)).get());
            when(executor.executeWritable(any())).thenAnswer(inv -> ((Supplier<?>) inv.getArgument(0)).get());
            return executor;
        }

        @Bean
        IAquarkDataQueryService aquarkDataQueryService(
                TransactionExecutor transactionExecutor,
                IAquarkDataDataAccess aquarkDataDataAccess,
                AquarkDataMapper aquarkDataMapper) {
            return new AquarkDataQueryService(transactionExecutor, aquarkDataDataAccess, aquarkDataMapper);
        }

        @Bean
        IAquarkDataCommandService aquarkDataCommandService(
                IAquarkDataDataAccess aquarkDataDataAccess,
                AquarkDataMapper aquarkDataMapper) {
            return new AquarkDataCommandService(aquarkDataDataAccess, aquarkDataMapper);
        }
    }

    @Configuration
    @EnableWebMvc
    @EnableAspectJAutoProxy
    static class AquarkSecurityMvcConfig {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper().findAndRegisterModules();
        }
    }

    @Test
    void averageAquarkCacheHitsAndEvictsImmediatelyUponSingleOrBatchWrite() {
        new ApplicationContextRunner()
                .withUserConfiguration(AquarkCacheTestConfig.class)
                .run(context -> {
                    IAquarkDataQueryService queryService = context.getBean(IAquarkDataQueryService.class);
                    IAquarkDataCommandService commandService = context.getBean(IAquarkDataCommandService.class);
                    IAquarkDataDataAccess dataAccess = context.getBean(IAquarkDataDataAccess.class);

                    Date start = Date.from(Instant.parse("2024-07-01T00:00:00Z"));
                    Date end = Date.from(Instant.parse("2024-07-02T00:00:00Z"));

                    assertThrows(IllegalArgumentException.class, () -> queryService.getAverageAquark(null, end));
                    assertThrows(IllegalArgumentException.class, () -> queryService.getAverageAquark(end, start));
                    verifyNoInteractions(dataAccess);

                    AquarkData initial = new AquarkData();
                    initial.setId(UUID.randomUUID());
                    initial.setStation_id("ST-1");
                    initial.setTrans_time(Date.from(Instant.parse("2024-07-01T06:00:00Z")));
                    initial.setTemperature(24.0f);

                    AquarkData updated = new AquarkData();
                    updated.setId(UUID.randomUUID());
                    updated.setStation_id("ST-1");
                    updated.setTrans_time(Date.from(Instant.parse("2024-07-01T06:00:00Z")));
                    updated.setTemperature(30.0f);

                    when(dataAccess.findByCriteria(any()))
                            .thenReturn(List.of(initial))
                            .thenReturn(List.of(updated));
                    when(dataAccess.findByStationIdAndTransTime(any(), any())).thenReturn(List.of());
                    when(dataAccess.save(any(AquarkData.class))).thenAnswer(inv -> inv.getArgument(0));

                    List<AverageAquark> firstRead = queryService.getAverageAquark(start, end);
                    List<AverageAquark> cachedRead = queryService.getAverageAquark(start, end);
                    assertEquals(24.0f, firstRead.getFirst().getTemperature());
                    assertEquals(24.0f, cachedRead.getFirst().getTemperature());
                    verify(dataAccess, times(1)).findByCriteria(any());

                    AquarkDataRaw incoming = new AquarkDataRaw();
                    incoming.setStation_id("ST-1");
                    incoming.setTrans_time(Date.from(Instant.parse("2024-07-01T08:00:00Z")));
                    incoming.setTemperature(30.0f);
                    commandService.insertAquarkData(incoming);

                    List<AverageAquark> afterWrite = queryService.getAverageAquark(start, end);
                    assertEquals(30.0f, afterWrite.getFirst().getTemperature());
                    verify(dataAccess, times(2)).findByCriteria(any());
                });
    }

    @Test
    void aquarkColumnsAndAveragesEnforceViewPermissionAndFilterWhitelistOverHttp() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
                .withUserConfiguration(
                        AquarkSecurityMvcConfig.class,
                        JwtSecurityConfig.class,
                        IgnoreUrlsProvider.class,
                        PermissionCheck.class,
                        ApiResolverWebMvcConfig.class,
                        GlobalExceptionHandler.class,
                        AquarkDataController.class
                )
                .withBean(LocalPermissionValidator.class, () -> mock(LocalPermissionValidator.class))
                .withBean(IAquarkDataQueryService.class, () -> new AquarkDataQueryService(
                        mock(TransactionExecutor.class),
                        mock(IAquarkDataDataAccess.class),
                        Mappers.getMapper(AquarkDataMapper.class)))
                .withPropertyValues(
                        "spring.application.name=alert-service",
                        "jwt.secret.use=" + TEST_JWT_SECRET)
                .run(context -> {
                    FilterChainProxy securityFilterChain = context.getBean(FilterChainProxy.class);
                    MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(context)
                            .addFilters(securityFilterChain)
                            .build();
                    JwtAuthenticationToken jwt = context.getBean(JwtAuthenticationToken.class);
                    LocalPermissionValidator validator = context.getBean(LocalPermissionValidator.class);
                    String email = "viewer@example.com";
                    String token = jwt.generateJWT(email);

                    mockMvc.perform(post("/aquarkData/averages")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"start\":\"2024-07-01T00:00:00Z\",\"end\":\"2024-07-02T00:00:00Z\"}"))
                            .andExpect(status().isUnauthorized());

                    when(validator.validate(email, "Alert", "AquarkData", "View")).thenReturn(false);
                    mockMvc.perform(post("/aquarkData/averages")
                                    .header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"start\":\"2024-07-01T00:00:00Z\",\"end\":\"2024-07-02T00:00:00Z\"}"))
                            .andExpect(status().isForbidden());

                    when(validator.validate(email, "Alert", "AquarkData", "View")).thenReturn(true);
                    mockMvc.perform(get("/aquarkData/columns")
                                    .header("Authorization", "Bearer " + token))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.code").value(200))
                            .andExpect(jsonPath("$.data[0]").value("station_id"));

                    mockMvc.perform(post("/aquarkData/search")
                                    .header("Authorization", "Bearer " + token)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"filters\":[{\"columnName\":\"createdBy\",\"type\":0,\"equal\":true,\"stringValue\":\"admin\"}]}"))
                            .andExpect(status().isBadRequest())
                            .andExpect(jsonPath("$.errorType").value("VALIDATION_ERROR"));
                });
    }
}
