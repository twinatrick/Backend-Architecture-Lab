package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiBody;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiControllerTag;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationAuth;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiPath;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiQuery;
import com.example.BackendArchitectureLab.Annotation.RequirePermission;
import com.example.BackendArchitectureLab.Dto.Query.CatalogCheckSearchQuery;
import com.example.BackendArchitectureLab.Service.ICatalogCheckCurrentUserService;
import com.example.BackendArchitectureLab.Vo.CatalogCheckReportVo;
import com.example.BackendArchitectureLab.Vo.Common.PageResult;
import com.example.BackendArchitectureLab.Vo.ResponseType;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import reactor.core.publisher.Flux;

import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/catalog-checks")
@RequiredArgsConstructor
@ApiControllerTag(name = "目錄預檢", description = "僅建立及查詢本人目錄價格乾跑預檢報告，不執行商品匯入")
public class CatalogCheckController {
    private final ICatalogCheckCurrentUserService checks;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequirePermission("Edit")
    @ApiOperationAuth(summary = "建立目錄預檢報告", description = "baseline、candidate 為 UTF-8 CSV；priceType 必填。列級錯誤形成 REJECTED 報告仍回 201；重送會新建批次。")
    public ResponseEntity<ResponseType<CatalogCheckReportVo>> create(
            @ApiQuery(name = "baseline", description = "基準目錄 UTF-8 CSV 檔案（必填，上限 1 MiB、500 筆）") MultipartFile baseline,
            @ApiQuery(name = "candidate", description = "待匯入目錄 UTF-8 CSV 檔案（必填，上限 1 MiB、500 筆）") MultipartFile candidate,
            @ApiQuery(name = "priceType", description = "價格種類（必填）：SELLING_PRICE 或 PURCHASE_COST", example = "SELLING_PRICE") String priceType) {
        CatalogCheckReportVo report = checks.create(baseline, candidate, priceType);
        return ResponseEntity.created(URI.create("/catalog-checks/" + report.getId()))
                .body(new ResponseType<>(201, report));
    }

    @GetMapping("/{id}")
    @RequirePermission("View")
    @ApiOperationAuth(summary = "依識別碼查詢本人目錄預檢報告", description = "不存在或非本人均回 404；僅回傳已保存快照，不重新比價。")
    public ResponseType<CatalogCheckReportVo> get(
            @ApiPath(name = "id", description = "預檢批次識別碼", format = "uuid", example = "00000000-0000-0000-0000-000000000001") String id) {
        return new ResponseType<>(checks.get(id));
    }

    @PostMapping("/search")
    @RequirePermission("View")
    @ApiOperationAuth(summary = "分頁檢索本人目錄預檢報告", description = "僅回傳目前登入者本人建立之預檢報告分頁結果。")
    public ResponseType<PageResult<CatalogCheckReportVo>> search(
            @ApiBody(description = "本人目錄預檢報告分頁與排序條件") CatalogCheckSearchQuery query) {
        return new ResponseType<>(checks.search(query));
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @RequirePermission("View")
    @ApiOperationAuth(summary = "串流讀取本人目錄預檢報告", description = "以 Server-Sent Events 分塊串流目前登入者本人之預檢報告。")
    public Flux<ServerSentEvent<List<CatalogCheckReportVo>>> stream(
            @ApiQuery(name = "chunkSize", defaultValue = "250", description = "串流分塊大小（10 至 1000）", example = "250") int chunkSize) {
        return checks.stream(chunkSize);
    }
}
