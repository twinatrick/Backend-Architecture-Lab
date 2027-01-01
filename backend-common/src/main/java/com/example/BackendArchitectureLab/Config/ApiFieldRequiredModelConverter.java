package com.example.BackendArchitectureLab.Config;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JavaType;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.core.converter.ModelConverterContext;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;
import io.swagger.v3.oas.models.media.Schema;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.util.StringUtils;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 將 {@link ApiField#required()} 與 {@link ApiField#requiredMode()} 同步反映至 OpenAPI Schema required 清單，
 * 確保即使欄位未額外標註 Jakarta Bean Validation 註解，Swagger 契約仍與執行期必填規則一致。
 */
public class ApiFieldRequiredModelConverter implements ModelConverter {

    private static final String BASE_PACKAGE_PREFIX = "com.example.BackendArchitectureLab.";

    @Override
    public Schema<?> resolve(AnnotatedType type, ModelConverterContext context, Iterator<ModelConverter> chain) {
        if (!chain.hasNext()) {
            return null;
        }
        Schema<?> resolved = chain.next().resolve(type, context, chain);
        if (resolved == null || type.isSchemaProperty()) {
            return resolved;
        }
        Class<?> rawClass = extractRawClass(type.getType());
        if (rawClass == null || !isProjectType(rawClass)) {
            return resolved;
        }

        Schema<?> targetSchema = resolveTargetObjectSchema(resolved, context);
        if (targetSchema == null) {
            return resolved;
        }

        for (String requiredProp : collectRequiredPropertyNames(rawClass)) {
            if (targetSchema.getProperties() != null && targetSchema.getProperties().containsKey(requiredProp)) {
                if (targetSchema.getRequired() == null || !targetSchema.getRequired().contains(requiredProp)) {
                    targetSchema.addRequiredItem(requiredProp);
                }
            }
        }
        return resolved;
    }

    private Class<?> extractRawClass(Type type) {
        if (type instanceof Class<?> clazz) {
            return clazz;
        }
        if (type instanceof JavaType javaType) {
            return javaType.getRawClass();
        }
        return null;
    }

    private boolean isProjectType(Class<?> clazz) {
        return !clazz.isEnum()
                && !clazz.isInterface()
                && !clazz.isAnnotation()
                && !clazz.isArray()
                && clazz.getName().startsWith(BASE_PACKAGE_PREFIX);
    }

    private Schema<?> resolveTargetObjectSchema(Schema<?> resolved, ModelConverterContext context) {
        if (resolved.getProperties() != null) {
            return resolved;
        }
        String ref = resolved.get$ref();
        if (StringUtils.hasText(ref) && context.getDefinedModels() != null) {
            int slashIndex = ref.lastIndexOf('/');
            String modelName = slashIndex >= 0 ? ref.substring(slashIndex + 1) : ref;
            return context.getDefinedModels().get(modelName);
        }
        return null;
    }

    static Set<String> collectRequiredPropertyNames(Class<?> targetClass) {
        Set<String> requiredProps = new LinkedHashSet<>();
        if (targetClass.isRecord()) {
            for (RecordComponent component : targetClass.getRecordComponents()) {
                if (isComponentIgnored(targetClass, component)) {
                    continue;
                }
                ApiField apiField = findRecordApiField(targetClass, component);
                if (isRequired(apiField)) {
                    requiredProps.add(resolveRecordPropertyName(targetClass, component, apiField));
                }
            }
            return requiredProps;
        }

        Deque<Class<?>> hierarchy = new ArrayDeque<>();
        Class<?> current = targetClass;
        while (current != null && current != Object.class) {
            hierarchy.push(current);
            current = current.getSuperclass();
        }
        while (!hierarchy.isEmpty()) {
            Class<?> level = hierarchy.pop();
            for (Field field : level.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers())
                        || field.isSynthetic()
                        || AnnotatedElementUtils.hasAnnotation(field, JsonIgnore.class)) {
                    continue;
                }
                ApiField apiField = AnnotatedElementUtils.findMergedAnnotation(field, ApiField.class);
                if (isRequired(apiField)) {
                    requiredProps.add(resolveFieldPropertyName(field));
                }
            }
        }
        return requiredProps;
    }

    static boolean isRequired(ApiField apiField) {
        return apiField != null && (apiField.required() || apiField.requiredMode() == RequiredMode.REQUIRED);
    }

    private static boolean isComponentIgnored(Class<?> recordClass, RecordComponent component) {
        if (AnnotatedElementUtils.hasAnnotation(component, JsonIgnore.class)) {
            return true;
        }
        Method accessor = component.getAccessor();
        if (accessor != null && AnnotatedElementUtils.hasAnnotation(accessor, JsonIgnore.class)) {
            return true;
        }
        try {
            Field field = recordClass.getDeclaredField(component.getName());
            return AnnotatedElementUtils.hasAnnotation(field, JsonIgnore.class);
        } catch (NoSuchFieldException ignored) {
            return false;
        }
    }

    static ApiField findRecordApiField(Class<?> recordClass, RecordComponent component) {
        ApiField apiField = AnnotatedElementUtils.findMergedAnnotation(component, ApiField.class);
        if (apiField != null) {
            return apiField;
        }
        try {
            Field field = recordClass.getDeclaredField(component.getName());
            apiField = AnnotatedElementUtils.findMergedAnnotation(field, ApiField.class);
            if (apiField != null) {
                return apiField;
            }
        } catch (NoSuchFieldException ignored) {
            // 改查 accessor
        }
        Method accessor = component.getAccessor();
        return accessor != null ? AnnotatedElementUtils.findMergedAnnotation(accessor, ApiField.class) : null;
    }

    static String resolveRecordPropertyName(Class<?> recordClass, RecordComponent component, ApiField apiField) {
        JsonProperty jsonProperty = AnnotatedElementUtils.findMergedAnnotation(component, JsonProperty.class);
        if (jsonProperty == null) {
            try {
                Field field = recordClass.getDeclaredField(component.getName());
                jsonProperty = AnnotatedElementUtils.findMergedAnnotation(field, JsonProperty.class);
            } catch (NoSuchFieldException ignored) {
                // 改查 accessor
            }
        }
        if (jsonProperty == null && component.getAccessor() != null) {
            jsonProperty = AnnotatedElementUtils.findMergedAnnotation(component.getAccessor(), JsonProperty.class);
        }
        if (jsonProperty != null && StringUtils.hasText(jsonProperty.value())) {
            return jsonProperty.value();
        }
        return component.getName();
    }

    static String resolveFieldPropertyName(Field field) {
        JsonProperty jsonProperty = AnnotatedElementUtils.findMergedAnnotation(field, JsonProperty.class);
        if (jsonProperty != null && StringUtils.hasText(jsonProperty.value())) {
            return jsonProperty.value();
        }
        return field.getName();
    }
}
