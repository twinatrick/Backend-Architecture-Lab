package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@ApiDto(description = "更新功能節點請求")
public class UpdateFunctionRequest {

    @NotBlank(message = "功能名稱不得為空白")
    @ApiField(description = "功能名稱", example = "User", required = true)
    private String name;

    @ApiField(description = "父層功能 UUID（頂層節點為空字串或省略）", example = "")
    private String parent;

    @ApiField(description = "排序代碼", example = "1")
    private String sort;

    @ApiField(description = "功能層級類型", example = "1")
    private Integer type;
}
