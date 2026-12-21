package com.example.BackendArchitectureLab.Dto.Query;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.PriceType;
import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.Status;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@ApiDto(description = "本人目錄預檢報告分頁查詢條件")
public class CatalogCheckSearchQuery extends BaseSearchQuery {
    @ApiField(description = "篩選價格種類", example = "SELLING_PRICE")
    private PriceType priceType;

    @ApiField(description = "篩選預檢狀態", example = "REVIEW_REQUIRED")
    private Status status;

    public CatalogCheckSearchQuery() {
        setSortBy("createdTime");
    }
}
