package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Config.ApiBodyArgumentResolver;
import com.example.BackendArchitectureLab.Config.ApiPathArgumentResolver;
import com.example.BackendArchitectureLab.Exception.GlobalExceptionHandler;
import com.example.BackendArchitectureLab.Service.IUserVoiceUploadService;
import com.example.BackendArchitectureLab.Service.Impl.UserVoiceUploadCurrentUserService;
import com.example.BackendArchitectureLab.Util.SecurityUtil;
import com.example.BackendArchitectureLab.Vo.UserVoiceUploadVo;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class VoiceUploadInputContractTest {
    private static final UUID CURRENT_USER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID UPLOAD_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @Test
    void invalidInputsAreRejectedBeforeIdentityAndPersistenceCalls() throws Exception {
        IUserVoiceUploadService service = mock(IUserVoiceUploadService.class);
        SecurityUtil security = mock(SecurityUtil.class);
        try (LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean()) {
            validator.afterPropertiesSet();
            MockMvc mvc = mockMvc(service, security, validator);
            for (String body : List.of("null", "{}", "{\"audioUrl\":\" \"}",
                    "{\"audioUrl\":\"https://example.com/a.wav\",\"fileSize\":-1}",
                    "{\"audioUrl\":\"https://example.com/a.wav\",\"duration\":-1}")) {
                mvc.perform(post("/api/voice-uploads").contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
            }
            for (String body : List.of("null", "{}", "{\"targetLanguage\":\" \"}")) {
                mvc.perform(post("/api/voice-uploads/{id}/translations", UPLOAD_ID)
                                .contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
            }
            verifyNoInteractions(service, security);
        }
    }

    @Test
    void identityAndRelationshipAreServerControlledEvenWhenUnknownFieldsAreIgnored() throws Exception {
        IUserVoiceUploadService service = mock(IUserVoiceUploadService.class);
        SecurityUtil security = mock(SecurityUtil.class);
        when(security.requireCurrentUserId()).thenReturn(CURRENT_USER);
        when(service.getUploadById(UPLOAD_ID)).thenReturn(UserVoiceUploadVo.builder()
                .id(UPLOAD_ID).userId(CURRENT_USER.toString()).build());
        try (LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean()) {
            validator.afterPropertiesSet();
            MockMvc mvc = mockMvc(service, security, validator);
            mvc.perform(post("/api/voice-uploads").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"audioUrl\":\"https://example.com/a.wav\",\"userId\":\"forged\","
                                    + "\"id\":\"" + UPLOAD_ID + "\",\"createdTime\":\"forged\"}"))
                    .andExpect(status().isOk());
            verify(service).saveUpload(argThat(vo -> CURRENT_USER.toString().equals(vo.getUserId())
                    && vo.getId() == null && vo.getCreatedTime() == null));
            mvc.perform(post("/api/voice-uploads/{id}/translations", UPLOAD_ID)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"targetLanguage\":\"en\",\"voiceUploadId\":\"" + CURRENT_USER + "\"}"))
                    .andExpect(status().isOk());
            verify(service).saveTranslation(argThat(vo -> UPLOAD_ID.equals(vo.getVoiceUploadId())
                    && vo.getId() == null && vo.getCreatedTime() == null));
        }
    }

    @Test
    void translationForAnotherUsersUploadIs403WithoutWriting() throws Exception {
        IUserVoiceUploadService service = mock(IUserVoiceUploadService.class);
        SecurityUtil security = mock(SecurityUtil.class);
        when(security.requireCurrentUserId()).thenReturn(CURRENT_USER);
        when(service.getUploadById(UPLOAD_ID)).thenReturn(UserVoiceUploadVo.builder()
                .id(UPLOAD_ID).userId(UPLOAD_ID.toString()).build());
        try (LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean()) {
            validator.afterPropertiesSet();
            mockMvc(service, security, validator)
                    .perform(post("/api/voice-uploads/{id}/translations", UPLOAD_ID)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"targetLanguage\":\"en\"}"))
                    .andExpect(status().isForbidden());
            verify(service, never()).saveTranslation(any());
        }
    }

    private MockMvc mockMvc(IUserVoiceUploadService service, SecurityUtil security, LocalValidatorFactoryBean validator) {
        ObjectMapper mapper = new ObjectMapper().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        return MockMvcBuilders.standaloneSetup(new VoiceUploadController(new UserVoiceUploadCurrentUserService(security, service)))
                .setCustomArgumentResolvers(new ApiBodyArgumentResolver(mapper, validator), new ApiPathArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }
}
