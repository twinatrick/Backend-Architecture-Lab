package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Annotation.RequirePermission;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiControllerTag;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationBadRequest;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiQuery;
import com.example.BackendArchitectureLab.Vo.ResponseType;
import com.example.BackendArchitectureLab.Service.ITtsRefAudioService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequiredArgsConstructor
@ApiControllerTag(name = "TTS Reference Audio", description = "參考聲紋設定管理")
@RequirePermission(layer = "TtsRefAudio")
public class TtsRefAudioController {

    private final ITtsRefAudioService ttsRefAudioService;

    @RequirePermission("Edit")
    @PostMapping(value = "/external/tts/ref-audio", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ApiOperationBadRequest(summary = "上傳參考聲紋", description = "管理參考聲紋音訊與文字稿，僅接受有效的 WAV 音訊。")
    public ResponseType<String> uploadRefAudio(
            @ApiQuery(name = "channel", required = true, description = "目標頻道或角色識別碼", example = "gf-default") String channel,
            @RequestPart("file") MultipartFile file,
            @ApiQuery(name = "text", required = true, description = "參考音訊對應之文字稿", example = "こんにちは") String text,
            @ApiQuery(name = "lang", defaultValue = "ja", description = "參考音訊語言代碼", example = "ja") String lang) throws Exception {
        String url = ttsRefAudioService.upload(channel, file, text, lang);
        return new ResponseType<>(url);
    }
}
