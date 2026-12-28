package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@ApiDto(description = "批次新增第三層子功能節點項目")
public class BatchFunctionChildItem {

    @NotBlank(message = "子功能名稱不得為空白")
    @ApiField(description = "第三層子功能名稱", example = "Edit", required = true)
    private String name;

    @Pattern(
            regexp = "^(?:|[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})$",
            message = "父層功能識別碼必須為空字串或合法 UUID 格式"
    )
    @ApiField(
            description = "預設父層功能 UUID（未指定時請省略或傳入空字串）",
            example = "00000000-0000-0000-0000-000000000001"
    )
    private String parent;

    @ApiField(description = "父層功能名稱（用於配對第二層節點）", example = "User")
    private String parentName;

    @ApiField(description = "祖父層功能 UUID（第一層節點識別碼）", format = "uuid", example = "4e28569a-055e-459e-acd7-d76f014fd801")
    private String grandParentId;

    @ApiField(description = "排序代碼", example = "1")
    private String sort;
}
