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
@ApiDto(description = "管理端建立使用者職缺關聯請求")
public class CreateUserJobLinkRequest {

    @NotNull(message = "使用者 ID 不得為空")
    @ApiField(description = "使用者唯一識別碼", example = "00000000-0000-0000-0000-000000000001", format = "uuid", required = true)
    private UUID userId;

    @NotNull(message = "職缺 ID 不得為空")
    @ApiField(description = "職缺唯一識別碼", example = "00000000-0000-0000-0000-000000000002", format = "uuid", required = true)
    private UUID jobPostingId;

    @ApiField(description = "使用者備註", example = "希望進一步了解工作內容")
    private String userNotes;

    @ApiField(description = "職缺回饋紀錄", example = "符合既有後端經驗")
    private String geminiFeedback;
}
