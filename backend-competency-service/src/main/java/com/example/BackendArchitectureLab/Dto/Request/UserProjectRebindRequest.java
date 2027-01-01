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
@ApiDto(description = "重新綁定使用者專案請求")
public class UserProjectRebindRequest {
    @ApiField(description = "使用者 UUID", example = "550e8400-e29b-41d4-a716-446655440000", format = "uuid", required = true)
    @NotBlank(message = "userId must not be blank")
    private String userId;

    @ApiField(description = "專案 UUID 清單", example = "[\"550e8400-e29b-41d4-a716-446655440000\"]", required = true)
    @NotEmpty(message = "projectIds must not be empty")
    @Size(max = 100, message = "單次重新綁定專案數量不得超過 100 筆")
    private List<@NotBlank String> projectIds;
}
