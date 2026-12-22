package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@ApiDto(description = "新增技能等級請求")
public class CreateSkillLevelRequest {

    @NotNull(message = "所屬技能 UUID 不得為空")
    @ApiField(description = "所屬技能唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid", required = true)
    private UUID skillId;

    @NotNull(message = "等級數值不得為空")
    @Min(value = 1, message = "等級數值必須大於 0")
    @ApiField(description = "等級數值（從 1 開始的正整數）", example = "1", required = true)
    private Integer levelValue;

    @NotBlank(message = "等級名稱不得為空白")
    @ApiField(description = "等級名稱", example = "初階", required = true)
    private String title;

    @ApiField(description = "等級說明", example = "具備基礎語法與概念")
    private String description;
}
