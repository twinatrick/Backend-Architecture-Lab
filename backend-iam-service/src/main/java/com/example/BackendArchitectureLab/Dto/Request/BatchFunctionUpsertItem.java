package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@ApiDto(description = "批次儲存功能節點項目")
public class BatchFunctionUpsertItem {

    @ApiField(description = "既有功能唯一識別碼（新增時省略或為空）", example = "4e28569a-055e-459e-acd7-d76f014fd801", format = "uuid")
    private UUID id;

    @NotBlank(message = "功能名稱不得為空白")
    @ApiField(description = "功能名稱", example = "User", required = true)
    private String name;

    @Pattern(
            regexp = "^(?:|[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})$",
            message = "父層功能識別碼必須為空字串或合法 UUID 格式"
    )
    @ApiField(
            description = "父層功能 UUID（頂層根節點請省略或傳入空字串）",
            example = "00000000-0000-0000-0000-000000000001"
    )
    private String parent;

    @ApiField(description = "排序代碼", example = "1")
    private String sort;

    @ApiField(description = "功能層級類型", example = "1")
    private Integer type;
}
