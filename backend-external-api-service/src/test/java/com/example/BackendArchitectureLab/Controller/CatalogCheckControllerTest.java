package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Config.ApiPathArgumentResolver;
import com.example.BackendArchitectureLab.Config.ApiQueryArgumentResolver;
import com.example.BackendArchitectureLab.Config.ApiBodyArgumentResolver;
import com.example.BackendArchitectureLab.Dto.Query.CatalogCheckSearchQuery;
import com.example.BackendArchitectureLab.Exception.AppException;
import com.example.BackendArchitectureLab.Exception.GlobalExceptionHandler;
import com.example.BackendArchitectureLab.Service.ICatalogCheckCurrentUserService;
import com.example.BackendArchitectureLab.Vo.CatalogCheckReportVo;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.SpringValidatorAdapter;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CatalogCheckControllerTest {
    private ICatalogCheckCurrentUserService service;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        service = mock(ICatalogCheckCurrentUserService.class);
        SpringValidatorAdapter validator = new SpringValidatorAdapter(
                Validation.buildDefaultValidatorFactory().getValidator()
        );
        mvc = MockMvcBuilders.standaloneSetup(new CatalogCheckController(service))
                .setCustomArgumentResolvers(
                        new ApiPathArgumentResolver(),
                        new ApiQueryArgumentResolver(),
                        new ApiBodyArgumentResolver(new ObjectMapper(), validator)
                )
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void createGetSearchAndStreamUseSharedResolversAndEnvelope() throws Exception {
        CatalogCheckReportVo report = new CatalogCheckReportVo();
        UUID id = UUID.randomUUID();
        report.setId(id);
        when(service.create(any(), any(), eq("PURCHASE_COST"))).thenReturn(report);
        when(service.get(id.toString())).thenReturn(report);
        when(service.search(any(CatalogCheckSearchQuery.class))).thenReturn(
                PageResult.<CatalogCheckReportVo>builder().content(List.of(report)).totalElements(1L).build()
        );
        when(service.stream(250)).thenReturn(Flux.just(
                ServerSentEvent.<List<CatalogCheckReportVo>>builder().event("complete").data(List.of()).build()
        ));

        mvc.perform(multipart("/catalog-checks")
                        .file(new MockMultipartFile("baseline", "baseline.csv", "text/csv", new byte[]{1}))
                        .file(new MockMultipartFile("candidate", "candidate.csv", "text/csv", new byte[]{1}))
                        .param("priceType", "PURCHASE_COST"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/catalog-checks/" + id))
                .andExpect(jsonPath("$.code").value(201))
                .andExpect(jsonPath("$.data.id").value(id.toString()));

        mvc.perform(get("/catalog-checks/{id}", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.id").value(id.toString()));

        mvc.perform(post("/catalog-checks/search")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"page\":0,\"size\":20}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.totalElements").value(1));

        mvc.perform(get("/catalog-checks/stream"))
                .andExpect(status().isOk());
        verify(service).stream(250);
    }

    @Test
    void sharedGlobalExceptionHandlerFormatsSafeBadRequestAndPayloadTooLarge() throws Exception {
        when(service.get("PRIVATE_RAW_VALUE"))
                .thenThrow(new AppException("INVALID_REQUEST", "批次識別碼格式無效", 400));
        when(service.create(any(), any(), eq("SELLING_PRICE")))
                .thenThrow(new AppException("FILE_TOO_LARGE", "單一清單不得超過 1 MiB", 413));

        mvc.perform(get("/catalog-checks/PRIVATE_RAW_VALUE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(content().string(not(containsString("PRIVATE_RAW_VALUE"))));

        mvc.perform(multipart("/catalog-checks")
                        .file(new MockMultipartFile("baseline", "b.csv", "text/csv", new byte[]{1}))
                        .file(new MockMultipartFile("candidate", "c.csv", "text/csv", new byte[]{1}))
                        .param("priceType", "SELLING_PRICE"))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value(413))
                .andExpect(jsonPath("$.errorType").value("FILE_TOO_LARGE"));
    }
}
