package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Config.ApiBodyArgumentResolver;
import com.example.BackendArchitectureLab.Config.ApiPathArgumentResolver;
import com.example.BackendArchitectureLab.Config.SpringdocConfig;
import com.example.BackendArchitectureLab.Dto.Request.CreateBotConfigRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateBotConfigRequest;
import com.example.BackendArchitectureLab.Exception.GlobalExceptionHandler;
import com.example.BackendArchitectureLab.Service.IBotConfigService;
import com.example.BackendArchitectureLab.Service.IExternalPlatformStatusService;
import com.example.BackendArchitectureLab.Service.IUserVoiceUploadCurrentUserService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import java.util.List;
import java.util.ArrayList;
import java.util.UUID;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BotConfigInputContractTest {
    private static final UUID CONFIG_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @Import({ConfigController.class, VoiceUploadController.class, SpringdocConfig.class})
    static class OpenApiConfiguration {
    }

    @Test
    void generatedOpenApiUsesSeparateInputSchemasWithOnlyTrueRequiredFields() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(SpringDocConfiguration.class, SpringDocWebMvcConfiguration.class))
                .withUserConfiguration(OpenApiConfiguration.class)
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(SpringDocConfigProperties.class, SpringDocConfigProperties::new)
                .withBean(IBotConfigService.class, () -> mock(IBotConfigService.class))
                .withBean(IExternalPlatformStatusService.class, () -> mock(IExternalPlatformStatusService.class))
                .withBean(IUserVoiceUploadCurrentUserService.class, () -> mock(IUserVoiceUploadCurrentUserService.class))
                .run(context -> {
                    String document = MockMvcBuilders.webAppContextSetup(context).build()
                            .perform(get("/v3/api-docs")).andExpect(status().isOk())
                            .andReturn().getResponse().getContentAsString();
                    JsonNode api = context.getBean(ObjectMapper.class).readTree(document);
                    for (String schemaName : List.of("CreateBotConfigRequest", "UpdateBotConfigRequest")) {
                        JsonNode schema = api.path("components").path("schemas").path(schemaName);
                        List<String> required = new ArrayList<>();
                        schema.path("required").forEach(field -> required.add(field.asText()));
                        assertThat(required).containsExactlyInAnyOrder("platform", "configKey");
                        assertThat(schema.path("properties").size()).isEqualTo(4);
                        assertThat(schema.path("properties").has("id")).isFalse();
                        assertThat(schema.path("properties").has("createdTime")).isFalse();
                    }
                    assertThat(api.path("paths").path("/external/config").path("post")
                            .path("requestBody").toString()).contains("CreateBotConfigRequest");
                    assertThat(api.path("paths").path("/external/config/{id}").path("put")
                            .path("requestBody").toString()).contains("UpdateBotConfigRequest");
                    JsonNode upload = api.path("components").path("schemas").path("CreateVoiceUploadRequest");
                    assertThat(upload.path("required").toString()).isEqualTo("[\"audioUrl\"]");
                    assertThat(upload.path("properties").has("userId")).isFalse();
                    assertThat(upload.path("properties").has("id")).isFalse();
                    JsonNode translation = api.path("components").path("schemas").path("CreateVoiceTranslationRequest");
                    assertThat(translation.path("required").toString()).isEqualTo("[\"targetLanguage\"]");
                    assertThat(translation.path("properties").has("voiceUploadId")).isFalse();
                    assertThat(api.path("paths").path("/api/voice-uploads").path("post")
                            .path("requestBody").toString()).contains("CreateVoiceUploadRequest");
                    assertThat(api.path("paths").path("/api/voice-uploads/{id}/translations").path("post")
                            .path("requestBody").toString()).contains("CreateVoiceTranslationRequest");
                });
    }

    @Test
    void missingNullAndBlankRequiredFieldsNeverReachService() throws Exception {
        IBotConfigService service = mock(IBotConfigService.class);
        try (LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean()) {
            validator.afterPropertiesSet();
            MockMvc mvc = mockMvc(service, validator);
            for (String body : List.of("null", "{}", "{\"platform\":\"LINE\"}",
                    "{\"platform\":null,\"configKey\":\"key\"}",
                    "{\"platform\":\" \",\"configKey\":\"key\"}",
                    "{\"platform\":\"LINE\",\"configKey\":\" \",\"id\":\"" + CONFIG_ID + "\"}")) {
                mvc.perform(post("/external/config").contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
                mvc.perform(put("/external/config/{id}", CONFIG_ID)
                                .contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
            }
            verifyNoInteractions(service);
        }
    }

    @Test
    void validRequestsNeedNoOutputFieldsAndAllowClearingOptionalValues() throws Exception {
        IBotConfigService service = mock(IBotConfigService.class);
        try (LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean()) {
            validator.afterPropertiesSet();
            MockMvc mvc = mockMvc(service, validator);
            String body = "{\"platform\":\"LINE\",\"configKey\":\"key\"}";
            mvc.perform(post("/external/config").contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isOk());
            mvc.perform(put("/external/config/{id}", CONFIG_ID)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isOk());
            verify(service).create(new CreateBotConfigRequest("LINE", "key", null, null));
            verify(service).update(CONFIG_ID, new UpdateBotConfigRequest("LINE", "key", null, null));
        }
    }

    @Test
    void oversizedConfigValueAndVoiceUploadFileSizeAreRejectedWithBadRequest() throws Exception {
        IBotConfigService botService = mock(IBotConfigService.class);
        IUserVoiceUploadCurrentUserService voiceService = mock(IUserVoiceUploadCurrentUserService.class);
        try (LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean()) {
            validator.afterPropertiesSet();
            MockMvc botMvc = mockMvc(botService, validator);
            String oversizedValue = "x".repeat(4097);
            String oversizedConfigJson = "{\"platform\":\"LINE\",\"configKey\":\"key\",\"configValue\":\""
                    + oversizedValue + "\"}";
            botMvc.perform(post("/external/config")
                            .contentType(MediaType.APPLICATION_JSON).content(oversizedConfigJson))
                    .andExpect(status().isBadRequest());
            botMvc.perform(put("/external/config/{id}", CONFIG_ID)
                            .contentType(MediaType.APPLICATION_JSON).content(oversizedConfigJson))
                    .andExpect(status().isBadRequest());
            verifyNoInteractions(botService);

            MockMvc voiceMvc = MockMvcBuilders.standaloneSetup(new VoiceUploadController(voiceService))
                    .setCustomArgumentResolvers(new ApiBodyArgumentResolver(new ObjectMapper(), validator),
                            new ApiPathArgumentResolver())
                    .setControllerAdvice(new GlobalExceptionHandler()).build();
            String oversizedUploadJson = "{\"audioUrl\":\"https://example.com/a.wav\",\"fileSize\":104857601}";
            voiceMvc.perform(post("/api/voice-uploads")
                            .contentType(MediaType.APPLICATION_JSON).content(oversizedUploadJson))
                    .andExpect(status().isBadRequest());
            verifyNoInteractions(voiceService);
        }
    }

    private MockMvc mockMvc(IBotConfigService service, LocalValidatorFactoryBean validator) {
        return MockMvcBuilders.standaloneSetup(new ConfigController(service, mock(IExternalPlatformStatusService.class)))
                .setCustomArgumentResolvers(new ApiBodyArgumentResolver(new ObjectMapper(), validator),
                        new ApiPathArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }
}
