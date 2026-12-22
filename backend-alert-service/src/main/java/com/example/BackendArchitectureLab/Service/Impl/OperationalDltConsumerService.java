package com.example.BackendArchitectureLab.Service.Impl;

import com.example.BackendArchitectureLab.Config.KafkaConfig;
import com.example.BackendArchitectureLab.Service.IOperationalIncidentService;
import com.example.BackendArchitectureLab.Util.OperationalDiagnosticSanitizer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.apache.kafka.common.header.Headers;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.StringJoiner;

@Slf4j
@Service
@RequiredArgsConstructor
public class OperationalDltConsumerService {

    private final IOperationalIncidentService operationalIncidentService;

    @KafkaListener(
            topics = {KafkaConfig.SOCKET_SEND_DLT_TOPIC, KafkaConfig.CACHE_STATS_DLT_TOPIC},
            containerFactory = "dltRawKafkaListenerContainerFactory"
    )
    public void consumeDeadLetter(ConsumerRecord<byte[], byte[]> record, Acknowledgment acknowledgment) {
        String dltTopic = record.topic();
        String originalTopic = extractHeader(record.headers(), KafkaHeaders.DLT_ORIGINAL_TOPIC);
        if (originalTopic == null || originalTopic.isBlank()) {
            originalTopic = dltTopic.endsWith(".DLT")
                    ? dltTopic.substring(0, dltTopic.length() - 4)
                    : dltTopic;
        }
        String exceptionClass = extractSimpleExceptionClass(
                extractHeader(record.headers(), KafkaHeaders.DLT_EXCEPTION_FQCN)
        );
        String headersSummary = summarizeHeaders(record.headers());
        String errorCode = classifyErrorCode(exceptionClass);

        operationalIncidentService.ingestLocalDeadLetter(
                dltTopic,
                originalTopic,
                record.partition(),
                record.offset(),
                errorCode,
                headersSummary,
                record.value()
        );
        acknowledgment.acknowledge();
    }

    private String classifyErrorCode(String simpleExceptionClass) {
        if (simpleExceptionClass == null || simpleExceptionClass.isBlank()) {
            return "UNKNOWN";
        }
        if (simpleExceptionClass.contains("Deserialization") || simpleExceptionClass.contains("Json")) {
            return "DESERIALIZATION_FAILURE";
        }
        return OperationalDiagnosticSanitizer.normalizeErrorCode(simpleExceptionClass);
    }

    private String extractSimpleExceptionClass(String fqcn) {
        if (fqcn == null || fqcn.isBlank()) {
            return "UNKNOWN";
        }
        int lastDot = fqcn.lastIndexOf('.');
        return lastDot >= 0 && lastDot + 1 < fqcn.length() ? fqcn.substring(lastDot + 1) : fqcn;
    }

    private String summarizeHeaders(Headers headers) {
        if (headers == null) {
            return "";
        }
        StringJoiner joiner = new StringJoiner("; ");
        for (Header header : headers) {
            if (header == null || header.key() == null) {
                continue;
            }
            if (header.key().toLowerCase().contains("token")
                    || header.key().toLowerCase().contains("auth")
                    || header.key().toLowerCase().contains("secret")) {
                joiner.add(header.key() + "=***REDACTED***");
                continue;
            }
            String val = header.value() == null ? "" : new String(header.value(), StandardCharsets.UTF_8);
            joiner.add(header.key() + "=" + OperationalDiagnosticSanitizer.sanitize(val, 160));
        }
        return OperationalDiagnosticSanitizer.sanitize(joiner.toString(), 1024);
    }

    private String extractHeader(Headers headers, String key) {
        if (headers == null || key == null) {
            return null;
        }
        Header header = headers.lastHeader(key);
        if (header == null || header.value() == null) {
            return null;
        }
        return new String(header.value(), StandardCharsets.UTF_8);
    }
}
