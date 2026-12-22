package com.example.BackendArchitectureLab.Dto.Request;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiDto;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.AssertTrue;
import com.fasterxml.jackson.annotation.JsonIgnore;
import java.util.List;
import java.util.Map;
import java.util.Set;

@ApiDto(description = "同步側車對話請求")
public record ChatCompletionRequest(
        @ApiField(description = "對話訊息，每筆包含 role 與 content", example = "[{\"role\":\"user\",\"content\":\"你好\"}]", required = true)
        @NotEmpty(message = "對話訊息不得為空")
        @Size(max = 100, message = "對話訊息最多一百筆")
        List<@NotEmpty Map<@NotBlank String, @NotBlank String>> messages,
        @ApiField(description = "生成溫度，省略時使用側車預設值", example = "0.7")
        @DecimalMin("0.0") @DecimalMax("2.0") Double temperature) {

    @JsonIgnore
    @AssertTrue(message = "每筆對話必須包含有效的 role 與 content")
    public boolean isMessageStructureValid() {
        return messages == null || messages.stream().allMatch(message -> message != null
                && message.keySet().equals(Set.of("role", "content"))
                && List.of("system", "user", "assistant").contains(message.get("role"))
                && message.get("content") != null && !message.get("content").isBlank());
    }
}
