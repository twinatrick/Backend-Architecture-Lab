package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.List;
import java.util.UUID;

@Getter
@Setter
@NoArgsConstructor
@ApiDto(description = "新增技能請求")
public class CreateSkillRequest {

    @NotBlank(message = "技能名稱不得為空白")
    @ApiField(description = "技能名稱", example = "Java", required = true)
    private String name;

    @ApiField(description = "技能描述", example = "後端程式開發語言")
    private String description;

    @Size(max = 100, message = "單次綁定使用者數量不得超過 100 筆")
    @ApiField(description = "要綁定的使用者 UUID 列表（管理者模式選填）", example = "[\"4e28569a-055e-459e-acd7-d76f014fd801\"]")
    private List<@NotNull(message = "使用者 UUID 不得為空") UUID> userIds;

    @ApiField(description = "綁定使用者時指派的技能等級 UUID（選填，未提供時取該技能第一個等級）", example = "4e28569a-055e-459e-acd7-d76f014fd802", format = "uuid")
    private UUID skillLevelId;
}
