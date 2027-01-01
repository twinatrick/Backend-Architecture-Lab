package com.example.BackendArchitectureLab.Util;

import com.example.BackendArchitectureLab.Bo.CatalogCsvRow;
import com.example.BackendArchitectureLab.Exception.AppException;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.Part;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Component
public class CatalogCsvReader {
    public static final int MAX_FILE_BYTES = 1024 * 1024;
    public static final long MAX_REQUEST_BYTES = 3L * 1024 * 1024;
    public static final int MAX_ROWS = 500;

    public void validateRequestSize(MultipartFile baseline, MultipartFile candidate) {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            HttpServletRequest request = attributes.getRequest();
            long contentLength = request.getContentLengthLong();
            if (contentLength > MAX_REQUEST_BYTES) {
                throw new AppException("FILE_TOO_LARGE", "單次請求不得超過 3 MiB", 413);
            }
            long measuredRequestBytes = measureMultipartPayloadBytes(request);
            if (measuredRequestBytes > MAX_REQUEST_BYTES) {
                throw new AppException("FILE_TOO_LARGE", "單次請求不得超過 3 MiB", 413);
            }
        }
        long totalFileBytes = (baseline == null ? 0L : Math.max(0L, baseline.getSize()))
                + (candidate == null ? 0L : Math.max(0L, candidate.getSize()));
        if (totalFileBytes > MAX_REQUEST_BYTES) {
            throw new AppException("FILE_TOO_LARGE", "單次請求不得超過 3 MiB", 413);
        }
    }

    private long measureMultipartPayloadBytes(HttpServletRequest request) {
        long total = 0L;
        Set<String> countedNames = new HashSet<>();
        String contentType = request.getContentType();
        if (contentType != null && contentType.toLowerCase().startsWith("multipart/")) {
            try {
                Collection<Part> parts = request.getParts();
                if (parts != null) {
                    for (Part part : parts) {
                        total = addCappedBytes(total, Math.max(0L, part.getSize()));
                        if (part.getName() != null) {
                            countedNames.add(part.getName());
                        }
                    }
                }
            } catch (IOException | ServletException | IllegalStateException ignored) {
                // 非標準 Servlet Part 容器時退回下方 MultipartHttpServletRequest 與 ParameterMap 累加
            }
        }
        if (request instanceof MultipartHttpServletRequest multipartRequest) {
            for (Map.Entry<String, List<MultipartFile>> entry : multipartRequest.getMultiFileMap().entrySet()) {
                if (entry.getKey() != null && countedNames.contains(entry.getKey())) {
                    continue;
                }
                for (MultipartFile file : entry.getValue()) {
                    if (file != null) {
                        total = addCappedBytes(total, Math.max(0L, file.getSize()));
                    }
                }
                if (entry.getKey() != null) {
                    countedNames.add(entry.getKey());
                }
            }
        }
        for (Map.Entry<String, String[]> entry : request.getParameterMap().entrySet()) {
            if (entry.getKey() != null && countedNames.contains(entry.getKey())) {
                continue;
            }
            if (entry.getKey() != null) {
                total = addCappedBytes(total, entry.getKey().getBytes(StandardCharsets.UTF_8).length);
            }
            String[] values = entry.getValue();
            if (values != null) {
                for (String value : values) {
                    if (value != null) {
                        total = addCappedBytes(total, value.getBytes(StandardCharsets.UTF_8).length);
                    }
                }
            }
        }
        return total;
    }

    private long addCappedBytes(long current, long delta) {
        if (current > MAX_REQUEST_BYTES || delta > MAX_REQUEST_BYTES - current) {
            return MAX_REQUEST_BYTES + 1L;
        }
        return current + delta;
    }

    public List<CatalogCsvRow> read(MultipartFile file, String role) {
        String label = roleLabel(role);
        if (file == null || file.isEmpty()) {
            throw new AppException("EMPTY_FILE", label + "不可為空", 400);
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new AppException("FILE_TOO_LARGE", label + "不得超過 1 MiB", 413);
        }
        byte[] content;
        try (InputStream stream = file.getInputStream()) {
            content = stream.readNBytes(MAX_FILE_BYTES + 1);
        } catch (IOException exception) {
            throw new AppException("UNREADABLE_FILE", "無法讀取" + label, 400);
        }
        if (content.length > MAX_FILE_BYTES) {
            throw new AppException("FILE_TOO_LARGE", label + "不得超過 1 MiB", 413);
        }
        String text = decode(content, label);
        if (text.startsWith("\uFEFF")) {
            text = text.substring(1);
        }
        List<CatalogCsvRow> rows = new ArrayList<>();
        try (CSVParser parser = CSVFormat.RFC4180.parse(new StringReader(text))) {
            boolean headerSeen = false;
            for (CSVRecord record : parser) {
                if (!headerSeen) {
                    if (!record.toList().equals(List.of("sku", "name", "price"))) {
                        throw new AppException("INVALID_HEADER", label + "標頭必須依序為 sku,name,price", 400);
                    }
                    headerSeen = true;
                    continue;
                }
                int rowNumber = rows.size() + 1;
                if (rowNumber > MAX_ROWS) {
                    throw new AppException("TOO_MANY_ROWS", label + "最多 500 筆資料記錄", 413);
                }
                if (record.size() != 3) {
                    throw new AppException(
                            "INVALID_CSV_STRUCTURE",
                            label + "第 " + rowNumber + " 筆資料記錄必須恰有三個欄位",
                            400);
                }
                rows.add(new CatalogCsvRow(
                        rowNumber,
                        record.get(0).trim(),
                        record.get(1).trim(),
                        record.get(2).trim()));
            }
        } catch (IOException | UncheckedIOException exception) {
            throw new AppException("INVALID_CSV_STRUCTURE", label + " CSV 結構無法解析", 400);
        }
        if (rows.isEmpty()) {
            throw new AppException("EMPTY_CATALOG", label + "至少需要一筆資料記錄", 400);
        }
        return List.copyOf(rows);
    }

    private String decode(byte[] content, String label) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(content))
                    .toString();
        } catch (CharacterCodingException exception) {
            throw new AppException("INVALID_ENCODING", label + "必須為合法 UTF-8", 400);
        }
    }

    private String roleLabel(String role) {
        return "baseline".equals(role) ? "基準清單" : "待匯入清單";
    }
}
