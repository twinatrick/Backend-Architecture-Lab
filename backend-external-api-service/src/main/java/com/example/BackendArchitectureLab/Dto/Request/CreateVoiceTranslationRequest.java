package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import jakarta.validation.constraints.NotBlank;

@ApiDto(description = "建立語音翻譯記錄請求；來源語音由路徑指定")
public record CreateVoiceTranslationRequest(
        @ApiField(description = "目標語言代碼", example = "en", required = true) @NotBlank String targetLanguage,
        @ApiField(description = "翻譯文字；允許尚無結果", example = "Hello") String translatedText,
        @ApiField(description = "記錄的翻譯狀態", example = "COMPLETED") String status,
        @ApiField(description = "翻譯引擎", example = "openai") String translationEngine) {
}
