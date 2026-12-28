package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PositiveOrZero;

@ApiDto(description = "建立語音上傳記錄請求；擁有者由登入身分決定")
public record CreateVoiceUploadRequest(
        @ApiField(description = "音訊存取網址", example = "https://example.com/audio.wav", required = true)
        @NotBlank String audioUrl,
        @ApiField(description = "原始檔名", example = "recording.wav") String fileName,
        @ApiField(description = "檔案大小（Bytes）", example = "204800")
        @PositiveOrZero @Max(value = 104_857_600L, message = "檔案大小不可超過 100 MB") Long fileSize,
        @ApiField(description = "音訊長度（秒）", example = "15") @PositiveOrZero Integer duration,
        @ApiField(description = "記錄的處理狀態", example = "COMPLETED") String status) {
}
