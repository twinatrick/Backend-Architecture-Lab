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
@ApiDto(description = "新增使用者請求")
public class CreateUserRequest {

    @NotBlank(message = "電子郵件或帳號不得為空白")
    @ApiField(description = "使用者電子郵件或登入帳號", example = "alice@example.com", required = true)
    private String email;

    @NotBlank(message = "密碼不得為空白")
    @ApiField(description = "使用者登入密碼", example = "StrongPass123!", required = true)
    private String password;

    @ApiField(description = "使用者顯示名稱", example = "Alice")
    private String name;

    @ApiField(description = "聯絡電話", example = "0912345678")
    private String phone;

    @ApiField(description = "是否停用帳號（省略預設為 false）", example = "false")
    private Boolean disabled;

    @Size(max = 100, message = "單次指派角色數量不得超過 100 筆")
    @ApiField(description = "初始指派之角色 UUID 清單（選填）", example = "[\"4e28569a-055e-459e-acd7-d76f014fd801\"]")
    private List<@NotNull(message = "角色 UUID 不得為空值") UUID> roles;
}
