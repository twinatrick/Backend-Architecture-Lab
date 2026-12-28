package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiBody;
import com.example.BackendArchitectureLab.Config.ApiBodyArgumentResolver;
import com.example.BackendArchitectureLab.Config.ApiPathArgumentResolver;
import com.example.BackendArchitectureLab.Config.SpringdocConfig;
import com.example.BackendArchitectureLab.Dto.Request.BindProjectSkillRequest;
import com.example.BackendArchitectureLab.Dto.Request.CreateProjectRequest;
import com.example.BackendArchitectureLab.Dto.Request.CreateSkillLevelRequest;
import com.example.BackendArchitectureLab.Dto.Request.CreateSkillRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateProjectRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateSkillLevelRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateSkillRequest;
import com.example.BackendArchitectureLab.Exception.GlobalExceptionHandler;
import com.example.BackendArchitectureLab.Service.IProjectCommandService;
import com.example.BackendArchitectureLab.Service.IProjectCurrentUserService;
import com.example.BackendArchitectureLab.Service.IProjectQueryService;
import com.example.BackendArchitectureLab.Service.IProjectSkillCurrentUserService;
import com.example.BackendArchitectureLab.Service.IProjectSkillService;
import com.example.BackendArchitectureLab.Service.IProjectUserBindingService;
import com.example.BackendArchitectureLab.Service.ISkillCurrentUserService;
import com.example.BackendArchitectureLab.Service.ISkillService;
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
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.util.ClassUtils;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CompetencyInputContractTest {
    private static final UUID RESOURCE_ID = UUID.fromString("4e28569a-055e-459e-acd7-d76f014fd801");
    private static final UUID SKILL_ID = UUID.fromString("4e28569a-055e-459e-acd7-d76f014fd802");
    private static final UUID USER_ID = UUID.fromString("4e28569a-055e-459e-acd7-d76f014fd803");
    private static final UUID LEVEL_ID = UUID.fromString("4e28569a-055e-459e-acd7-d76f014fd804");
    private static final Pattern VO_TYPE = Pattern.compile("\\b[A-Za-z_$][A-Za-z0-9_$]*Vo\\b");
    private static final Pattern VO_PACKAGE = Pattern.compile("\\.Vo\\.");
    private static final Pattern RPC_VERB_SEGMENT = Pattern.compile(
            "/(add|create|insert|save|update|modify|edit|delete|remove|del|get|fetch|query|list|find|bind|unbind)"
                    + "(?:[A-Z0-9_-]|$)|[A-Za-z0-9_-]+(?:Bind|Unbind)[A-Z]"
    );

    @Test
    void invalidSkillSkillLevelAndProjectInputsReturnBadRequestWithoutTouchingServices() throws Exception {
        ISkillService skillService = mock(ISkillService.class);
        ISkillCurrentUserService skillCurrentUserService = mock(ISkillCurrentUserService.class);
        IProjectCommandService projectCommandService = mock(IProjectCommandService.class);
        IProjectQueryService projectQueryService = mock(IProjectQueryService.class);
        IProjectSkillService projectSkillService = mock(IProjectSkillService.class);
        IProjectCurrentUserService projectCurrentUserService = mock(IProjectCurrentUserService.class);

        try (LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean()) {
            validator.afterPropertiesSet();
            MockMvc mvc = mockMvc(
                    skillService,
                    skillCurrentUserService,
                    projectCommandService,
                    projectQueryService,
                    projectSkillService,
                    projectCurrentUserService,
                    validator
            );

            List<String> invalidNamedPayloads = List.of(
                    "null",
                    "{}",
                    "{\"name\":\" \"}",
                    "{\"name\":\"Java\",\"userIds\":[null]}",
                    "{\"name\":\"Java\",\"userIds\":[\"not-a-uuid\"]}"
            );
            for (String body : invalidNamedPayloads) {
                mvc.perform(post("/skill").contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
                mvc.perform(put("/skill/{id}", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
                mvc.perform(post("/project").contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
                mvc.perform(put("/project/{id}", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
            }
            String oversizedUserIds = IntStream.range(0, 101)
                    .mapToObj(index -> "\"" + UUID.randomUUID() + "\"")
                    .collect(Collectors.joining(","));
            String oversizedPayload = "{\"name\":\"Java\",\"userIds\":[" + oversizedUserIds + "]}";
            mvc.perform(post("/skill").contentType(MediaType.APPLICATION_JSON).content(oversizedPayload))
                    .andExpect(status().isBadRequest());
            mvc.perform(post("/project").contentType(MediaType.APPLICATION_JSON).content(oversizedPayload))
                    .andExpect(status().isBadRequest());

            List<String> invalidCreateLevelPayloads = List.of(
                    "null",
                    "{}",
                    "{\"levelValue\":1,\"title\":\"初學\"}",
                    "{\"skillId\":\"" + SKILL_ID + "\",\"levelValue\":0,\"title\":\"初學\"}",
                    "{\"skillId\":\"" + SKILL_ID + "\",\"levelValue\":1,\"title\":\" \"}",
                    "{\"skillId\":\"bad-uuid\",\"levelValue\":1,\"title\":\"初學\"}"
            );
            for (String body : invalidCreateLevelPayloads) {
                mvc.perform(post("/skill/level").contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
            }

            List<String> invalidUpdateLevelPayloads = List.of(
                    "null",
                    "{}",
                    "{\"levelValue\":0,\"title\":\"進階\"}",
                    "{\"levelValue\":2,\"title\":\" \"}",
                    "{\"title\":\"進階\"}"
            );
            for (String body : invalidUpdateLevelPayloads) {
                mvc.perform(put("/skill/level/{id}", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
            }

            for (String body : List.of("null", "{}", "{\"skillId\":\"" + SKILL_ID + "\"}")) {
                mvc.perform(post("/project/{projectId}/skills", RESOURCE_ID)
                                .contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
            }

            int bindSkillStatus = mvc.perform(post("/project/bindSkill").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"projectId\":\"" + RESOURCE_ID + "\",\"skillId\":\"" + SKILL_ID
                                    + "\",\"skillLevelId\":\"" + LEVEL_ID + "\"}"))
                    .andReturn().getResponse().getStatus();
            assertThat(bindSkillStatus).isIn(404, 405);

            mvc.perform(put("/skill/not-a-uuid").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Java\"}"))
                    .andExpect(status().isBadRequest());
            mvc.perform(put("/skill/level/not-a-uuid").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"levelValue\":2,\"title\":\"進階\"}"))
                    .andExpect(status().isBadRequest());
            mvc.perform(delete("/project/not-a-uuid"))
                    .andExpect(status().isBadRequest());
            int removedPersonalBindStatus = mvc.perform(post("/project/personal/{projectId}/skill/bind", RESOURCE_ID)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"skillId\":\"" + SKILL_ID + "\",\"skillLevelId\":\"" + LEVEL_ID + "\"}"))
                    .andReturn().getResponse().getStatus();
            assertThat(removedPersonalBindStatus).isIn(404, 405);

            verifyNoInteractions(
                    skillService,
                    skillCurrentUserService,
                    projectCommandService,
                    projectQueryService,
                    projectSkillService,
                    projectCurrentUserService
            );
        }
    }

    @Test
    void validPayloadsBindCleanlyAndIgnoreForgedServerFields() throws Exception {
        ISkillService skillService = mock(ISkillService.class);
        ISkillCurrentUserService skillCurrentUserService = mock(ISkillCurrentUserService.class);
        IProjectCommandService projectCommandService = mock(IProjectCommandService.class);
        IProjectQueryService projectQueryService = mock(IProjectQueryService.class);
        IProjectSkillService projectSkillService = mock(IProjectSkillService.class);
        IProjectCurrentUserService projectCurrentUserService = mock(IProjectCurrentUserService.class);

        try (LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean()) {
            validator.afterPropertiesSet();
            MockMvc mvc = mockMvc(
                    skillService,
                    skillCurrentUserService,
                    projectCommandService,
                    projectQueryService,
                    projectSkillService,
                    projectCurrentUserService,
                    validator
            );

            mvc.perform(put("/skill/{id}", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON).content(
                            "{\"id\":\"00000000-0000-0000-0000-000000000099\",\"createdBy\":\"forged\","
                                    + "\"name\":\"Java 21\",\"userIds\":[\"" + USER_ID + "\"]}"))
                    .andExpect(status().isOk());
            verify(skillService).updateSkill(eq(RESOURCE_ID), argThat(request ->
                    "Java 21".equals(request.getName()) && List.of(USER_ID).equals(request.getUserIds())));

            mvc.perform(put("/skill/level/{id}", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON).content(
                            "{\"id\":\"00000000-0000-0000-0000-000000000099\","
                                    + "\"skillId\":\"00000000-0000-0000-0000-000000000088\","
                                    + "\"levelValue\":3,\"title\":\"精通\",\"description\":\"可主導架構\"}"))
                    .andExpect(status().isOk());
            verify(skillService).updateSkillLevel(eq(RESOURCE_ID), argThat(request ->
                    Integer.valueOf(3).equals(request.getLevelValue())
                            && "精通".equals(request.getTitle())
                            && "可主導架構".equals(request.getDescription())));

            mvc.perform(post("/project").contentType(MediaType.APPLICATION_JSON).content(
                            "{\"id\":\"00000000-0000-0000-0000-000000000099\",\"version\":99,"
                                    + "\"name\":\"微服務實驗室\",\"description\":\"架構演進\"}"))
                    .andExpect(status().isOk());
            verify(projectCommandService).addProject(argThat(request ->
                    "微服務實驗室".equals(request.getName())
                            && "架構演進".equals(request.getDescription())
                            && request.getUserIds() == null));

            mvc.perform(post("/project/{projectId}/skills", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON).content(
                            "{\"projectId\":\"00000000-0000-0000-0000-000000000099\","
                                    + "\"skillId\":\"" + SKILL_ID + "\",\"skillLevelId\":\"" + LEVEL_ID + "\"}"))
                    .andExpect(status().isOk());
            verify(skillService).bindProjectSkill(RESOURCE_ID.toString(), SKILL_ID.toString(), LEVEL_ID.toString());
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @Import({
            SkillController.class,
            SkillLevelController.class,
            ProjectController.class,
            ProjectManagementController.class,
            PersonalProjectController.class,
            SpringdocConfig.class
    })
    static class OpenApiConfiguration {
    }

    @Test
    void actualOpenApiExposesDedicatedCompetencyRequestSchemasWithoutServerFields() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(SpringDocConfiguration.class, SpringDocWebMvcConfiguration.class))
                .withUserConfiguration(OpenApiConfiguration.class)
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(SpringDocConfigProperties.class, SpringDocConfigProperties::new)
                .withBean(ISkillService.class, () -> mock(ISkillService.class))
                .withBean(ISkillCurrentUserService.class, () -> mock(ISkillCurrentUserService.class))
                .withBean(IProjectCommandService.class, () -> mock(IProjectCommandService.class))
                .withBean(IProjectQueryService.class, () -> mock(IProjectQueryService.class))
                .withBean(IProjectSkillService.class, () -> mock(IProjectSkillService.class))
                .withBean(IProjectSkillCurrentUserService.class, () -> mock(IProjectSkillCurrentUserService.class))
                .withBean(IProjectUserBindingService.class, () -> mock(IProjectUserBindingService.class))
                .withBean(IProjectCurrentUserService.class, () -> mock(IProjectCurrentUserService.class))
                .run(context -> {
                    String document = MockMvcBuilders.webAppContextSetup(context).build()
                            .perform(get("/v3/api-docs")).andExpect(status().isOk())
                            .andReturn().getResponse().getContentAsString();
                    JsonNode root = context.getBean(ObjectMapper.class).readTree(document);
                    JsonNode paths = root.path("paths");
                    assertThat(paths.has("/project/bindSkill")).isFalse();
                    assertThat(paths.path("/project/{projectId}/skills").has("post")).isTrue();
                    assertThat(paths.has("/project/personal/{projectId}/skill/bind")).isFalse();
                    assertThat(paths.path("/project/personal/{projectId}/skills").has("post")).isTrue();

                    JsonNode schemas = root.path("components").path("schemas");

                    for (String skillSchemaName : List.of(
                            CreateSkillRequest.class.getSimpleName(),
                            UpdateSkillRequest.class.getSimpleName())) {
                        JsonNode schema = schemas.path(skillSchemaName);
                        assertThat(requiredFields(schema)).containsExactly("name");
                        assertThat(schema.path("properties").size()).isEqualTo(4);
                        assertNoAuditOrIdFields(schema);
                    }

                    for (String projectSchemaName : List.of(
                            CreateProjectRequest.class.getSimpleName(),
                            UpdateProjectRequest.class.getSimpleName())) {
                        JsonNode schema = schemas.path(projectSchemaName);
                        assertThat(requiredFields(schema)).containsExactly("name");
                        assertThat(schema.path("properties").size()).isEqualTo(3);
                        assertNoAuditOrIdFields(schema);
                    }

                    JsonNode createLevelSchema = schemas.path(CreateSkillLevelRequest.class.getSimpleName());
                    assertThat(requiredFields(createLevelSchema))
                            .containsExactlyInAnyOrder("skillId", "levelValue", "title");
                    assertThat(createLevelSchema.path("properties").size()).isEqualTo(4);
                    assertNoAuditOrIdFields(createLevelSchema);

                    JsonNode updateLevelSchema = schemas.path(UpdateSkillLevelRequest.class.getSimpleName());
                    assertThat(requiredFields(updateLevelSchema))
                            .containsExactlyInAnyOrder("levelValue", "title");
                    assertThat(updateLevelSchema.path("properties").size()).isEqualTo(3);
                    assertThat(updateLevelSchema.path("properties").has("skillId")).isFalse();
                    assertNoAuditOrIdFields(updateLevelSchema);

                    JsonNode bindSkillSchema = schemas.path(BindProjectSkillRequest.class.getSimpleName());
                    assertThat(requiredFields(bindSkillSchema))
                            .containsExactlyInAnyOrder("skillId", "skillLevelId");
                    assertThat(bindSkillSchema.path("properties").size()).isEqualTo(2);
                    assertThat(bindSkillSchema.path("properties").has("projectId")).isFalse();
                    assertNoAuditOrIdFields(bindSkillSchema);
                });
    }

    @Test
    void competencyModuleControllersNeverAcceptViewObjectBodiesOrRpcVerbRoutes() throws Exception {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        List<String> voViolations = new ArrayList<>();
        List<String> routeViolations = new ArrayList<>();
        int controllerCount = 0;
        for (var candidate : scanner.findCandidateComponents("com.example.BackendArchitectureLab.Controller")) {
            Class<?> controller = ClassUtils.forName(candidate.getBeanClassName(), getClass().getClassLoader());
            controllerCount++;
            RequestMapping classMapping = AnnotatedElementUtils.findMergedAnnotation(controller, RequestMapping.class);
            String[] prefixes = classMapping != null && classMapping.path().length > 0
                    ? classMapping.path()
                    : new String[]{""};
            for (Method method : controller.getDeclaredMethods()) {
                for (Parameter parameter : method.getParameters()) {
                    String typeName = parameter.getParameterizedType().getTypeName();
                    if (parameter.isAnnotationPresent(ApiBody.class)
                            && (VO_TYPE.matcher(typeName).find() || VO_PACKAGE.matcher(typeName).find())) {
                        voViolations.add(controller.getName() + "#" + method.getName() + "(" + typeName + ")");
                    }
                }
                RequestMapping methodMapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                if (methodMapping != null) {
                    String[] methodPaths = methodMapping.path().length > 0 ? methodMapping.path() : new String[]{""};
                    for (String prefix : prefixes) {
                        for (String subPath : methodPaths) {
                            String fullPath = (prefix + subPath).replaceAll("//+", "/");
                            if (RPC_VERB_SEGMENT.matcher(fullPath).find()) {
                                routeViolations.add(controller.getSimpleName() + "#" + method.getName() + " -> " + fullPath);
                            }
                        }
                    }
                }
            }
        }
        assertThat(controllerCount).isGreaterThanOrEqualTo(8);
        assertThat(voViolations).isEmpty();
        assertThat(routeViolations).isEmpty();
    }

    private static List<String> requiredFields(JsonNode schema) {
        List<String> required = new ArrayList<>();
        schema.path("required").forEach(field -> required.add(field.asText()));
        return required;
    }

    private static void assertNoAuditOrIdFields(JsonNode schema) {
        JsonNode props = schema.path("properties");
        assertThat(props.has("id")).isFalse();
        assertThat(props.has("version")).isFalse();
        assertThat(props.has("createdBy")).isFalse();
        assertThat(props.has("createdTime")).isFalse();
        assertThat(props.has("updatedBy")).isFalse();
        assertThat(props.has("updatedTime")).isFalse();
    }

    private static MockMvc mockMvc(
            ISkillService skillService,
            ISkillCurrentUserService skillCurrentUserService,
            IProjectCommandService projectCommandService,
            IProjectQueryService projectQueryService,
            IProjectSkillService projectSkillService,
            IProjectCurrentUserService projectCurrentUserService,
            LocalValidatorFactoryBean validator
    ) {
        ObjectMapper mapper = new ObjectMapper().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        return MockMvcBuilders.standaloneSetup(
                        new SkillController(skillService, skillCurrentUserService),
                        new SkillLevelController(skillService),
                        new ProjectController(
                                projectCommandService,
                                projectQueryService,
                                projectSkillService,
                                projectCurrentUserService
                        ),
                        new ProjectManagementController(mock(IProjectUserBindingService.class), skillService),
                        new PersonalProjectController(projectCurrentUserService, mock(IProjectSkillCurrentUserService.class))
                )
                .setCustomArgumentResolvers(new ApiBodyArgumentResolver(mapper, validator), new ApiPathArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }
}
