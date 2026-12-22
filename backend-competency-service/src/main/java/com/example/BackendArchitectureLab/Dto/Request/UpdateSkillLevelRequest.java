package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@ApiDto(description = "更新技能等級請求")
public class UpdateSkillLevelRequest {

    @NotNull(message = "等級數值不得為空")
    @Min(value = 1, message = "等級數值必須大於 0")
    @ApiField(description = "等級數值（從 1 開始的正整數）", example = "2", required = true)
    private Integer levelValue;

    @NotBlank(message = "等級名稱不得為空白")
    @ApiField(description = "等級名稱", example = "進階", required = true)
    private String title;

    @ApiField(description = "等級說明（省略或 null 將清空說明）", example = "能獨立完成模組開發")
    private String description;
}
