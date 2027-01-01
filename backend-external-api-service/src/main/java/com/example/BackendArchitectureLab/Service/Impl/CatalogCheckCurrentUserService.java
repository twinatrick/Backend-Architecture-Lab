package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.PriceType;
import com.example.BackendArchitectureLab.Dto.Query.CatalogCheckSearchQuery;
import com.example.BackendArchitectureLab.Exception.AppException;
import com.example.BackendArchitectureLab.Service.ICatalogCheckCurrentUserService;
import com.example.BackendArchitectureLab.Service.ICatalogCheckService;
import com.example.BackendArchitectureLab.Util.SecurityUtil;
import com.example.BackendArchitectureLab.Vo.CatalogCheckReportVo;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import lombok.RequiredArgsConstructor;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CatalogCheckCurrentUserService implements ICatalogCheckCurrentUserService {
    private final ICatalogCheckService checks;
    private final SecurityUtil securityUtil;

    @Override
    public CatalogCheckReportVo create(MultipartFile baseline, MultipartFile candidate, String priceType) {
        return checks.create(securityUtil.requireCurrentUserId(), baseline, candidate, parsePriceType(priceType));
    }

    @Override
    public CatalogCheckReportVo get(String id) {
        return checks.get(securityUtil.requireCurrentUserId(), parseBatchId(id));
    }

    @Override
    public PageResult<CatalogCheckReportVo> search(CatalogCheckSearchQuery query) {
        return checks.search(securityUtil.requireCurrentUserId(), query);
    }

    @Override
    public Flux<ServerSentEvent<List<CatalogCheckReportVo>>> stream(int chunkSize) {
        return checks.stream(securityUtil.requireCurrentUserId(), chunkSize);
    }

    private PriceType parsePriceType(String rawPriceType) {
        if (rawPriceType == null || rawPriceType.isBlank()) {
            throw new AppException("INVALID_REQUEST", "價格種類為必填（SELLING_PRICE 或 PURCHASE_COST）", 400);
        }
        try {
            return PriceType.valueOf(rawPriceType.trim());
        } catch (IllegalArgumentException exception) {
            throw new AppException("INVALID_REQUEST", "價格種類必須為 SELLING_PRICE 或 PURCHASE_COST", 400);
        }
    }

    private UUID parseBatchId(String rawId) {
        if (rawId == null || rawId.isBlank()) {
            throw new AppException("INVALID_REQUEST", "批次識別碼格式無效", 400);
        }
        try {
            return UUID.fromString(rawId.trim());
        } catch (IllegalArgumentException exception) {
            throw new AppException("INVALID_REQUEST", "批次識別碼格式無效", 400);
        }
    }
}
