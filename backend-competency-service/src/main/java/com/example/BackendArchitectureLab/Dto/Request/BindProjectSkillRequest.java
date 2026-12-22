package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@ApiDto(description = "專案技能綁定請求")
public class BindProjectSkillRequest {

    @NotNull(message = "技能 UUID 不得為空")
    @ApiField(description = "技能唯一識別碼", example = "550e8400-e29b-41d4-a716-446655440001", format = "uuid", required = true)
    private UUID skillId;

    @NotNull(message = "技能等級 UUID 不得為空")
    @ApiField(description = "技能等級唯一識別碼", example = "550e8400-e29b-41d4-a716-446655440002", format = "uuid", required = true)
    private UUID skillLevelId;
}
