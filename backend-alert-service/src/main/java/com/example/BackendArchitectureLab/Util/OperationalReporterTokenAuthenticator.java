package com.example.BackendArchitectureLab.Util;

import com.example.BackendArchitectureLab.Config.OperationalIncidentProperties;
import com.example.BackendArchitectureLab.Exception.AppException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class OperationalReporterTokenAuthenticator {

    private static final int MIN_TOKEN_LENGTH = 24;

    private final OperationalIncidentProperties properties;

    public String authenticateSourceService(String providedToken) {
        if (!StringUtils.hasText(providedToken) || providedToken.trim().length() < MIN_TOKEN_LENGTH) {
            throw new AppException("REPORTER_AUTH_FAILED", "未授權的內部維運回報憑證", 401);
        }
        byte[] candidateBytes = providedToken.trim().getBytes(StandardCharsets.UTF_8);
        String matchedService = null;
        for (Map.Entry<String, String> entry : properties.getReporterTokens().entrySet()) {
            String serviceName = entry.getKey();
            String configuredToken = entry.getValue();
            if (!StringUtils.hasText(serviceName)
                    || !StringUtils.hasText(configuredToken)
                    || configuredToken.trim().length() < MIN_TOKEN_LENGTH) {
                continue;
            }
            byte[] expectedBytes = configuredToken.trim().getBytes(StandardCharsets.UTF_8);
            if (MessageDigest.isEqual(expectedBytes, candidateBytes)) {
                matchedService = serviceName.trim();
            }
        }
        if (matchedService == null) {
            throw new AppException("REPORTER_AUTH_FAILED", "未授權的內部維運回報憑證", 401);
        }
        return matchedService;
    }
}
