package com.example.BackendArchitectureLab.Controller;

import com.example.BackendArchitectureLab.Annotation.OpenApi.ApiBody;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RestController;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

class RequestModelBoundaryTest {
    private static final Pattern VO_TYPE = Pattern.compile("\\b[A-Za-z_$][A-Za-z0-9_$]*Vo\\b");

    @Test
    void externalApiControllersNeverAcceptViewObjectsAsRequestBodies() throws Exception {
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
                            && usesViewObject(parameter.getParameterizedType().getTypeName())) {
                        violations.add(controller.getName() + "#" + method.getName());
                    }
                }
            }
        }
        assertThat(controllerCount).as("必須實際掃到 Controller，避免空集合假通過").isPositive();
        assertThat(violations).as("輸入契約必須使用 Request DTO，不可使用輸出 VO").isEmpty();
    }

    @Test
    void boundaryRecognizesGenericViewObjectsWithoutRejectingRequestDtos() {
        assertThat(usesViewObject("com.example.Vo.UserVo")).isTrue();
        assertThat(usesViewObject("java.util.List<com.example.Vo.UserVo>")).isTrue();
        assertThat(usesViewObject("com.example.Dto.Request.CreateVoiceUploadRequest")).isFalse();
    }

    private boolean usesViewObject(String typeName) {
        return VO_TYPE.matcher(typeName).find();
    }
}
