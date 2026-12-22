package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Aop.LocalPermissionValidator;
import com.example.BackendArchitectureLab.Aop.PermissionCheck;
import com.example.BackendArchitectureLab.Config.ApiResolverWebMvcConfig;
import com.example.BackendArchitectureLab.DataAccess.IApiUsageLogDataAccess;
import com.example.BackendArchitectureLab.DataAccess.Impl.ApiUsageLogDataAccessImpl;
import com.example.BackendArchitectureLab.DataAccess.Impl.VoiceDiaryDataAccessImpl;
import com.example.BackendArchitectureLab.Dto.Query.ApiUsageSearchQuery;
import com.example.BackendArchitectureLab.Dto.Query.VoiceDiarySearchQuery;
import com.example.BackendArchitectureLab.Entity.ApiUsageLog;
import com.example.BackendArchitectureLab.Entity.VoiceDiary;
import com.example.BackendArchitectureLab.Exception.GlobalExceptionHandler;
import com.example.BackendArchitectureLab.Mapper.ApiUsageLogMapper;
import com.example.BackendArchitectureLab.Repository.ApiUsageLogRepository;
import com.example.BackendArchitectureLab.Repository.VoiceDiaryRepository;
import com.example.BackendArchitectureLab.Security.IgnoreUrlsProvider;
import com.example.BackendArchitectureLab.Security.JwtAuthenticationToken;
import com.example.BackendArchitectureLab.Security.JwtSecurityConfig;
import com.example.BackendArchitectureLab.Service.IApiUsageLogService;
import com.example.BackendArchitectureLab.Service.IVoiceDiaryCurrentUserService;
import com.example.BackendArchitectureLab.Service.Impl.ApiUsageLogService;
import com.example.BackendArchitectureLab.Util.TransactionExecutor;
import com.example.BackendArchitectureLab.Vo.ApiUsageLogVo;
import com.example.BackendArchitectureLab.Vo.ApiUsageSummaryVo;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.VoiceDiaryVo;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.math.BigDecimal;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DiaryAndUsageContractTest {

    private static final String TEST_JWT_SECRET = "0123456789abcdef0123456789abcdef0123456789abcdef";

    @Configuration
    @EnableWebMvc
    @EnableAspectJAutoProxy
    @Import({
            JwtSecurityConfig.class,
            IgnoreUrlsProvider.class,
            PermissionCheck.class,
            ApiResolverWebMvcConfig.class,
            GlobalExceptionHandler.class,
            DiaryController.class,
            UsageController.class
    })
    static class TestSecurityMvcConfig {
    }

    @Test
    @DisplayName("DATA-01 & DATA-02: UsageController 具備 ApiUsage/View 管理權限保護，且 Diary/Usage 查詢皆回傳 PageResult")
    void usageAndDiaryEndpointsEnforcePermissionsAndReturnBoundedPages() {
        LocalPermissionValidator permissionValidator = mock(LocalPermissionValidator.class);
        IApiUsageLogService usageService = mock(IApiUsageLogService.class);
        IVoiceDiaryCurrentUserService diaryService = mock(IVoiceDiaryCurrentUserService.class);

        String adminEmail = "admin@example.test";
        String memberEmail = "member@example.test";
        when(permissionValidator.validate(adminEmail, "ExternalApi", "ApiUsage", "View")).thenReturn(true);
        when(permissionValidator.validate(adminEmail, "ExternalApi", "Diary", "View")).thenReturn(true);
        when(permissionValidator.validate(memberEmail, "ExternalApi", "Diary", "View")).thenReturn(true);

        ApiUsageLogVo usageVo = new ApiUsageLogVo();
        usageVo.setService("STT");
        usageVo.setEstimatedCost(new BigDecimal("1.25"));
        when(usageService.searchUsageLogs(any(ApiUsageSearchQuery.class)))
                .thenReturn(PageResult.<ApiUsageLogVo>builder()
                        .content(List.of(usageVo))
                        .currentPage(0)
                        .pageSize(20)
                        .totalElements(1L)
                        .totalPages(1)
                        .build());
        when(usageService.getSummary(any(), any(), any()))
                .thenReturn(ApiUsageSummaryVo.builder()
                        .totalCalls(5L)
                        .totalCost(new BigDecimal("3.75"))
                        .totalInput(120L)
                        .build());

        VoiceDiaryVo diaryVo = VoiceDiaryVo.builder()
                .id(UUID.randomUUID())
                .userId(memberEmail)
                .content("今日日記")
                .build();
        when(diaryService.searchCurrentUserDiaries(eq(memberEmail), any(VoiceDiarySearchQuery.class)))
                .thenReturn(PageResult.<VoiceDiaryVo>builder()
                        .content(List.of(diaryVo))
                        .currentPage(0)
                        .pageSize(20)
                        .totalElements(1L)
                        .totalPages(1)
                        .build());

        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
                .withUserConfiguration(TestSecurityMvcConfig.class)
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(LocalPermissionValidator.class, () -> permissionValidator)
                .withBean(IApiUsageLogService.class, () -> usageService)
                .withBean(IVoiceDiaryCurrentUserService.class, () -> diaryService)
                .withPropertyValues(
                        "spring.application.name=external-api-service",
                        "jwt.secret.use=" + TEST_JWT_SECRET)
                .run(context -> {
                    FilterChainProxy securityFilterChain = context.getBean(FilterChainProxy.class);
                    JwtAuthenticationToken jwtUtil = context.getBean(JwtAuthenticationToken.class);
                    MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(context)
                            .addFilters(securityFilterChain)
                            .build();

                    String adminToken = "Bearer " + jwtUtil.generateJWT(adminEmail);
                    String memberToken = "Bearer " + jwtUtil.generateJWT(memberEmail);

                    // 未登入 -> 401
                    mockMvc.perform(post("/external/usage/search")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{}"))
                            .andExpect(status().isUnauthorized());

                    // 一般使用者無 ApiUsage/View -> 403
                    mockMvc.perform(post("/external/usage/search")
                                    .header(HttpHeaders.AUTHORIZATION, memberToken)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{}"))
                            .andExpect(status().isForbidden());
                    mockMvc.perform(get("/external/usage/summary")
                                    .header(HttpHeaders.AUTHORIZATION, memberToken)
                                    .param("start", "2026-12-01T00:00:00Z")
                                    .param("end", "2026-12-02T00:00:00Z"))
                            .andExpect(status().isForbidden());
                    verifyNoInteractions(usageService);

                    // 管理員可分頁查詢與取得彙總
                    mockMvc.perform(post("/external/usage/search")
                                    .header(HttpHeaders.AUTHORIZATION, adminToken)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"page\":0,\"size\":20}"))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.code").value("200"))
                            .andExpect(jsonPath("$.data.content[0].service").value("STT"))
                            .andExpect(jsonPath("$.data.totalElements").value(1));

                    mockMvc.perform(get("/external/usage/summary")
                                    .header(HttpHeaders.AUTHORIZATION, adminToken)
                                    .param("start", "2026-12-01T00:00:00Z")
                                    .param("end", "2026-12-02T00:00:00Z"))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.data.totalCalls").value(5))
                            .andExpect(jsonPath("$.data.totalCost").value(3.75));

                    // 一般使用者可透過分頁查詢本人語音日記
                    mockMvc.perform(post("/external/diary/search")
                                    .header(HttpHeaders.AUTHORIZATION, memberToken)
                                    .param("userId", memberEmail)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("{\"page\":0,\"size\":20}"))
                            .andExpect(status().isOk())
                            .andExpect(jsonPath("$.code").value("200"))
                            .andExpect(jsonPath("$.data.content[0].content").value("今日日記"))
                            .andExpect(jsonPath("$.data.totalElements").value(1));
                });
    }

    @Test
    @DisplayName("DATA-01 & DATA-03: DataAccess 分頁大小強制夾限 <= 100，且 ApiUsageLogService 彙總走資料庫聚合")
    @SuppressWarnings("unchecked")
    void dataAccessEnforcesBoundedPageSizeAndServiceUsesDatabaseSideAggregation() {
        ApiUsageLogRepository usageRepository = mock(ApiUsageLogRepository.class);
        when(usageRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(new ApiUsageLog()), PageRequest.of(0, 100), 1));
        ApiUsageLogDataAccessImpl usageDataAccessImpl = new ApiUsageLogDataAccessImpl(usageRepository);

        ApiUsageSearchQuery oversizedUsage = new ApiUsageSearchQuery();
        oversizedUsage.setPage(-3);
        oversizedUsage.setSize(9999);
        usageDataAccessImpl.search(oversizedUsage);

        ArgumentCaptor<Pageable> usagePageable = ArgumentCaptor.forClass(Pageable.class);
        verify(usageRepository).findAll(any(Specification.class), usagePageable.capture());
        assertEquals(0, usagePageable.getValue().getPageNumber());
        assertEquals(100, usagePageable.getValue().getPageSize());

        VoiceDiaryRepository diaryRepository = mock(VoiceDiaryRepository.class);
        when(diaryRepository.findAll(any(Specification.class), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(new VoiceDiary()), PageRequest.of(0, 100), 1));
        VoiceDiaryDataAccessImpl diaryDataAccessImpl = new VoiceDiaryDataAccessImpl(diaryRepository);

        VoiceDiarySearchQuery oversizedDiary = new VoiceDiarySearchQuery();
        oversizedDiary.setPage(0);
        oversizedDiary.setSize(5000);
        diaryDataAccessImpl.searchByUserId("user-1", oversizedDiary);

        ArgumentCaptor<Pageable> diaryPageable = ArgumentCaptor.forClass(Pageable.class);
        verify(diaryRepository).findAll(any(Specification.class), diaryPageable.capture());
        assertEquals(100, diaryPageable.getValue().getPageSize());

        IApiUsageLogDataAccess usageDataAccess = mock(IApiUsageLogDataAccess.class);
        ApiUsageLogMapper usageMapper = mock(ApiUsageLogMapper.class);
        TransactionExecutor txExecutor = mock(TransactionExecutor.class);
        when(txExecutor.executeReadOnly(any())).thenAnswer(invocation -> {
            Supplier<?> supplier = invocation.getArgument(0);
            return supplier.get();
        });

        Date start = new Date(1_000L);
        Date end = new Date(2_000L);
        when(usageDataAccess.countInRange(start, end, "TTS")).thenReturn(42L);
        when(usageDataAccess.sumEstimatedCostInRange(start, end, "TTS")).thenReturn(new BigDecimal("9.80"));
        when(usageDataAccess.sumInputAmountInRange(start, end, "TTS")).thenReturn(640L);

        ApiUsageLogService usageService = new ApiUsageLogService(usageDataAccess, usageMapper, txExecutor);
        ApiUsageSummaryVo summary = usageService.getSummary(start, end, "TTS");
        assertEquals(42L, summary.getTotalCalls());
        assertEquals(new BigDecimal("9.80"), summary.getTotalCost());
        assertEquals(640L, summary.getTotalInput());
        verify(usageDataAccess).countInRange(start, end, "TTS");
        verify(usageDataAccess).sumEstimatedCostInRange(start, end, "TTS");
        verify(usageDataAccess).sumInputAmountInRange(start, end, "TTS");
    }
}
