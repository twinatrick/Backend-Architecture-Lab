package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@ApiDto(description = "新增機器人設定請求")
public record CreateBotConfigRequest(
        @ApiField(description = "所屬平台", example = "DISCORD", required = true) @NotBlank String platform,
        @ApiField(description = "設定鍵", example = "DISCORD_BOT_TOKEN", required = true) @NotBlank String configKey,
        @ApiField(description = "設定值；允許清空", example = "sample-token-value")
        @Size(max = 4096, message = "設定值長度不可超過 4096 字元") String configValue,
        @ApiField(description = "設定描述", example = "主要機器人設定") String description) {
}
