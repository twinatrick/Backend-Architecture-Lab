package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Config.ApiBodyArgumentResolver;
import com.example.BackendArchitectureLab.Config.ApiQueryArgumentResolver;
import com.example.BackendArchitectureLab.Config.ApiPathArgumentResolver;
import com.example.BackendArchitectureLab.Exception.GlobalExceptionHandler;
import com.example.BackendArchitectureLab.Exception.AppException;
import com.example.BackendArchitectureLab.Service.IChatService;
import com.example.BackendArchitectureLab.Service.ILearnService;
import com.example.BackendArchitectureLab.Service.ITtsService;
import com.example.BackendArchitectureLab.Vo.AudioRecognizeVo;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.FeignException;
import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

class AiIngressContractTest {
    @Test
    void emptyAudioIsAnHttpBadRequestAndDisabledProviderDoesNotSilentlyFallback() throws Exception {
        ILearnService service = mock(ILearnService.class);
        SttController controller = new SttController(service);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller, new LearnController(service))
                .setCustomArgumentResolvers(new ApiQueryArgumentResolver(), new ApiPathArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        for (String path : List.of("/stt/whisper", "/stt/sensevoice", "/stt/v1/zh/none")) {
            mvc.perform(multipart(path).file(new MockMultipartFile("file", "empty.wav", "audio/wav", new byte[0])))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errorType").value("BAD_REQUEST"));
        }
        for (String path : List.of("/stt/whisper", "/stt/sensevoice")) {
            mvc.perform(multipart(path).file(new MockMultipartFile("file", "voice.wav", "audio/wav", new byte[]{1, 2})))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.errorType").value("STT_PROVIDER_UNAVAILABLE"));
        }
        verifyNoInteractions(service);
    }

    @Test
    void dependencyErrorsRemainFailuresAtHttpBoundary() throws Exception {
        IChatService chat = mock(IChatService.class);
        ITtsService tts = mock(ITtsService.class);
        Request upstreamRequest = Request.create(Request.HttpMethod.POST, "http://internal/chat",
                Map.of(), new byte[0], StandardCharsets.UTF_8, null);
        FeignException downstreamFailure = FeignException.errorStatus("chat", Response.builder()
                .request(upstreamRequest).status(401).reason("內部驗證失敗").headers(Map.of())
                .body("秘密內容", StandardCharsets.UTF_8).build());
        when(tts.synthesize("測試", "zh"))
                .thenThrow(new AppException("AI_SIDECAR_UNAVAILABLE", "AI 側車暫時無法連線", 503))
                .thenThrow(downstreamFailure);
        try (LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean()) {
            validator.afterPropertiesSet();
            MockMvc mvc = MockMvcBuilders.standaloneSetup(new AiController(chat, tts))
                    .setCustomArgumentResolvers(new ApiBodyArgumentResolver(new ObjectMapper(), validator))
                    .setControllerAdvice(new GlobalExceptionHandler()).build();
            mvc.perform(post("/ai/tts").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"text\":\"測試\",\"language\":\"zh\"}"))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.errorType").value("AI_SIDECAR_UNAVAILABLE"));
            mvc.perform(post("/ai/tts").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"text\":\"測試\",\"language\":\"zh\"}"))
                    .andExpect(status().isBadGateway())
                    .andExpect(jsonPath("$.errorType").value("UPSTREAM_ERROR"))
                    .andExpect(jsonPath("$.message").value("上游服務回應異常"));
        }
    }

    @Test
    void multipartIsRequiredAndQueryFileCannotReplaceIt() throws Exception {
        ILearnService service = mock(ILearnService.class);
        SttController controller = new SttController(service);
        ReflectionTestUtils.setField(controller, "whisperEnabled", true);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(controller)
                .setCustomArgumentResolvers(new ApiQueryArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
        mvc.perform(multipart("/stt/whisper").param("file", "[object File]"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
        when(service.processAudio(any(), eq("zh"), eq("none"), eq("whisper")))
                .thenReturn(new AudioRecognizeVo());
        mvc.perform(multipart("/stt/whisper")
                .file(new MockMultipartFile("file", "voice.wav", "audio/wav", new byte[]{1, 2})))
                .andExpect(status().isOk());
        verify(service).processAudio(any(), eq("zh"), eq("none"), eq("whisper"));
    }

    @Test
    void nullAndBlankSynthesisBodiesAreRejectedBeforeProviderCall() throws Exception {
        IChatService chat = mock(IChatService.class);
        ITtsService tts = mock(ITtsService.class);
        try (LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean()) {
            validator.afterPropertiesSet();
            MockMvc mvc = MockMvcBuilders.standaloneSetup(new AiController(chat, tts))
                    .setCustomArgumentResolvers(new ApiBodyArgumentResolver(new ObjectMapper(), validator))
                    .setControllerAdvice(new GlobalExceptionHandler()).build();
            mvc.perform(post("/ai/tts").contentType(MediaType.APPLICATION_JSON).content("null"))
                    .andExpect(status().isBadRequest());
            mvc.perform(post("/ai/tts").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"text\":\"  \",\"language\":\"zh\"}"))
                    .andExpect(status().isBadRequest());
            mvc.perform(post("/ai/tts").contentType(MediaType.APPLICATION_JSON))
                    .andExpect(status().isBadRequest());
            mvc.perform(post("/ai/chat").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"messages\":[{\"wrong\":\"value\"}]}"))
                    .andExpect(status().isBadRequest());
            verifyNoInteractions(chat, tts);
        }
    }
}
