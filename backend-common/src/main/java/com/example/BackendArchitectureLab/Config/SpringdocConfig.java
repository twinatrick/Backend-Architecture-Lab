package com.example.BackendArchitectureLab.Config;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiControllerTag;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiQuery;
import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.RequestBody;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.tags.Tag;
import org.springdoc.core.customizers.GlobalOperationCustomizer;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.MethodParameter;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.ArrayList;
import java.util.LinkedHashMap;

@Configuration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class SpringdocConfig {

    private static final String MULTIPART_FORM_DATA = "multipart/form-data";
    private static final ParameterNameDiscoverer PARAMETER_NAME_DISCOVERER = new DefaultParameterNameDiscoverer();

    @Bean
    public GroupedOpenApi myApi() {
        return GroupedOpenApi.builder()
                .group("BackendArchitectureLab")
                .pathsToMatch("/**")
                .pathsToExclude("/**/inner/**")
                .build();
    }

    @Bean
    public OpenAPI customOpenAPI() {
        return new OpenAPI()
                .info(new Info().title("BackendArchitectureLab").version("1.0.0"))
                .addSecurityItem(new SecurityRequirement().addList("Bearer Authentication"))
                .components(new Components()
                        .addSecuritySchemes("Bearer Authentication", new SecurityScheme()
                                .name("Bearer Authentication")
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")));
    }

    @Bean
    public ModelConverter apiFieldRequiredModelConverter() {
        return new ApiFieldRequiredModelConverter();
    }

    @Bean
    public OperationCustomizer apiInputContractCustomizer() {
        return (operation, handlerMethod) -> {
            for (var parameter : handlerMethod.getMethodParameters()) {
                RequestPart part = parameter.getParameterAnnotation(RequestPart.class);
                if (part != null && part.required() && operation.getRequestBody() != null) {
                    operation.getRequestBody().setRequired(true);
                }
                ApiQuery query = parameter.getParameterAnnotation(ApiQuery.class);
                if (query == null || operation.getParameters() == null) {
                    continue;
                }
                String name = StringUtils.hasText(query.name()) ? query.name() : parameter.getParameter().getName();
                for (var documentedParameter : operation.getParameters()) {
                    if ("query".equals(documentedParameter.getIn()) && name.equals(documentedParameter.getName())) {
                        documentedParameter.setRequired(query.required() && !StringUtils.hasText(query.defaultValue()));
                    }
                }
            }
            return operation;
        };
    }

    @Bean
    public OperationCustomizer apiControllerTagCustomizer() {
        return (operation, handlerMethod) -> {
            ApiControllerTag tag = handlerMethod.getBeanType().getAnnotation(ApiControllerTag.class);
            if (tag != null && !tag.name().isBlank()) {
                operation.getTags().clear();
                operation.addTagsItem(tag.name());
            }
            return operation;
        };
    }

    /**
     * 將標註 {@link ApiQuery} 的 {@link MultipartFile} 參數由誤置的 query 參數
     * 轉掛載至 {@code multipart/form-data} RequestBody，使預設與分組 OpenAPI 契約均與執行期解析一致。
     */
    @Bean
    public GlobalOperationCustomizer multipartApiQueryCustomizer() {
        return (operation, handlerMethod) -> {
            customizeMultipartApiQueryOperation(operation, handlerMethod);
            return operation;
        };
    }

    private void customizeMultipartApiQueryOperation(Operation operation, HandlerMethod handlerMethod) {
        for (MethodParameter methodParameter : handlerMethod.getMethodParameters()) {
            ApiQuery apiQuery = methodParameter.getParameterAnnotation(ApiQuery.class);
            if (apiQuery == null || !MultipartFile.class.isAssignableFrom(methodParameter.getParameterType())) {
                continue;
            }
            String partName = resolveApiQueryName(methodParameter, apiQuery);
            removeMisplacedQueryParameter(operation, partName);
            attachMultipartFileProperty(operation, partName, apiQuery);
        }
    }

    private String resolveApiQueryName(MethodParameter parameter, ApiQuery apiQuery) {
        parameter.initParameterNameDiscovery(PARAMETER_NAME_DISCOVERER);
        String name = StringUtils.hasText(apiQuery.name()) ? apiQuery.name() : parameter.getParameterName();
        if (!StringUtils.hasText(name)) {
            name = parameter.getParameter().getName();
        }
        return name;
    }

    private void removeMisplacedQueryParameter(Operation operation, String partName) {
        if (operation.getParameters() == null) {
            return;
        }
        operation.getParameters().removeIf(parameter ->
                partName.equals(parameter.getName())
                        && (parameter.getIn() == null || "query".equalsIgnoreCase(parameter.getIn())));
        if (operation.getParameters().isEmpty()) {
            operation.setParameters(null);
        }
    }

    private void attachMultipartFileProperty(Operation operation, String partName, ApiQuery apiQuery) {
        RequestBody requestBody = operation.getRequestBody();
        if (requestBody == null) {
            requestBody = new RequestBody();
            operation.setRequestBody(requestBody);
        }
        Content content = requestBody.getContent();
        if (content == null) {
            content = new Content();
            requestBody.setContent(content);
        }
        MediaType mediaType = content.get(MULTIPART_FORM_DATA);
        if (mediaType == null) {
            mediaType = new MediaType();
            content.addMediaType(MULTIPART_FORM_DATA, mediaType);
        }
        Schema<?> bodySchema = mediaType.getSchema();
        if (bodySchema == null) {
            bodySchema = new ObjectSchema();
            mediaType.setSchema(bodySchema);
        }

        StringSchema fileSchema = new StringSchema();
        fileSchema.setFormat("binary");
        if (StringUtils.hasText(apiQuery.description())) {
            fileSchema.setDescription(apiQuery.description());
        }
        bodySchema.addProperty(partName, fileSchema);

        if (apiQuery.required()) {
            if (bodySchema.getRequired() == null || !bodySchema.getRequired().contains(partName)) {
                bodySchema.addRequiredItem(partName);
            }
            requestBody.setRequired(Boolean.TRUE);
        }
    }

    @Bean
    public OpenApiCustomizer apiControllerTagDefinitionCustomizer(@Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mapping) {
        return openApi -> {
            var tagMap = new LinkedHashMap<String, Tag>();
            for (var entry : mapping.getHandlerMethods().entrySet()) {
                HandlerMethod handler = entry.getValue();
                ApiControllerTag annotation = handler.getBeanType().getAnnotation(ApiControllerTag.class);
                if (annotation != null && !annotation.name().isBlank() && !tagMap.containsKey(annotation.name())) {
                    tagMap.put(annotation.name(), new Tag()
                            .name(annotation.name())
                            .description(annotation.description()));
                }
            }
            if (!tagMap.isEmpty()) {
                if (openApi.getTags() == null) {
                    openApi.setTags(new ArrayList<>());
                }
                for (Tag tag : tagMap.values()) {
                    if (openApi.getTags().stream().noneMatch(t -> t.getName().equals(tag.getName()))) {
                        openApi.getTags().add(tag);
                    }
                }
            }
        };
    }
}
