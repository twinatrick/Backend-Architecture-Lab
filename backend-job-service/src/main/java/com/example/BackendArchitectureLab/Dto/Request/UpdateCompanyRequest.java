package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@ApiDto(description = "更新公司請求物件")
public class UpdateCompanyRequest {

    @ApiField(description = "公司名稱（省略或 null 代表不修改）", example = "Google")
    private String name;

    @ApiField(description = "公司官方網站清單（省略或 null 代表不修改，空陣列代表清空）")
    private List<String> websites;

    @ApiField(description = "公司簡介與說明（省略或 null 代表不修改）", example = "跨國科技公司")
    private String description;
}
