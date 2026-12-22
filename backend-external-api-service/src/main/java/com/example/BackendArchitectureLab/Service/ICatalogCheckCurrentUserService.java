package com.example.BackendArchitectureLab.Service;

import com.example.BackendArchitectureLab.Dto.Query.CatalogCheckSearchQuery;
import com.example.BackendArchitectureLab.Vo.CatalogCheckReportVo;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.multipart.MultipartFile;
import reactor.core.publisher.Flux;

import java.util.List;

public interface ICatalogCheckCurrentUserService {
    CatalogCheckReportVo create(MultipartFile baseline, MultipartFile candidate, String priceType);

    CatalogCheckReportVo get(String id);

    PageResult<CatalogCheckReportVo> search(CatalogCheckSearchQuery query);

    Flux<ServerSentEvent<List<CatalogCheckReportVo>>> stream(int chunkSize);
}
