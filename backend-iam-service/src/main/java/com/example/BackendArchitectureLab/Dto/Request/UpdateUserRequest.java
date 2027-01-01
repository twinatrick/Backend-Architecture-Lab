package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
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
@ApiDto(description = "更新使用者與角色請求")
public class UpdateUserRequest {

    @ApiField(description = "使用者顯示名稱", example = "Alice")
    private String name;

    @ApiField(description = "聯絡電話", example = "0912345678")
    private String phone;

    @ApiField(description = "新登入密碼（省略或空白則保留原密碼）", example = "NewStrongPass123!")
    private String password;

    @ApiField(description = "是否停用帳號（省略則保留既有狀態）", example = "false")
    private Boolean disabled;

    @NotNull(message = "角色清單為必填（空陣列代表清空所有角色）")
    @Size(max = 100, message = "單次綁定角色數量不得超過 100 筆")
    @ApiField(description = "完整覆蓋綁定之角色 UUID 清單（空陣列代表清空角色）", example = "[\"4e28569a-055e-459e-acd7-d76f014fd801\"]", required = true)
    private List<@NotNull(message = "角色 UUID 不得為空值") UUID> roles;
}
