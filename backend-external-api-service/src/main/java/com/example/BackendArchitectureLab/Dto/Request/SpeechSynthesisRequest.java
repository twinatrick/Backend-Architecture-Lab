package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import jakarta.validation.constraints.NotBlank;

@ApiDto(description = "同步語音合成請求")
public record SpeechSynthesisRequest(
        @ApiField(description = "欲合成的文字", example = "你好", required = true)
        @NotBlank(message = "合成文字不得空白") String text,
        @ApiField(description = "語音語言代碼", example = "zh", required = true)
        @NotBlank(message = "語言不得空白") String language) {
}
