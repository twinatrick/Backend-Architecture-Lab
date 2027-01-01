package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@ApiDto(description = "更新告警檢測門檻請求")
public class UpdateAlertCheckLimitRequest {

    @NotBlank(message = "目標資料表名稱不得為空白")
    @ApiField(description = "目標資料庫資料表名稱", example = "aquark_data", required = true)
    private String tableName;

    @NotBlank(message = "目標監控欄位名稱不得為空白")
    @ApiField(description = "目標監控欄位名稱", example = "temperature", required = true)
    private String columnName;

    @NotNull(message = "檢測限制閾值不得為空")
    @ApiField(description = "檢測限制閾值", example = "85.0", required = true)
    private Double limitValue;
}
