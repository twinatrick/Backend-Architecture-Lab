package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@ApiDto(description = "重新綁定使用者角色請求")
public class UserRoleRebindRequest {

    @NotEmpty(message = "角色識別碼清單不得為空")
    @Size(max = 100, message = "單次重綁角色數量不得超過 100 筆")
    @ApiField(description = "目標角色識別碼清單", example = "[\"4e28569a-055e-459e-acd7-d76f014fd801\"]", required = true)
    private List<@NotBlank(message = "角色識別碼不得為空白") String> roleIds;
}
