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
@ApiDto(description = "批次刪除功能節點項目")
public class BatchFunctionDeleteItem {

    @NotNull(message = "待刪除功能 UUID 不得為空")
    @ApiField(description = "待刪除功能唯一識別碼", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid", required = true)
    private UUID id;
}
