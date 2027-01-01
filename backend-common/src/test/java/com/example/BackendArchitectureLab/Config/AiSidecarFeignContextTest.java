package com.example.BackendArchitectureLab.Config;

import com.example.BackendArchitectureLab.Exception.AppException;
import com.example.BackendArchitectureLab.Feign.AiPyServiceFeignClient;
import feign.Client;
import feign.RetryableException;
import feign.Retryer;
import feign.codec.ErrorDecoder;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.http.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.cloud.openfeign.FeignAutoConfiguration;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.GetMapping;

import java.net.ConnectException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AiSidecarFeignContextTest {

    @FeignClient(name = "other-service", url = "http://other.invalid")
    interface OtherService {
        @GetMapping("/probe")
        String probe();
    }

    @Configuration(proxyBeanMethods = false)
    @EnableFeignClients(clients = {AiPyServiceFeignClient.class, OtherService.class})
    static class TestConfiguration {
        @Bean
        Client unavailableTransport() {
            return (request, options) -> {
                throw new ConnectException("測試用側車未啟動");
            };
        }
    }

    @Test
    void sidecarPolicyIsLoadedOnlyInItsFeignChildContext() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(FeignAutoConfiguration.class,
                        HttpMessageConvertersAutoConfiguration.class))
                .withUserConfiguration(TestConfiguration.class)
                .withPropertyValues("spring.cloud.openfeign.client.config.ai-py-service.url=http://sidecar.invalid")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    AiPyServiceFeignClient sidecar = context.getBean(AiPyServiceFeignClient.class);
                    AppException failure = assertThrows(AppException.class,
                            () -> sidecar.recognize("voice/test.wav", "zh", null));
                    assertEquals(503, failure.getHttpStatus());
                    assertEquals("AI_SIDECAR_UNAVAILABLE", failure.getErrorType());

                    OtherService other = context.getBean(OtherService.class);
                    assertThrows(RetryableException.class, other::probe);
                    assertThat(context.getBeansOfType(Retryer.class)).isEmpty();
                    assertThat(context.getBeansOfType(ErrorDecoder.class)).isEmpty();
                });
    }
}
