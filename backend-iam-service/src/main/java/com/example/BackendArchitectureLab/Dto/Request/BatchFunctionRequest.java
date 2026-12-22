package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@ApiDto(description = "批次功能樹異動請求")
public class BatchFunctionRequest {

    @Valid
    @ApiField(description = "待刪除之功能節點清單（含遞迴刪除子孫節點）")
    private List<@NotNull(message = "待刪除項目不得為空值") BatchFunctionDeleteItem> toDelete;

    @Valid
    @ApiField(description = "待新增或更新之功能節點清單")
    private List<@NotNull(message = "待儲存項目不得為空值") BatchFunctionUpsertItem> toSave;

    @Valid
    @ApiField(description = "待依父節點名稱與祖父節點配對新增之第三層子功能清單")
    private List<@NotNull(message = "待新增子功能項目不得為空值") BatchFunctionChildItem> toSaveChildren;
}
