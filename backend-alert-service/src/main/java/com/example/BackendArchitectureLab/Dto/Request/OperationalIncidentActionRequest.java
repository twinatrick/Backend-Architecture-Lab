package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@ApiDto(description = "維運事件確認知悉或人工結案備註請求")
public class OperationalIncidentActionRequest {

    @Size(max = 512, message = "處理備註長度不可超過 512 字元")
    @ApiField(description = "維運處理備註（選填）", example = "已確認下游服務恢復並排入來源端修補")
    private String note;
}
