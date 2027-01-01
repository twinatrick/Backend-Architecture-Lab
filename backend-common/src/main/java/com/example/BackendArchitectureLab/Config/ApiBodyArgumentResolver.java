package com.example.BackendArchitectureLab.Config;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiBody;
import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiField;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.MethodParameter;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.util.ReflectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import org.springframework.validation.Validator;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Controller 專屬 @ApiBody 參數解析器。
 * 負責反序列化 JSON 請求體，並同步執行 JSR-380 資料檢驗與 {@link ApiField#required()} 必填契約檢驗。
 */
@RequiredArgsConstructor
public class ApiBodyArgumentResolver implements HandlerMethodArgumentResolver {

    private static final String BASE_PACKAGE_PREFIX = "com.example.BackendArchitectureLab.";

    private final ObjectMapper objectMapper;
    private final Validator validator;

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(ApiBody.class);
    }

    @Override
    public Object resolveArgument(MethodParameter parameter,
                                  ModelAndViewContainer mavContainer,
                                  NativeWebRequest webRequest,
                                  WebDataBinderFactory binderFactory) throws Exception {
        HttpServletRequest servletRequest = webRequest.getNativeRequest(HttpServletRequest.class);
        if (servletRequest == null) {
            return null;
        }

        if (parameter.getParameterType() == byte[].class) {
            return servletRequest.getInputStream().readAllBytes();
        }

        JavaType javaType = objectMapper.constructType(parameter.getGenericParameterType());
        Object target;
        try {
            target = objectMapper.readValue(servletRequest.getInputStream(), javaType);
        } catch (Exception e) {
            throw new HttpMessageNotReadableException("JSON 反序列化失敗: " + e.getMessage(), e, new ServletServerHttpRequest(servletRequest));
        }

        if (target == null) {
            throw new HttpMessageNotReadableException("請求內容不得為 null", new ServletServerHttpRequest(servletRequest));
        }

        String objectName = resolveObjectName(parameter);
        BindingResult bindingResult;
        if (binderFactory != null) {
            WebDataBinder binder = binderFactory.createBinder(webRequest, target, objectName);
            if (validator != null) {
                binder.addValidators(validator);
            }
            binder.validate();
            bindingResult = binder.getBindingResult();
        } else {
            bindingResult = new BeanPropertyBindingResult(target, objectName);
            if (validator != null) {
                validator.validate(target, bindingResult);
            }
        }

        Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<>());
        validateApiFieldGraph(target, parameter.getGenericParameterType(), objectName, "", bindingResult, visited);

        if (bindingResult.hasErrors()) {
            throw new MethodArgumentNotValidException(parameter, bindingResult);
        }
        return target;
    }

    private String resolveObjectName(MethodParameter parameter) {
        if (StringUtils.hasText(parameter.getParameterName())) {
            return parameter.getParameterName();
        }
        return parameter.getParameter().getName();
    }

    private void validateApiFieldGraph(Object node,
                                       Type declaredType,
                                       String rootObjectName,
                                       String prefix,
                                       BindingResult bindingResult,
                                       Set<Object> visited) {
        if (node == null || !visited.add(node)) {
            return;
        }

        if (node instanceof Collection<?> collection) {
            Type elementType = extractTypeArgument(declaredType, 0);
            Class<?> elementClass = extractRawClass(elementType);
            int index = 0;
            for (Object element : collection) {
                String itemPath = prefix.isEmpty() ? "[" + index + "]" : prefix + "[" + index + "]";
                validateContainerElement(element, elementType, elementClass, rootObjectName, itemPath, bindingResult, visited);
                index++;
            }
            return;
        }

        if (node.getClass().isArray() && !node.getClass().getComponentType().isPrimitive()) {
            Class<?> componentClass = node.getClass().getComponentType();
            int length = Array.getLength(node);
            for (int index = 0; index < length; index++) {
                Object element = Array.get(node, index);
                String itemPath = prefix.isEmpty() ? "[" + index + "]" : prefix + "[" + index + "]";
                validateContainerElement(element, componentClass, componentClass, rootObjectName, itemPath, bindingResult, visited);
            }
            return;
        }

        if (node instanceof Map<?, ?> map) {
            Type valueType = extractTypeArgument(declaredType, 1);
            Class<?> valueClass = extractRawClass(valueType);
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String entryPath = prefix.isEmpty() ? "[" + entry.getKey() + "]" : prefix + "[" + entry.getKey() + "]";
                validateContainerElement(entry.getValue(), valueType, valueClass, rootObjectName, entryPath, bindingResult, visited);
            }
            return;
        }

        Class<?> nodeClass = node.getClass();
        if (!isProjectDtoType(nodeClass)) {
            return;
        }

        if (nodeClass.isRecord()) {
            validateRecordComponents(node, nodeClass, rootObjectName, prefix, bindingResult, visited);
            return;
        }

        Deque<Class<?>> hierarchy = new ArrayDeque<>();
        Class<?> current = nodeClass;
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
                String propName = ApiFieldRequiredModelConverter.resolveFieldPropertyName(field);
                String fieldPath = prefix.isEmpty() ? propName : prefix + "." + propName;
                ReflectionUtils.makeAccessible(field);
                Object value = ReflectionUtils.getField(field, node);
                validateMemberValue(value, field.getGenericType(), apiField, propName, fieldPath, rootObjectName, bindingResult, visited);
            }
        }
    }

    private void validateRecordComponents(Object recordInstance,
                                          Class<?> recordClass,
                                          String rootObjectName,
                                          String prefix,
                                          BindingResult bindingResult,
                                          Set<Object> visited) {
        for (RecordComponent component : recordClass.getRecordComponents()) {
            Method accessor = component.getAccessor();
            if (AnnotatedElementUtils.hasAnnotation(component, JsonIgnore.class)
                    || (accessor != null && AnnotatedElementUtils.hasAnnotation(accessor, JsonIgnore.class))) {
                continue;
            }
            ApiField apiField = ApiFieldRequiredModelConverter.findRecordApiField(recordClass, component);
            String propName = ApiFieldRequiredModelConverter.resolveRecordPropertyName(recordClass, component, apiField);
            String fieldPath = prefix.isEmpty() ? propName : prefix + "." + propName;
            Object value = null;
            if (accessor != null) {
                ReflectionUtils.makeAccessible(accessor);
                value = ReflectionUtils.invokeMethod(accessor, recordInstance);
            }
            validateMemberValue(value, component.getGenericType(), apiField, propName, fieldPath, rootObjectName, bindingResult, visited);
        }
    }

    private void validateMemberValue(Object value,
                                     Type memberGenericType,
                                     ApiField apiField,
                                     String propName,
                                     String fieldPath,
                                     String rootObjectName,
                                     BindingResult bindingResult,
                                     Set<Object> visited) {
        if (ApiFieldRequiredModelConverter.isRequired(apiField)) {
            if (value == null) {
                addFieldErrorIfAbsent(bindingResult, rootObjectName, fieldPath, null, propName + " 不得為空");
                return;
            }
            if (value instanceof CharSequence sequence && sequence.toString().isBlank()) {
                addFieldErrorIfAbsent(bindingResult, rootObjectName, fieldPath, value, propName + " 不得為空白");
                return;
            }
        }

        if (value == null) {
            return;
        }

        if (isProjectDtoType(value.getClass())) {
            validateNestedBeanConstraints(value, rootObjectName, fieldPath, bindingResult);
            validateApiFieldGraph(value, memberGenericType, rootObjectName, fieldPath, bindingResult, visited);
        } else if (value instanceof Collection<?>
                || (value.getClass().isArray() && !value.getClass().getComponentType().isPrimitive())
                || value instanceof Map<?, ?>) {
            validateApiFieldGraph(value, memberGenericType, rootObjectName, fieldPath, bindingResult, visited);
        }
    }

    private void validateContainerElement(Object element,
                                          Type elementType,
                                          Class<?> elementClass,
                                          String rootObjectName,
                                          String itemPath,
                                          BindingResult bindingResult,
                                          Set<Object> visited) {
        if (element == null) {
            if (elementClass != null && isProjectDtoType(elementClass)) {
                addFieldErrorIfAbsent(bindingResult, rootObjectName, itemPath, null, itemPath + " 不得為空");
            }
            return;
        }
        if (isProjectDtoType(element.getClass())) {
            validateNestedBeanConstraints(element, rootObjectName, itemPath, bindingResult);
            validateApiFieldGraph(element, elementType != null ? elementType : element.getClass(), rootObjectName, itemPath, bindingResult, visited);
        } else if (element instanceof Collection<?>
                || (element.getClass().isArray() && !element.getClass().getComponentType().isPrimitive())
                || element instanceof Map<?, ?>) {
            validateApiFieldGraph(element, elementType, rootObjectName, itemPath, bindingResult, visited);
        }
    }

    private void validateNestedBeanConstraints(Object nestedBean,
                                               String rootObjectName,
                                               String pathPrefix,
                                               BindingResult rootBindingResult) {
        if (validator == null) {
            return;
        }
        BeanPropertyBindingResult nestedResult = new BeanPropertyBindingResult(nestedBean, rootObjectName);
        validator.validate(nestedBean, nestedResult);
        for (FieldError fieldError : nestedResult.getFieldErrors()) {
            String fullFieldPath = pathPrefix + "." + fieldError.getField();
            if (!hasErrorForField(rootBindingResult, fullFieldPath)) {
                rootBindingResult.addError(new FieldError(
                        rootObjectName,
                        fullFieldPath,
                        fieldError.getRejectedValue(),
                        fieldError.isBindingFailure(),
                        fieldError.getCodes(),
                        fieldError.getArguments(),
                        fieldError.getDefaultMessage()
                ));
            }
        }
        for (ObjectError globalError : nestedResult.getGlobalErrors()) {
            addFieldErrorIfAbsent(rootBindingResult, rootObjectName, pathPrefix, null, globalError.getDefaultMessage());
        }
    }

    private void addFieldErrorIfAbsent(BindingResult bindingResult,
                                       String objectName,
                                       String fieldPath,
                                       Object rejectedValue,
                                       String defaultMessage) {
        if (hasErrorForField(bindingResult, fieldPath)) {
            return;
        }
        bindingResult.addError(new FieldError(
                objectName,
                fieldPath,
                rejectedValue,
                false,
                new String[]{"ApiFieldRequired"},
                null,
                defaultMessage
        ));
    }

    private boolean hasErrorForField(BindingResult bindingResult, String fieldPath) {
        for (FieldError existing : bindingResult.getFieldErrors()) {
            if (fieldPath.equals(existing.getField())) {
                return true;
            }
        }
        return false;
    }

    private Type extractTypeArgument(Type type, int index) {
        if (type instanceof ParameterizedType parameterizedType) {
            Type[] args = parameterizedType.getActualTypeArguments();
            if (index >= 0 && index < args.length) {
                return args[index];
            }
        }
        return null;
    }

    private Class<?> extractRawClass(Type type) {
        if (type instanceof Class<?> clazz) {
            return clazz;
        }
        if (type instanceof ParameterizedType parameterizedType && parameterizedType.getRawType() instanceof Class<?> raw) {
            return raw;
        }
        return null;
    }

    private boolean isProjectDtoType(Class<?> clazz) {
        return !clazz.isEnum()
                && !clazz.isInterface()
                && !clazz.isAnnotation()
                && !clazz.isArray()
                && clazz.getName().startsWith(BASE_PACKAGE_PREFIX);
    }
}
