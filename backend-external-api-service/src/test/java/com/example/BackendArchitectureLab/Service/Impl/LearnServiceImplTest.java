package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Vo.AudioRecognizeVo;
import com.example.BackendArchitectureLab.Vo.SttResponseVo;
import com.example.BackendArchitectureLab.Service.ISttService;
import com.example.BackendArchitectureLab.Service.Nlp.PhoneticConvertService;
import com.example.BackendArchitectureLab.Exception.AppException;
import java.io.IOException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.web.multipart.MultipartFile;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class LearnServiceTest {

    @Mock
    private ISttService sttService;

    @Mock
    private PhoneticConvertService phoneticConvertService;

    @Mock
    private MultipartFile mockFile;

    @InjectMocks
    private LearnService learnService;

    private SttResponseVo defaultSttResponse;

    @BeforeEach
    void setUp() throws Exception {
        defaultSttResponse = new SttResponseVo();
        defaultSttResponse.setText("你好世界");
        defaultSttResponse.setLanguage("zh");

        when(mockFile.getBytes()).thenReturn(new byte[]{1, 2, 3});
        when(sttService.recognize(any(), any(), any())).thenReturn(defaultSttResponse);
        when(phoneticConvertService.convert(any(), any(), any())).thenReturn("nǐ hǎo shì jiè");
    }

    @Test
    @DisplayName("processAudio 應正確回傳 AudioRecognizeVo")
    void shouldProcessAudioSuccessfully() {
        AudioRecognizeVo vo = learnService.processAudio(mockFile, "zh", "pinyin");

        assertNotNull(vo);
        assertEquals("你好世界", vo.getText());
        assertEquals("nǐ hǎo shì jiè", vo.getPhonetic());
    }

    @Test
    @DisplayName("mode=none 時 phonetic 應為 null")
    void shouldReturnNullPhoneticWhenModeIsNone() {
        when(phoneticConvertService.convert(any(), eq("none"), any())).thenReturn(null);

        AudioRecognizeVo vo = learnService.processAudio(mockFile, "zh", "none");

        assertNotNull(vo);
        assertEquals("你好世界", vo.getText());
        assertNull(vo.getPhonetic());
    }

    @Test
    @DisplayName("音訊讀取失敗時回傳輸入錯誤，不偽裝成辨識成功")
    void shouldHandleSttError() throws Exception {
        when(mockFile.getBytes()).thenThrow(new IOException("讀取音訊檔案失敗"));
        AppException exception = assertThrows(AppException.class,
                () -> learnService.processAudio(mockFile, "zh", "pinyin"));
        assertEquals(400, exception.getHttpStatus());
        verifyNoInteractions(sttService, phoneticConvertService);
    }

    @Test
    void providerFailureMustNotBecomeSuccessfulRecognition() {
        when(sttService.recognize(any(), eq("zh"), eq("whisper")))
                .thenThrow(new IllegalStateException("側車不可用"));
        assertThrows(IllegalStateException.class,
                () -> learnService.processAudio(mockFile, "zh", "none", "whisper"));
        verifyNoInteractions(phoneticConvertService);
    }

    @Test
    @DisplayName("STT 服務回傳日文文字時應正確傳遞")
    void shouldPassThroughMockText() {
        SttResponseVo jaResponse = new SttResponseVo();
        jaResponse.setText("こんにちは");
        jaResponse.setLanguage("ja");

        when(sttService.recognize(any(), eq("ja"), any())).thenReturn(jaResponse);
        when(phoneticConvertService.convert(any(), any(), any())).thenReturn("konnichiwa");

        AudioRecognizeVo vo = learnService.processAudio(mockFile, "ja", "romaji");

        assertEquals("こんにちは", vo.getText());
        assertEquals("konnichiwa", vo.getPhonetic());
    }

    @Test
    @DisplayName("processAudio 應透傳 STT 的 duration_sec 與 audio_url")
    void shouldPassThroughDurationAndAudioUrl() {
        SttResponseVo richResponse = new SttResponseVo();
        richResponse.setText("你好世界");
        richResponse.setLanguage("zh");
        richResponse.setDurationSec(3.25);
        richResponse.setAudioUrl("http://localhost:9000/user-audio/presigned-url");
        richResponse.setEngineUsed("sensevoice");
        richResponse.setDegraded(Boolean.TRUE);

        when(sttService.recognize(any(), any(), any())).thenReturn(richResponse);

        AudioRecognizeVo vo = learnService.processAudio(mockFile, "zh", "pinyin");

        assertEquals("你好世界", vo.getText());
        assertEquals(3.25, vo.getDurationSec());
        assertEquals("http://localhost:9000/user-audio/presigned-url", vo.getAudioUrl());
        assertEquals("sensevoice", vo.getEngineUsed());
        assertEquals(Boolean.TRUE, vo.getDegraded());
    }

    @Test
    @DisplayName("processAudio 指定 provider 時應透傳給 STT Service")
    void shouldForwardProviderToSttService() {
        learnService.processAudio(mockFile, "zh", "pinyin", "sensevoice");

        verify(sttService).recognize(any(), eq("zh"), eq("sensevoice"));
    }
}
