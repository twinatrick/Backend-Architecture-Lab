package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiBody;
import com.example.BackendArchitectureLab.Config.ApiBodyArgumentResolver;
import com.example.BackendArchitectureLab.Config.ApiPathArgumentResolver;
import com.example.BackendArchitectureLab.Config.SpringdocConfig;
import com.example.BackendArchitectureLab.Dto.Request.CreateAlertCheckLimitRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateAlertCheckLimitRequest;
import com.example.BackendArchitectureLab.Exception.GlobalExceptionHandler;
import com.example.BackendArchitectureLab.Service.IAlertCheckLimitService;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.util.ClassUtils;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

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

class AlertCheckLimitInputContractTest {
    private static final UUID LIMIT_ID = UUID.fromString("4e28569a-055e-459e-acd7-d76f014fd801");
    private static final Pattern VO_TYPE = Pattern.compile("\\b[A-Za-z_$][A-Za-z0-9_$]*Vo\\b");
    private static final Pattern VO_PACKAGE = Pattern.compile("\\.Vo\\.");

    @Test
    void missingNullOrBlankThresholdInputsNeverReachServiceOrDefaultToZero() throws Exception {
        IAlertCheckLimitService service = mock(IAlertCheckLimitService.class);
        try (LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean()) {
            validator.afterPropertiesSet();
            MockMvc mvc = mockMvc(service, validator);
            List<String> invalidPayloads = List.of(
                    "null",
                    "{}",
                    "{\"tableName\":\"aquark_data\",\"columnName\":\"rain_d\"}",
                    "{\"tableName\":\"aquark_data\",\"columnName\":\"rain_d\",\"limitValue\":null}",
                    "{\"tableName\":\" \",\"columnName\":\"rain_d\",\"limitValue\":10.0}",
                    "{\"tableName\":\"aquark_data\",\"columnName\":\" \",\"limitValue\":10.0}",
                    "{\"tableName\":\"aquark_data\",\"columnName\":\"rain_d\",\"limitValue\":\"invalid\"}"
            );
            for (String body : invalidPayloads) {
                mvc.perform(post("/alertCheckLimit").contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
                mvc.perform(put("/alertCheckLimit/{id}", LIMIT_ID).contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
            }
            mvc.perform(put("/alertCheckLimit/not-a-uuid").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"tableName\":\"aquark_data\",\"columnName\":\"rain_d\",\"limitValue\":10.0}"))
                    .andExpect(status().isBadRequest());
            verifyNoInteractions(service);
        }
    }

    @Test
    void explicitZeroThresholdIsAcceptedAndForgedIdentityIsIgnored() throws Exception {
        IAlertCheckLimitService service = mock(IAlertCheckLimitService.class);
        try (LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean()) {
            validator.afterPropertiesSet();
            MockMvc mvc = mockMvc(service, validator);
            mvc.perform(post("/alertCheckLimit").contentType(MediaType.APPLICATION_JSON).content(
                            "{\"id\":\"00000000-0000-0000-0000-000000000099\",\"createdBy\":\"forged\","
                                    + "\"tableName\":\"aquark_data\",\"columnName\":\"rain_d\",\"limitValue\":0.0}"))
                    .andExpect(status().isOk());
            verify(service).addLimit(argThat(request -> "aquark_data".equals(request.getTableName())
                    && "rain_d".equals(request.getColumnName())
                    && Double.valueOf(0.0).equals(request.getLimitValue())));

            mvc.perform(put("/alertCheckLimit/{id}", LIMIT_ID).contentType(MediaType.APPLICATION_JSON).content(
                            "{\"id\":\"00000000-0000-0000-0000-000000000099\",\"createdBy\":\"forged\","
                                    + "\"tableName\":\"aquark_data\",\"columnName\":\"temperature\",\"limitValue\":25.5}"))
                    .andExpect(status().isOk());
            verify(service).updateLimit(eq(LIMIT_ID), argThat(request -> "aquark_data".equals(request.getTableName())
                    && "temperature".equals(request.getColumnName())
                    && Double.valueOf(25.5).equals(request.getLimitValue())));
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @Import({AlertCheckLimitController.class, SpringdocConfig.class})
    static class OpenApiConfiguration {
    }

    @Test
    void actualOpenApiExposesRequiredThresholdFieldsWithoutServerIdentity() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(SpringDocConfiguration.class, SpringDocWebMvcConfiguration.class))
                .withUserConfiguration(OpenApiConfiguration.class)
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(SpringDocConfigProperties.class, SpringDocConfigProperties::new)
                .withBean(IAlertCheckLimitService.class, () -> mock(IAlertCheckLimitService.class))
                .run(context -> {
                    String document = MockMvcBuilders.webAppContextSetup(context).build()
                            .perform(get("/v3/api-docs")).andExpect(status().isOk())
                            .andReturn().getResponse().getContentAsString();
                    JsonNode api = context.getBean(ObjectMapper.class).readTree(document);
                    for (String schemaName : List.of(
                            CreateAlertCheckLimitRequest.class.getSimpleName(),
                            UpdateAlertCheckLimitRequest.class.getSimpleName())) {
                        JsonNode schema = api.path("components").path("schemas").path(schemaName);
                        List<String> required = new ArrayList<>();
                        schema.path("required").forEach(field -> required.add(field.asText()));
                        assertThat(required).containsExactlyInAnyOrder("tableName", "columnName", "limitValue");
                        assertThat(schema.path("properties").size()).isEqualTo(3);
                        assertThat(schema.path("properties").has("id")).isFalse();
                        assertThat(schema.path("properties").has("createdBy")).isFalse();
                    }
                    assertThat(api.path("paths").path("/alertCheckLimit").path("post").path("requestBody").toString())
                            .contains(CreateAlertCheckLimitRequest.class.getSimpleName());
                    assertThat(api.path("paths").path("/alertCheckLimit/{id}").path("put").path("requestBody").toString())
                            .contains(UpdateAlertCheckLimitRequest.class.getSimpleName());
                });
    }

    @Test
    void alertLimitControllerNeverAcceptsViewObjectRequestBodies() throws Exception {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        List<String> violations = new ArrayList<>();
        int controllerCount = 0;
        for (var candidate : scanner.findCandidateComponents("com.example.BackendArchitectureLab.Controller")) {
            Class<?> controller = ClassUtils.forName(candidate.getBeanClassName(), getClass().getClassLoader());
            controllerCount++;
            for (Method method : controller.getDeclaredMethods()) {
                for (Parameter parameter : method.getParameters()) {
                    String typeName = parameter.getParameterizedType().getTypeName();
                    if (parameter.isAnnotationPresent(ApiBody.class)
                            && (VO_TYPE.matcher(typeName).find() || VO_PACKAGE.matcher(typeName).find())) {
                        violations.add(controller.getName() + "#" + method.getName());
                    }
                }
            }
        }
        assertThat(controllerCount).isPositive();
        assertThat(violations).isEmpty();
    }

    private MockMvc mockMvc(IAlertCheckLimitService service, LocalValidatorFactoryBean validator) {
        ObjectMapper mapper = new ObjectMapper().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        return MockMvcBuilders.standaloneSetup(new AlertCheckLimitController(service))
                .setCustomArgumentResolvers(new ApiBodyArgumentResolver(mapper, validator), new ApiPathArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }
}
