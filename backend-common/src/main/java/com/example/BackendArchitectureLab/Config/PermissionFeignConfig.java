package com.example.BackendArchitectureLab.Config;

import feign.Request;
import feign.Retryer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;

import java.util.concurrent.TimeUnit;

/**
 * 權限驗證熱路徑專用 Feign 子容器設定（不標註 @Configuration 以免污染全域）。
 * 採用短連線／讀取預算且不自動重試，確保上游 IAM 異常時快速 Fail-Closed。
 */
public class PermissionFeignConfig {

    @Bean
    public Request.Options permissionFeignOptions(
            @Value("${feign.permission.connect-timeout-ms:1000}") long connectTimeoutMs,
            @Value("${feign.permission.read-timeout-ms:3000}") long readTimeoutMs) {
        return new Request.Options(
                connectTimeoutMs, TimeUnit.MILLISECONDS,
                readTimeoutMs, TimeUnit.MILLISECONDS,
                true);
    }

    @Bean
    public Retryer permissionFeignRetryer() {
        return Retryer.NEVER_RETRY;
    }
}
