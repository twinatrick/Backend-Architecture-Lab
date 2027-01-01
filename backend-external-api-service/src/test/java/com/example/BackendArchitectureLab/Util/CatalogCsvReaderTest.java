package com.example.BackendArchitectureLab.Util;

import com.example.BackendArchitectureLab.Exception.AppException;
import jakarta.servlet.http.Part;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockMultipartHttpServletRequest;
import org.springframework.mock.web.MockPart;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CatalogCsvReaderTest {
    private final CatalogCsvReader reader = new CatalogCsvReader();

    @Test
    void bomQuotedNewlinesEscapedQuotesAndFinalNewlineHaveRecordNumbers() {
        var rows = reader.read(file("\uFEFFsku,name,price\r\nA,\"兩行\r\n名稱\",100\r\nB,\"名稱\"\"引號\",100\r\n"), "candidate");
        assertThat(rows).hasSize(2);
        assertThat(rows.getFirst().rowNumber()).isEqualTo(1);
        assertThat(rows.getLast().rowNumber()).isEqualTo(2);
        assertThat(rows.getFirst().name()).contains("\r\n");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "sku,name,price",
            "",
            "sku,price,name\nA,100,品",
            "SKU,name,price\nA,品,100",
            " sku,name,price\nA,品,100",
            "sku,name,price,extra\nA,品,100,x",
            "sku,name,price\n\nA,品,100",
            "sku,name,price\nA,品",
            "sku,name,price\nA,品,100,x",
            "sku,name,price\nA,\"未閉合,100",
            "sku,name,price\nA,\"名稱\"x,100",
            "sku,name,price\n   \nA,品,100"
    })
    void malformedDocumentsFailWithoutRawContent(String text) {
        assertThatThrownBy(() -> reader.read(file(text), "baseline"))
                .isInstanceOfSatisfying(AppException.class, exception -> {
                    assertThat(exception.getHttpStatus()).isEqualTo(400);
                    assertThat(exception.getMessage()).doesNotContain("未閉合");
                });
    }

    @Test
    void invalidUtf8IsNotSilentlyReplaced() {
        byte[] bytes = {(byte) 0xC3, (byte) 0x28};
        assertThatThrownBy(() -> reader.read(new MockMultipartFile("file", bytes), "candidate"))
                .isInstanceOfSatisfying(AppException.class,
                        exception -> assertThat(exception.getErrorType()).isEqualTo("INVALID_ENCODING"));
    }

    @Test
    void fiveHundredRowsPassButNextRecordRejectsEntireDocument() {
        String header = "sku,name,price\n";
        String rows = "A,商品,100\n".repeat(500);
        assertThat(reader.read(file(header + rows), "candidate")).hasSize(500);
        assertThatThrownBy(() -> reader.read(file(header + rows + "B,商品,100"), "candidate"))
                .isInstanceOfSatisfying(AppException.class, exception -> assertThat(exception.getHttpStatus()).isEqualTo(413));
    }

    @Test
    void exactFileByteBoundaryOverLimitAndRequestSizeBoundary() {
        byte[] prefix = "sku,name,price\nA,".getBytes(StandardCharsets.UTF_8);
        byte[] bytes = new byte[CatalogCsvReader.MAX_FILE_BYTES];
        Arrays.fill(bytes, (byte) 'x');
        System.arraycopy(prefix, 0, bytes, 0, prefix.length);
        byte[] ending = ",100".getBytes(StandardCharsets.UTF_8);
        System.arraycopy(ending, 0, bytes, bytes.length - ending.length, ending.length);
        MockMultipartFile exactLimit = new MockMultipartFile("file", bytes);
        assertThat(reader.read(exactLimit, "candidate")).hasSize(1);

        byte[] oversized = Arrays.copyOf(bytes, bytes.length + 1);
        assertThatThrownBy(() -> reader.read(new MockMultipartFile("file", oversized), "candidate"))
                .isInstanceOfSatisfying(AppException.class, exception -> assertThat(exception.getHttpStatus()).isEqualTo(413));

        try {
            MockHttpServletRequest okRequest = new MockHttpServletRequest();
            okRequest.setContent(new byte[16]);
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(okRequest));
            reader.validateRequestSize(exactLimit, exactLimit);

            MockHttpServletRequest oversizedRequest = new MockHttpServletRequest() {
                @Override
                public long getContentLengthLong() {
                    return CatalogCsvReader.MAX_REQUEST_BYTES + 1L;
                }
            };
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(oversizedRequest));
            assertThatThrownBy(() -> reader.validateRequestSize(exactLimit, exactLimit))
                    .isInstanceOfSatisfying(AppException.class, exception -> assertThat(exception.getHttpStatus()).isEqualTo(413));
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    @Test
    void chunkedMultipartWithoutContentLengthCountsExtraPartsAndParametersAgainstThreeMibLimit() {
        MockMultipartFile baseline = new MockMultipartFile("baseline", "b.csv", "text/csv", new byte[800 * 1024]);
        MockMultipartFile candidate = new MockMultipartFile("candidate", "c.csv", "text/csv", new byte[800 * 1024]);

        MockMultipartHttpServletRequest withinLimit = new MockMultipartHttpServletRequest();
        withinLimit.addFile(baseline);
        withinLimit.addFile(candidate);
        withinLimit.addParameter("priceType", "SELLING_PRICE");
        MockPart smallExtra = new MockPart("notes", new byte[512 * 1024]);
        withinLimit.addPart(smallExtra);

        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(withinLimit));
        try {
            assertThat(withinLimit.getContentLengthLong()).isEqualTo(-1L);
            reader.validateRequestSize(baseline, candidate);
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }

        MockMultipartHttpServletRequest overLimit = new MockMultipartHttpServletRequest();
        overLimit.addFile(baseline);
        overLimit.addFile(candidate);
        overLimit.addParameter("priceType", "SELLING_PRICE");
        Part oversizedExtra = new MockPart("extraField", new byte[1600 * 1024]);
        overLimit.addPart(oversizedExtra);

        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(overLimit));
        try {
            assertThat(overLimit.getContentLengthLong()).isEqualTo(-1L);
            assertThatThrownBy(() -> reader.validateRequestSize(baseline, candidate))
                    .isInstanceOfSatisfying(AppException.class, exception -> {
                        assertThat(exception.getHttpStatus()).isEqualTo(413);
                        assertThat(exception.getErrorType()).isEqualTo("FILE_TOO_LARGE");
                    });
        } finally {
            RequestContextHolder.resetRequestAttributes();
        }
    }

    private MockMultipartFile file(String content) {
        return new MockMultipartFile("file", "synthetic.csv", "text/csv", content.getBytes(StandardCharsets.UTF_8));
    }
}
