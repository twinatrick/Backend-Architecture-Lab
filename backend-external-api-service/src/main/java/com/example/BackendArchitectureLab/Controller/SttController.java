package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Vo.AudioRecognizeVo;
import com.example.BackendArchitectureLab.Vo.ResponseType;
import com.example.BackendArchitectureLab.Service.ILearnService;
import com.example.BackendArchitectureLab.Exception.AppException;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiControllerTag;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiOperationBadRequest;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiQuery;
import com.example.BackendArchitectureLab.Annotation.RequirePermission;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/stt")
@ApiControllerTag(name = "Speech To Text Provider", description = "指定 STT Provider 的語音辨識端點")
@RequiredArgsConstructor
@RequirePermission(layer = "SpeechToText")
public class SttController {

    private final ILearnService learnService;

    @Value("${stt.providers.whisper.enabled:true}")
    private boolean whisperEnabled;

    @Value("${stt.providers.sensevoice.enabled:false}")
    private boolean sensevoiceEnabled;

    @PostMapping(value = "/whisper", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequirePermission("Edit")
    @ApiOperationBadRequest(
            summary = "以 Whisper 引擎語音辨識",
            description = "固定以 Whisper 進行語音辨識與拼音轉換。"
                    + " [參數說明] file: 音訊檔案；language: 目標語言，如 zh (繁體中文) 或 ja (日文)，預設 zh；"
                    + "mode: 輸出模式 (pinyin, zhuyin, romaji, none)，預設 none。"
    )
    public ResponseType<AudioRecognizeVo> recognizeWithWhisper(
            @RequestPart("file") MultipartFile file,
            @ApiQuery(name = "language", defaultValue = "zh", description = "目標語言代碼", example = "zh") String language,
            @ApiQuery(name = "mode", defaultValue = "none", description = "拼音轉換模式", example = "none") String mode) {
        if (file.isEmpty()) {
            throw new AppException("BAD_REQUEST", "請上傳音訊檔案", 400);
        }
        if (!whisperEnabled) {
            throw new AppException("STT_PROVIDER_UNAVAILABLE", "指定語音辨識引擎未啟用", 503);
        }

        AudioRecognizeVo result = learnService.processAudio(file, language, mode, "whisper");
        return ResponseType.Success(result, "音訊辨識成功");
    }

    @PostMapping(value = "/sensevoice", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @RequirePermission("Edit")
    @ApiOperationBadRequest(
            summary = "以 SenseVoice 引擎語音辨識",
            description = "固定以 SenseVoice 進行語音辨識與拼音轉換。"
                    + " [參數說明] file: 音訊檔案；language: 目標語言，如 zh (繁體中文) 或 ja (日文)，預設 zh；"
                    + "mode: 輸出模式 (pinyin, zhuyin, romaji, none)，預設 none。"
    )
    public ResponseType<AudioRecognizeVo> recognizeWithSenseVoice(
            @RequestPart("file") MultipartFile file,
            @ApiQuery(name = "language", defaultValue = "zh", description = "目標語言代碼", example = "zh") String language,
            @ApiQuery(name = "mode", defaultValue = "none", description = "拼音轉換模式", example = "none") String mode) {
        if (file.isEmpty()) {
            throw new AppException("BAD_REQUEST", "請上傳音訊檔案", 400);
        }
        if (!sensevoiceEnabled) {
            throw new AppException("STT_PROVIDER_UNAVAILABLE", "指定語音辨識引擎未啟用", 503);
        }

        AudioRecognizeVo result = learnService.processAudio(file, language, mode, "sensevoice");
        return ResponseType.Success(result, "音訊辨識成功");
    }
}
