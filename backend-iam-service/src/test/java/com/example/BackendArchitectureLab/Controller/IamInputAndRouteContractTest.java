package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiBody;
import com.example.BackendArchitectureLab.Config.ApiBodyArgumentResolver;
import com.example.BackendArchitectureLab.Config.ApiPathArgumentResolver;
import com.example.BackendArchitectureLab.Config.SpringdocConfig;
import com.example.BackendArchitectureLab.Dto.Request.BatchFunctionRequest;
import com.example.BackendArchitectureLab.Dto.Request.CreateFunctionRequest;
import com.example.BackendArchitectureLab.Dto.Request.CreateRoleRequest;
import com.example.BackendArchitectureLab.Dto.Request.CreateUserRequest;
import com.example.BackendArchitectureLab.Dto.Request.FunctionRolesRequest;
import com.example.BackendArchitectureLab.Dto.Request.RoleUsersRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateFunctionRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateRoleRequest;
import com.example.BackendArchitectureLab.Dto.Request.UpdateUserRequest;
import com.example.BackendArchitectureLab.Dto.Request.UserRolesRequest;
import com.example.BackendArchitectureLab.Exception.GlobalExceptionHandler;
import com.example.BackendArchitectureLab.Service.IAuthService;
import com.example.BackendArchitectureLab.Service.IFunctionCommandService;
import com.example.BackendArchitectureLab.Service.IFunctionHierarchyService;
import com.example.BackendArchitectureLab.Service.IFunctionQueryService;
import com.example.BackendArchitectureLab.Service.IRoleService;
import com.example.BackendArchitectureLab.Service.IUserService;
import com.example.BackendArchitectureLab.Vo.UserVo;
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
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class IamInputAndRouteContractTest {
    private static final UUID RESOURCE_ID = UUID.fromString("4e28569a-055e-459e-acd7-d76f014fd801");
    private static final UUID TARGET_ID = UUID.fromString("4e28569a-055e-459e-acd7-d76f014fd802");
    private static final Pattern VO_TYPE = Pattern.compile("\\b[A-Za-z_$][A-Za-z0-9_$]*Vo\\b");
    private static final Pattern VO_PACKAGE = Pattern.compile("\\.Vo\\.");
    private static final Pattern RPC_VERB_SEGMENT = Pattern.compile(
            "/(add|create|insert|save|update|modify|edit|delete|remove|del|get|fetch|query|list|find|bind|unbind)"
                    + "(?:[A-Z0-9_-]|$)|[A-Za-z0-9_-]+(?:Bind|Unbind)[A-Z]"
    );

    @Test
    void invalidInputsAndRemovedLegacyRpcRoutesAreRejectedWithoutTouchingServices() throws Exception {
        IUserService userService = mock(IUserService.class);
        IAuthService userCurrentUserService = mock(IAuthService.class);
        IRoleService roleService = mock(IRoleService.class);
        IFunctionCommandService functionCommandService = mock(IFunctionCommandService.class);
        IFunctionQueryService functionQueryService = mock(IFunctionQueryService.class);
        IFunctionHierarchyService functionHierarchyService = mock(IFunctionHierarchyService.class);

        try (LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean()) {
            validator.afterPropertiesSet();
            MockMvc mvc = mockMvc(
                    userService,
                    userCurrentUserService,
                    roleService,
                    functionCommandService,
                    functionQueryService,
                    functionHierarchyService,
                    validator
            );

            for (String body : List.of("null", "{}", "{\"email\":\"a@b.com\",\"password\":\" \"}", "{\"password\":\"123\"}")) {
                mvc.perform(post("/users").contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
            }
            for (String body : List.of("null", "{}", "{\"name\":\"小明\"}", "{\"roles\":[null]}")) {
                mvc.perform(put("/users/{id}", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
            }
            for (String body : List.of("null", "{}", "{\"name\":\" \"}", "{\"name\":\"ADMIN\",\"functionIds\":[null]}")) {
                mvc.perform(post("/role").contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
                mvc.perform(put("/role/{id}", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
            }
            for (String body : List.of("null", "{}", "{\"name\":\" \"}", "{\"name\":\"User\",\"parent\":\"not-a-uuid\"}")) {
                mvc.perform(post("/function").contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
                mvc.perform(put("/function/{id}", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
            }
            String oversizedUuids = IntStream.range(0, 101)
                    .mapToObj(index -> "\"" + UUID.randomUUID() + "\"")
                    .collect(Collectors.joining(","));
            mvc.perform(post("/role/{id}/users", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"userIds\":[" + oversizedUuids + "]}"))
                    .andExpect(status().isBadRequest());
            mvc.perform(post("/function/{id}/roles", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"roleIds\":[" + oversizedUuids + "]}"))
                    .andExpect(status().isBadRequest());
            String oversizedToSave = IntStream.range(0, 501)
                    .mapToObj(index -> "{\"name\":\"Func-" + index + "\"}")
                    .collect(Collectors.joining(","));
            mvc.perform(post("/function/batch").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"toSave\":[" + oversizedToSave + "]}"))
                    .andExpect(status().isBadRequest());
            for (String body : List.of("null", "{}", "{\"userIds\":[]}", "{\"userIds\":[null]}")) {
                mvc.perform(post("/role/{id}/users", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
                mvc.perform(delete("/role/{id}/users", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
            }
            for (String body : List.of("null", "{}", "{\"roleIds\":[]}", "{\"roleIds\":[null]}")) {
                mvc.perform(post("/function/{id}/roles", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
                mvc.perform(delete("/function/{id}/roles", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
                mvc.perform(delete("/users/{id}/roles", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON).content(body))
                        .andExpect(status().isBadRequest());
            }
            mvc.perform(post("/function/batch").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"toSave\":[{\"name\":\" \"}]}"))
                    .andExpect(status().isBadRequest());

            for (String removedRpcPath : List.of(
                    "/role/getFunctionByRole",
                    "/role/getUserByRole",
                    "/role/getRoleByFunction",
                    "/role/getRoleByUser",
                    "/role/roleBindUser",
                    "/role/roleUnbindUser",
                    "/role/functionBindRole",
                    "/role/functionUnbindRole",
                    "/role/userUnbindRole")) {
                int httpStatus = mvc.perform(post(removedRpcPath).contentType(MediaType.APPLICATION_JSON).content("{}"))
                        .andReturn().getResponse().getStatus();
                assertThat(httpStatus).isIn(404, 405);
            }

            mvc.perform(get("/role/not-a-uuid/functions")).andExpect(status().isBadRequest());
            mvc.perform(get("/function/not-a-uuid/roles")).andExpect(status().isBadRequest());
            mvc.perform(get("/users/not-a-uuid/roles")).andExpect(status().isBadRequest());

            verifyNoInteractions(
                    userService,
                    userCurrentUserService,
                    roleService,
                    functionCommandService,
                    functionQueryService,
                    functionHierarchyService
            );
        }
    }

    @Test
    void restfulRelationAndCrudRoutesBindCleanlyAndIgnoreForgedServerFields() throws Exception {
        IUserService userService = mock(IUserService.class);
        IAuthService userCurrentUserService = mock(IAuthService.class);
        IRoleService roleService = mock(IRoleService.class);
        IFunctionCommandService functionCommandService = mock(IFunctionCommandService.class);
        IFunctionQueryService functionQueryService = mock(IFunctionQueryService.class);
        IFunctionHierarchyService functionHierarchyService = mock(IFunctionHierarchyService.class);

        try (LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean()) {
            validator.afterPropertiesSet();
            MockMvc mvc = mockMvc(
                    userService,
                    userCurrentUserService,
                    roleService,
                    functionCommandService,
                    functionQueryService,
                    functionHierarchyService,
                    validator
            );

            UserVo createdUser = new UserVo();
            createdUser.setId(RESOURCE_ID.toString());
            createdUser.setEmail("alice@example.com");
            when(userService.createUser(argThat(req -> "alice@example.com".equals(req.getEmail()))))
                    .thenReturn(createdUser);
            mvc.perform(post("/users").contentType(MediaType.APPLICATION_JSON).content(
                            "{\"email\":\"alice@example.com\",\"password\":\"StrongPass123!\",\"name\":\"Alice\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value("200"))
                    .andExpect(jsonPath("$.data.id").value(RESOURCE_ID.toString()))
                    .andExpect(jsonPath("$.message").value("新增使用者成功"));

            mvc.perform(post("/function").contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"RootFunc\",\"parent\":\"\"}"))
                    .andExpect(status().isOk());
            mvc.perform(put("/function/{id}", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"name\":\"ChildFunc\",\"parent\":\"" + TARGET_ID + "\"}"))
                    .andExpect(status().isOk());

            mvc.perform(put("/users/{id}", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON).content(
                            "{\"id\":\"00000000-0000-0000-0000-000000000099\",\"email\":\"forged@example.com\","
                                    + "\"name\":\"王小明\",\"roles\":[\"" + TARGET_ID + "\"]}"))
                    .andExpect(status().isOk());
            verify(userService).updateUser(eq(RESOURCE_ID), argThat(req ->
                    "王小明".equals(req.getName()) && List.of(TARGET_ID).equals(req.getRoles())));

            mvc.perform(get("/role/{id}/functions", RESOURCE_ID)).andExpect(status().isOk());
            verify(roleService).getFunctionByRole(RESOURCE_ID.toString());

            mvc.perform(get("/role/{id}/users", RESOURCE_ID)).andExpect(status().isOk());
            verify(roleService).getUserByRole(RESOURCE_ID.toString());

            mvc.perform(post("/role/{id}/users", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"userIds\":[\"" + TARGET_ID + "\"]}"))
                    .andExpect(status().isOk());
            verify(roleService).roleBindUser(RESOURCE_ID.toString(), List.of(TARGET_ID.toString()));

            mvc.perform(delete("/role/{id}/users", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"userIds\":[\"" + TARGET_ID + "\"]}"))
                    .andExpect(status().isOk());
            verify(roleService).roleUnbindUser(RESOURCE_ID.toString(), List.of(TARGET_ID.toString()));

            mvc.perform(get("/function/{id}/roles", RESOURCE_ID)).andExpect(status().isOk());
            verify(roleService).getRoleByFunction(RESOURCE_ID.toString());

            mvc.perform(post("/function/{id}/roles", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"roleIds\":[\"" + TARGET_ID + "\"]}"))
                    .andExpect(status().isOk());
            verify(roleService).functionBindRole(RESOURCE_ID.toString(), List.of(TARGET_ID.toString()));

            mvc.perform(delete("/function/{id}/roles", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"roleIds\":[\"" + TARGET_ID + "\"]}"))
                    .andExpect(status().isOk());
            verify(roleService).functionUnbindRole(RESOURCE_ID.toString(), List.of(TARGET_ID.toString()));

            mvc.perform(get("/users/{id}/roles", RESOURCE_ID)).andExpect(status().isOk());
            verify(roleService).getRoleByUser(RESOURCE_ID.toString());

            mvc.perform(delete("/users/{id}/roles", RESOURCE_ID).contentType(MediaType.APPLICATION_JSON)
                            .content("{\"roleIds\":[\"" + TARGET_ID + "\"]}"))
                    .andExpect(status().isOk());
            verify(roleService).userUnbindRole(RESOURCE_ID.toString(), List.of(TARGET_ID.toString()));
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    @Import({UserController.class, RoleController.class, FunctionController.class, SpringdocConfig.class})
    static class OpenApiConfiguration {
    }

    @Test
    void actualOpenApiExposesRestfulPathsAndDedicatedIamRequestSchemas() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(SpringDocConfiguration.class, SpringDocWebMvcConfiguration.class))
                .withUserConfiguration(OpenApiConfiguration.class)
                .withBean(ObjectMapper.class, ObjectMapper::new)
                .withBean(SpringDocConfigProperties.class, SpringDocConfigProperties::new)
                .withBean(IUserService.class, () -> mock(IUserService.class))
                .withBean(IAuthService.class, () -> mock(IAuthService.class))
                .withBean(IRoleService.class, () -> mock(IRoleService.class))
                .withBean(IFunctionCommandService.class, () -> mock(IFunctionCommandService.class))
                .withBean(IFunctionQueryService.class, () -> mock(IFunctionQueryService.class))
                .withBean(IFunctionHierarchyService.class, () -> mock(IFunctionHierarchyService.class))
                .run(context -> {
                    String document = MockMvcBuilders.webAppContextSetup(context).build()
                            .perform(get("/v3/api-docs")).andExpect(status().isOk())
                            .andReturn().getResponse().getContentAsString();
                    JsonNode root = context.getBean(ObjectMapper.class).readTree(document);
                    JsonNode paths = root.path("paths");

                    for (String legacy : List.of(
                            "/role/getFunctionByRole",
                            "/role/getUserByRole",
                            "/role/getRoleByFunction",
                            "/role/getRoleByUser",
                            "/role/roleBindUser",
                            "/role/roleUnbindUser",
                            "/role/functionBindRole",
                            "/role/functionUnbindRole",
                            "/role/userUnbindRole")) {
                        assertThat(paths.has(legacy)).isFalse();
                    }

                    assertThat(paths.path("/role/{id}/functions").has("get")).isTrue();
                    assertThat(paths.path("/role/{id}/users").has("get")).isTrue();
                    assertThat(paths.path("/role/{id}/users").has("post")).isTrue();
                    assertThat(paths.path("/role/{id}/users").has("delete")).isTrue();
                    assertThat(paths.path("/function/{id}/roles").has("get")).isTrue();
                    assertThat(paths.path("/function/{id}/roles").has("post")).isTrue();
                    assertThat(paths.path("/function/{id}/roles").has("delete")).isTrue();
                    assertThat(paths.path("/users/{id}/roles").has("get")).isTrue();
                    assertThat(paths.path("/users/{id}/roles").has("delete")).isTrue();

                    JsonNode schemas = root.path("components").path("schemas");
                    assertThat(requiredFields(schemas.path(CreateUserRequest.class.getSimpleName())))
                            .containsExactlyInAnyOrder("email", "password");
                    assertNoAuditOrIdFields(schemas.path(CreateUserRequest.class.getSimpleName()));

                    assertThat(requiredFields(schemas.path(UpdateUserRequest.class.getSimpleName())))
                            .containsExactly("roles");
                    assertNoAuditOrIdFields(schemas.path(UpdateUserRequest.class.getSimpleName()));

                    for (Class<?> roleReq : List.of(CreateRoleRequest.class, UpdateRoleRequest.class,
                            CreateFunctionRequest.class, UpdateFunctionRequest.class)) {
                        JsonNode schema = schemas.path(roleReq.getSimpleName());
                        assertThat(requiredFields(schema)).containsExactly("name");
                        assertNoAuditOrIdFields(schema);
                    }

                    assertThat(requiredFields(schemas.path(RoleUsersRequest.class.getSimpleName())))
                            .containsExactly("userIds");
                    assertThat(requiredFields(schemas.path(FunctionRolesRequest.class.getSimpleName())))
                            .containsExactly("roleIds");
                    assertThat(requiredFields(schemas.path(UserRolesRequest.class.getSimpleName())))
                            .containsExactly("roleIds");
                    assertThat(schemas.has(BatchFunctionRequest.class.getSimpleName())).isTrue();
                });
    }

    @Test
    void iamModuleControllersNeverAcceptViewObjectBodiesOrRpcVerbRoutes() throws Exception {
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
        assertThat(controllerCount).isGreaterThanOrEqualTo(5);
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
            IUserService userService,
            IAuthService userCurrentUserService,
            IRoleService roleService,
            IFunctionCommandService functionCommandService,
            IFunctionQueryService functionQueryService,
            IFunctionHierarchyService functionHierarchyService,
            LocalValidatorFactoryBean validator
    ) {
        ObjectMapper mapper = new ObjectMapper().disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        return MockMvcBuilders.standaloneSetup(
                        new UserController(userService, userCurrentUserService, roleService),
                        new RoleController(roleService),
                        new FunctionController(
                                functionCommandService,
                                functionQueryService,
                                functionHierarchyService,
                                roleService
                        )
                )
                .setCustomArgumentResolvers(new ApiBodyArgumentResolver(mapper, validator), new ApiPathArgumentResolver())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }
}
