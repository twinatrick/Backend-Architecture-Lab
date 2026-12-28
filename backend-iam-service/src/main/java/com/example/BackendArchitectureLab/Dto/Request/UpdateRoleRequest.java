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
@ApiDto(description = "更新角色請求")
public class UpdateRoleRequest {

    @NotBlank(message = "角色名稱不得為空白")
    @ApiField(description = "角色名稱", example = "auditor", required = true)
    private String name;

    @ApiField(description = "角色描述", example = "系統稽核人員")
    private String description;

    @Size(max = 100, message = "單次綁定功能權限數量不得超過 100 筆")
    @ApiField(description = "同步覆蓋之功能權限 UUID 清單（省略時保留既有權限，空陣列清空所有權限）", example = "[\"4e28569a-055e-459e-acd7-d76f014fd801\"]")
    private List<@NotNull(message = "功能 UUID 不得為空值") UUID> functionIds;
}
