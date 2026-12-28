package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import jakarta.validation.constraints.NotEmpty;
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
@ApiDto(description = "角色關聯使用者清單請求")
public class RoleUsersRequest {

    @NotEmpty(message = "使用者 UUID 清單不得為空")
    @Size(max = 100, message = "單次操作使用者數量不得超過 100 筆")
    @ApiField(description = "目標使用者 UUID 清單", example = "[\"4e28569a-055e-459e-acd7-d76f014fd801\"]", required = true)
    private List<@NotNull(message = "使用者 UUID 不得為空值") UUID> userIds;
}
