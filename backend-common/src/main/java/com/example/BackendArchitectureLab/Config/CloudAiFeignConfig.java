package com.example.BackendArchitectureLab.Config;

import feign.Request;
import feign.Retryer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;

import java.util.concurrent.TimeUnit;

/**
 * 雲端模型池職缺分析內部呼叫專用 Feign 子容器設定（不標註 @Configuration 以免污染全域）。
 * 讀取逾時（預設 165s）包覆內層模型池總 deadline（150s），並低於外層 Gateway 斷路器（180s）。
 */
public class CloudAiFeignConfig {

    @Bean
    public Request.Options cloudAiFeignOptions(
            @Value("${feign.cloud-ai.connect-timeout-ms:3000}") long connectTimeoutMs,
            @Value("${feign.cloud-ai.read-timeout-ms:165000}") long readTimeoutMs) {
        return new Request.Options(
                connectTimeoutMs, TimeUnit.MILLISECONDS,
                readTimeoutMs, TimeUnit.MILLISECONDS,
                true);
    }

    @Bean
    public Retryer cloudAiFeignRetryer() {
        return Retryer.NEVER_RETRY;
    }
}
