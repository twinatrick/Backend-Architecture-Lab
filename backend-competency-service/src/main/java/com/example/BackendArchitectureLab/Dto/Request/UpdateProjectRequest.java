package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@ApiDto(description = "更新專案請求")
public class UpdateProjectRequest {

    @NotBlank(message = "專案名稱不得為空白")
    @ApiField(description = "專案名稱", example = "電商平台重構", required = true)
    private String name;

    @ApiField(description = "專案描述（省略或 null 將清空描述）", example = "微服務架構升級與訂單模組拆分")
    private String description;

    @Size(max = 100, message = "單次重新綁定成員使用者數量不得超過 100 筆")
    @ApiField(description = "要重新綁定的成員使用者 UUID 列表（省略或 null 表示不修改成員綁定；空陣列表示移除全部成員綁定）", example = "[\"4e28569a-055e-459e-acd7-d76f014fd801\"]")
    private List<@NotNull(message = "使用者 UUID 不得為空") UUID> userIds;
}
