package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@ApiDto(description = "更新職缺關聯的備註與回饋；省略或 null 保留原值，空字串可清空")
public class UpdateUserJobLinkRequest {

    @ApiField(description = "使用者備註；省略或 null 不修改", example = "已安排面試")
    private String userNotes;

    @ApiField(description = "職缺回饋紀錄；省略或 null 不修改", example = "已完成職缺評估")
    private String geminiFeedback;
}
