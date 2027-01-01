package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Aop.LocalPermissionValidator;
import com.example.BackendArchitectureLab.Aop.PermissionCheck;
import com.example.BackendArchitectureLab.Config.ApiResolverWebMvcConfig;
import com.example.BackendArchitectureLab.Config.SpringdocConfig;
import com.example.BackendArchitectureLab.Exception.GlobalExceptionHandler;
import com.example.BackendArchitectureLab.Security.IgnoreUrlsProvider;
import com.example.BackendArchitectureLab.Security.JwtAuthenticationToken;
import com.example.BackendArchitectureLab.Security.JwtSecurityConfig;
import com.example.BackendArchitectureLab.Service.IChatService;
import com.example.BackendArchitectureLab.Service.IChatCurrentUserService;
import com.example.BackendArchitectureLab.Service.ILearnService;
import com.example.BackendArchitectureLab.Service.ITtsRefAudioService;
import com.example.BackendArchitectureLab.Service.ITtsService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.JsonNode;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.validation.ValidationAutoConfiguration;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AiIngressSecurityTest {
    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @EnableAspectJAutoProxy(proxyTargetClass = true)
    @Import({JwtSecurityConfig.class, IgnoreUrlsProvider.class, PermissionCheck.class,
            ApiResolverWebMvcConfig.class, GlobalExceptionHandler.class,
            AiController.class, SttController.class, TtsRefAudioController.class,
            LearnController.class, AiStreamController.class})
    static class TestConfiguration {
    }

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
            .withUserConfiguration(TestConfiguration.class)
            .withPropertyValues("spring.application.name=external-api-service",
                    "jwt.secret.use=ai-ingress-test-only-secret-at-least-32-bytes")
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withBean(LocalPermissionValidator.class, () -> mock(LocalPermissionValidator.class))
            .withBean(IChatService.class, () -> mock(IChatService.class))
            .withBean(IChatCurrentUserService.class, () -> mock(IChatCurrentUserService.class))
            .withBean(ITtsService.class, () -> mock(ITtsService.class))
            .withBean(ILearnService.class, () -> mock(ILearnService.class))
            .withBean(ITtsRefAudioService.class, () -> mock(ITtsRefAudioService.class));

    @Test
    void absentAndInvalidTokensAre401BeforePermissionOrBusinessCalls() {
        runner.run(context -> {
            MockMvc mvc = mvc(context);
            for (MockHttpServletRequestBuilder request : requests()) {
                mvc.perform(request).andExpect(status().isUnauthorized());
            }
            mvc.perform(post("/ai/tts").header("Authorization", "Bearer invalid-token")
                            .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"hello\",\"language\":\"en\"}"))
                    .andExpect(status().isUnauthorized());
            verifyNoInteractions(context.getBean(LocalPermissionValidator.class),
                    context.getBean(IChatService.class), context.getBean(ITtsService.class),
                    context.getBean(IChatCurrentUserService.class),
                    context.getBean(ILearnService.class), context.getBean(ITtsRefAudioService.class));
        });
    }

    @Test
    void validTokenWithoutPermissionIs403ForEveryIngress() {
        runner.run(context -> {
            String token = token(context);
            MockMvc mvc = mvc(context);
            for (MockHttpServletRequestBuilder request : requests()) {
                mvc.perform(request.header("Authorization", token)).andExpect(status().isForbidden());
            }
            verifyNoInteractions(context.getBean(IChatService.class), context.getBean(ITtsService.class),
                    context.getBean(IChatCurrentUserService.class),
                    context.getBean(ILearnService.class), context.getBean(ITtsRefAudioService.class));
        });
    }

    @Test
    void authorizedTokenUsesExactPermissionPathAndReachesService() {
        runner.run(context -> {
            LocalPermissionValidator permissions = context.getBean(LocalPermissionValidator.class);
            when(permissions.validate("admin@example.test", "ExternalApi", "Ai", "Edit")).thenReturn(true);
            mvc(context).perform(requests().getFirst().header("Authorization", token(context)))
                    .andExpect(status().isOk());
            verify(permissions).validate("admin@example.test", "ExternalApi", "Ai", "Edit");
            verify(context.getBean(ITtsService.class)).synthesize("hello", "en");
            when(context.getBean(ITtsService.class).synthesize("hello", "en"))
                    .thenThrow(new AccessDeniedException("內部權限診斷"));
            mvc(context).perform(requests().getFirst().header("Authorization", token(context)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.message").value("Forbidden"));
        });
    }

    @Test
    void permissionDependencyFailureIs503WithoutExposingDiagnostic() {
        runner.run(context -> {
            when(context.getBean(LocalPermissionValidator.class).validate(anyString(), anyString(), anyString(), anyString()))
                    .thenThrow(new IllegalStateException("private-host secret-token"));
            mvc(context).perform(requests().getFirst().header("Authorization", token(context)))
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.message").value("權限服務暫時無法使用"));
            verifyNoInteractions(context.getBean(ITtsService.class));
        });
    }

    @Test
    void referenceAudioRequiresItsOwnPermissionEvenWhenAiPermissionIsGranted() {
        runner.run(context -> {
            LocalPermissionValidator permissions = context.getBean(LocalPermissionValidator.class);
            when(permissions.validate("admin@example.test", "ExternalApi", "Ai", "Edit")).thenReturn(true);
            MockMvc mvc = mvc(context);
            String token = token(context);
            mvc.perform(multipart("/external/tts/ref-audio").file(audio())
                            .param("channel", "gf-default").param("text", "hello")
                            .header("Authorization", token))
                    .andExpect(status().isForbidden());
            verifyNoInteractions(context.getBean(ITtsRefAudioService.class));
            when(permissions.validate("admin@example.test", "ExternalApi", "TtsRefAudio", "Edit")).thenReturn(true);
            mvc.perform(multipart("/external/tts/ref-audio").file(audio())
                            .param("channel", "gf-default").param("text", "hello").param("lang", "en")
                            .header("Authorization", token))
                    .andExpect(status().isOk());
            verify(context.getBean(ITtsRefAudioService.class)).upload(eq("gf-default"), any(), eq("hello"), eq("en"));
        });
    }

    private MockMvc mvc(WebApplicationContext context) {
        return MockMvcBuilders.webAppContextSetup(context)
                .addFilters(context.getBean(FilterChainProxy.class)).build();
    }

    @Test
    void generatedOpenApiDescribesAudioAsRequiredMultipartFileRatherThanQuery() {
        runner.withConfiguration(AutoConfigurations.of(SpringDocConfiguration.class, SpringDocWebMvcConfiguration.class))
                .withUserConfiguration(SpringdocConfig.class)
                .withBean(SpringDocConfigProperties.class, SpringDocConfigProperties::new)
                .run(context -> {
                    String document = mvc(context).perform(get("/v3/api-docs"))
                            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
                    JsonNode api = context.getBean(ObjectMapper.class).readTree(document);
                    for (String path : List.of("/stt/whisper", "/stt/sensevoice", "/stt/v1/{lan}/{mode}", "/external/tts/ref-audio")) {
                        JsonNode operation = api.path("paths").path(path).path("post");
                        assertThat(operation.isMissingNode()).as(path).isFalse();
                        for (JsonNode parameter : operation.path("parameters")) {
                            assertThat(parameter.path("name").asText()).as(path + " query").isNotEqualTo("file");
                            if (List.of("language", "mode", "lang").contains(parameter.path("name").asText())
                                    && "query".equals(parameter.path("in").asText())) {
                                assertThat(parameter.path("required").asBoolean()).as(path + " 預設值參數可省略").isFalse();
                            }
                        }
                        JsonNode body = operation.path("requestBody");
                        assertThat(body.path("required").asBoolean()).as(path + " required body: " + operation).isTrue();
                        JsonNode schema = body.path("content").path("multipart/form-data").path("schema");
                        if (schema.has("$ref")) {
                            schema = api.at(schema.path("$ref").asText().substring(1));
                        }
                        assertThat(schema.path("properties").path("file").path("format").asText()).as(path).isEqualTo("binary");
                        assertThat(schema.path("required").toString()).as(path).contains("\"file\"");
                    }
                });
    }

    private String token(WebApplicationContext context) throws Exception {
        return "Bearer " + context.getBean(JwtAuthenticationToken.class).generateJWT("admin@example.test");
    }

    private List<MockHttpServletRequestBuilder> requests() {
        return List.of(
                post("/ai/tts").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"text\":\"hello\",\"language\":\"en\"}"),
                post("/ai/chat").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"messages\":[{\"role\":\"user\",\"content\":\"hello\"}]}"),
                post("/ai/stream/chat").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"messages\":[{\"role\":\"user\",\"content\":\"hello\"}]}"),
                multipart("/stt/v1/zh/none").file(audio()),
                multipart("/stt/whisper").file(audio()),
                multipart("/stt/sensevoice").file(audio()),
                multipart("/external/tts/ref-audio").file(audio())
                        .param("channel", "gf-default").param("text", "hello").param("lang", "en"));
    }

    private MockMultipartFile audio() {
        return new MockMultipartFile("file", "voice.wav", "audio/wav", new byte[]{1, 2});
    }
}
