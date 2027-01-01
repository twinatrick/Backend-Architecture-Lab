package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Config.ApiBodyArgumentResolver;
import com.example.BackendArchitectureLab.Config.ApiPathArgumentResolver;
import com.example.BackendArchitectureLab.Config.SpringdocConfig;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiBody;
import com.example.BackendArchitectureLab.Dto.Request.CreateUserJobLinkRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateUserJobLinkRequest;
import com.example.BackendArchitectureLab.Exception.GlobalExceptionHandler;
import com.example.BackendArchitectureLab.Service.IUserJobLinkService;
import com.example.BackendArchitectureLab.Service.IJobPostingService;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UserJobLinkInputContractTest {
    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID JOB_ID = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final String LINK_ID = "00000000-0000-0000-0000-000000000003";

    @Test
    void missingNullAndMalformedRelationshipsNeverReachService() throws Exception {
        IUserJobLinkService service = mock(IUserJobLinkService.class);
        try (LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean()) {
            validator.afterPropertiesSet();
            MockMvc mvc = mockMvc(service, validator);
            for (String body : List.of("null", "{}", "{\"userId\":\"" + USER_ID + "\"}",
                    "{\"jobPostingId\":\"" + JOB_ID + "\"}",
                    "{\"userId\":null,\"jobPostingId\":\"" + JOB_ID + "\"}",
                    "{\"userId\":\"not-a-uuid\",\"jobPostingId\":\"" + JOB_ID + "\"}",
                    "{\"userId\":\"" + USER_ID + "\",\"jobPostingId\":\"not-a-uuid\"}")) {
                mvc.perform(post("/user-job-link").contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
            }
            mvc.perform(put("/user-job-link/{id}", LINK_ID).contentType(MediaType.APPLICATION_JSON).content("null"))
                    .andExpect(status().isBadRequest());
            mvc.perform(get("/user-job-link/not-a-uuid")).andExpect(status().isBadRequest());
            mvc.perform(get("/user-job-link/user/not-a-uuid")).andExpect(status().isBadRequest());
            mvc.perform(get("/user-job-link/job-posting/not-a-uuid")).andExpect(status().isBadRequest());
            verifyNoInteractions(service);
        }
    }

    @Test
    void inputModelsAcceptOnlyEditableFieldsAndUsePathIdentity() throws Exception {
        IUserJobLinkService service = mock(IUserJobLinkService.class);
        try (LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean()) {
            validator.afterPropertiesSet();
            MockMvc mvc = mockMvc(service, validator);
            mvc.perform(post("/user-job-link").contentType(MediaType.APPLICATION_JSON).content(
                            "{\"userId\":\"" + USER_ID + "\",\"jobPostingId\":\"" + JOB_ID
                                    + "\",\"id\":\"forged\",\"createdBy\":\"forged\"}"))
                    .andExpect(status().isOk());
            verify(service).createUserJobLink(argThat(request -> USER_ID.equals(request.getUserId())
                    && JOB_ID.equals(request.getJobPostingId()) && request.getUserNotes() == null));
            mvc.perform(put("/user-job-link/{id}", LINK_ID).contentType(MediaType.APPLICATION_JSON).content(
                            "{\"id\":\"forged\",\"userId\":\"forged\",\"jobPostingId\":\"forged\",\"userNotes\":\"\"}"))
                    .andExpect(status().isOk());
            verify(service).updateUserJobLink(eq(LINK_ID), argThat(request -> "".equals(request.getUserNotes())
                    && request.getGeminiFeedback() == null));
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @Import({UserJobLinkController.class, JobPostingController.class, SpringdocConfig.class})
    static class OpenApiConfiguration {
    }

    @Test
    void actualOpenApiSeparatesCreationRequirementsFromUpdateFields() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(SpringDocConfiguration.class, SpringDocWebMvcConfiguration.class))
                .withUserConfiguration(OpenApiConfiguration.class)
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(SpringDocConfigProperties.class, SpringDocConfigProperties::new)
                .withBean(IUserJobLinkService.class, () -> mock(IUserJobLinkService.class))
                .withBean(IJobPostingService.class, () -> mock(IJobPostingService.class))
                .run(context -> {
                    String document = MockMvcBuilders.webAppContextSetup(context).build()
                            .perform(get("/v3/api-docs")).andExpect(status().isOk())
                            .andReturn().getResponse().getContentAsString();
                    JsonNode api = context.getBean(ObjectMapper.class).readTree(document);
                    JsonNode create = api.path("components").path("schemas").path("CreateUserJobLinkRequest");
                    List<String> required = new ArrayList<>();
                    create.path("required").forEach(field -> required.add(field.asText()));
                    assertThat(required).containsExactlyInAnyOrder("userId", "jobPostingId");
                    assertThat(create.path("properties").size()).isEqualTo(4);
                    assertThat(create.path("properties").path("userId").path("format").asText()).isEqualTo("uuid");
                    JsonNode update = api.path("components").path("schemas").path("UpdateUserJobLinkRequest");
                    assertThat(update.path("required").size()).isZero();
                    assertThat(update.path("properties").size()).isEqualTo(2);
                    for (String forbidden : List.of("id", "userId", "jobPostingId", "createdBy", "createdTime")) {
                        assertThat(update.path("properties").has(forbidden)).isFalse();
                    }
                    assertThat(api.path("paths").path("/user-job-link").path("post").path("requestBody").toString())
                            .contains(CreateUserJobLinkRequest.class.getSimpleName());
                    assertThat(api.path("paths").path("/user-job-link/{id}").path("put").path("requestBody").toString())
                            .contains(UpdateUserJobLinkRequest.class.getSimpleName());
                    JsonNode jobUpdate = api.path("components").path("schemas").path("UpdateJobPostingRequest");
                    assertThat(jobUpdate.path("properties").size()).isEqualTo(9);
                    assertThat(jobUpdate.path("required").size()).isZero();
                    assertThat(jobUpdate.path("properties").has("id")).isFalse();
                    assertThat(jobUpdate.path("properties").has("companyName")).isFalse();
                    assertThat(jobUpdate.path("properties").has("createdBy")).isFalse();
                    assertThat(api.path("paths").path("/job-posting/{id}").path("put").path("requestBody").toString())
                            .contains("UpdateJobPostingRequest");
                });
    }

    @Test
    void jobControllersNoLongerAcceptViewObjectRequestBodies() throws Exception {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        List<String> violations = new ArrayList<>();
        int controllerCount = 0;
        for (var candidate : scanner.findCandidateComponents("com.example.BackendArchitectureLab.Controller")) {
            Class<?> controller = ClassUtils.forName(candidate.getBeanClassName(), getClass().getClassLoader());
            controllerCount++;
            for (Method method : controller.getDeclaredMethods()) {
                for (Parameter parameter : method.getParameters()) {
                    if (parameter.isAnnotationPresent(ApiBody.class)
                            && parameter.getParameterizedType().getTypeName().matches(".*\\b[A-Za-z_$][A-Za-z0-9_$]*Vo\\b.*")) {
                        violations.add(controller.getName() + "#" + method.getName());
                    }
                }
            }
        }
        assertThat(controllerCount).isPositive();
        assertThat(violations).isEmpty();
    }

    private MockMvc mockMvc(IUserJobLinkService service, LocalValidatorFactoryBean validator) {
        ObjectMapper mapper = new ObjectMapper().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        return MockMvcBuilders.standaloneSetup(new UserJobLinkController(service))
                .setCustomArgumentResolvers(new ApiBodyArgumentResolver(mapper, validator), new ApiPathArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }
}
