package com.example.BackendArchitectureLab.Service;

import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.PriceType;
import com.example.BackendArchitectureLab.Dto.Query.CatalogCheckSearchQuery;
import com.example.BackendArchitectureLab.Vo.CatalogCheckReportVo;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.multipart.MultipartFile;
import reactor.core.publisher.Flux;

import java.util.List;
import java.util.UUID;

public interface ICatalogCheckService {
    CatalogCheckReportVo create(UUID ownerId, MultipartFile baseline, MultipartFile candidate, PriceType priceType);

    CatalogCheckReportVo get(UUID ownerId, UUID id);

    PageResult<CatalogCheckReportVo> search(UUID ownerId, CatalogCheckSearchQuery query);

    Flux<ServerSentEvent<List<CatalogCheckReportVo>>> stream(UUID ownerId, int chunkSize);
}
