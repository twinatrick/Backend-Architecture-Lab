package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiBody;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiControllerTag;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationAuth;
import com.example.BackendArchitectureLab.Annotation.RequirePermission;
import com.example.BackendArchitectureLab.Dto.Request.ChatCompletionRequest;
import com.example.BackendArchitectureLab.Dto.Request.SpeechSynthesisRequest;
import com.example.BackendArchitectureLab.Service.IChatService;
import com.example.BackendArchitectureLab.Service.ITtsService;
import com.example.BackendArchitectureLab.Vo.ChatResponseVo;
import com.example.BackendArchitectureLab.Vo.TtsResponseVo;
import com.example.BackendArchitectureLab.Vo.ResponseType;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/ai")
@RequiredArgsConstructor
@RequirePermission(layer = "Ai")
@ApiControllerTag(name = "AI Sidecar", description = "受保護的 AI 側車同步能力")
public class AiController {
    private final IChatService chatService;
    private final ITtsService ttsService;

    @PostMapping("/chat")
    @RequirePermission("Edit")
    @ApiOperationAuth(summary = "同步 AI 對話", description = "透過內部 Python 側車進行同步對話。")
    public ResponseType<ChatResponseVo> chat(
            @ApiBody(description = "對話內容") ChatCompletionRequest request) {
        return ResponseType.Success(chatService.chat(request.messages(), request.temperature()), "對話完成");
    }

    @PostMapping("/tts")
    @RequirePermission("Edit")
    @ApiOperationAuth(summary = "合成語音", description = "透過內部 Python 側車合成音訊並回傳下載資訊。")
    public ResponseType<TtsResponseVo> synthesize(
            @ApiBody(description = "語音合成內容") SpeechSynthesisRequest request) {
        return ResponseType.Success(ttsService.synthesize(request.text(), request.language()), "語音合成完成");
    }
}
