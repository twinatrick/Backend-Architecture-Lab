package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.PriceType;
import com.example.BackendArchitectureLab.Dto.Query.CatalogCheckSearchQuery;
import com.example.BackendArchitectureLab.Exception.AppException;
import com.example.BackendArchitectureLab.Service.ICatalogCheckService;
import com.example.BackendArchitectureLab.Util.SecurityUtil;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CatalogCheckCurrentUserServiceTest {
    @Test
    void currentIdentityIsPassedToAllOperationsAndMalformedInputsFailSafely() {
        ICatalogCheckService domain = mock(ICatalogCheckService.class);
        SecurityUtil security = mock(SecurityUtil.class);
        UUID owner = UUID.randomUUID();
        UUID batch = UUID.randomUUID();
        when(security.requireCurrentUserId()).thenReturn(owner);

        CatalogCheckCurrentUserService service = new CatalogCheckCurrentUserService(domain, security);
        MockMultipartFile baseline = new MockMultipartFile("baseline", new byte[]{1});
        MockMultipartFile candidate = new MockMultipartFile("candidate", new byte[]{1});
        CatalogCheckSearchQuery query = new CatalogCheckSearchQuery();

        service.create(baseline, candidate, " SELLING_PRICE ");
        service.get(batch.toString());
        service.search(query);
        service.stream(100);

        verify(domain).create(owner, baseline, candidate, PriceType.SELLING_PRICE);
        verify(domain).get(owner, batch);
        verify(domain).search(owner, query);
        verify(domain).stream(owner, 100);

        assertThatThrownBy(() -> service.create(baseline, candidate, "PRIVATE_RAW_VALUE"))
                .isInstanceOfSatisfying(AppException.class, exception -> {
                    assertThat(exception.getHttpStatus()).isEqualTo(400);
                    assertThat(exception.getMessage()).doesNotContain("PRIVATE_RAW_VALUE");
                });
        assertThatThrownBy(() -> service.create(baseline, candidate, " "))
                .isInstanceOfSatisfying(AppException.class, exception -> assertThat(exception.getHttpStatus()).isEqualTo(400));
        assertThatThrownBy(() -> service.get("PRIVATE_RAW_VALUE"))
                .isInstanceOfSatisfying(AppException.class, exception -> {
                    assertThat(exception.getHttpStatus()).isEqualTo(400);
                    assertThat(exception.getMessage()).doesNotContain("PRIVATE_RAW_VALUE");
                });
    }
}
