package com.example.BackendArchitectureLab.Util;

import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.PriceType;
import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.Scope;
import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.Status;
import com.example.BackendArchitectureLab.Exception.AppException;
import com.example.BackendArchitectureLab.Vo.CatalogCheckIssueVo;
import com.example.BackendArchitectureLab.Vo.CatalogCheckReportVo;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CatalogCheckEngineTest {
    private final CatalogCsvReader reader = new CatalogCsvReader();
    private final CatalogCheckEngine engine = new CatalogCheckEngine();

    @ParameterizedTest
    @EnumSource(PriceType.class)
    void bothPriceTypesAndDifferentNamesPass(PriceType type) {
        CatalogCheckReportVo report = check("A,舊名,100\nB,舊名,200", " A , 新名 ,100.00", type);
        assertThat(report.getStatus()).isEqualTo(Status.PASSED);
        assertThat(report.getPriceType()).isEqualTo(type);
        assertThat(report.getValidRows()).isEqualTo(1);
        assertThat(report.getIssues()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "119.99,PASSED",
            "120,REVIEW_REQUIRED",
            "120.01,REVIEW_REQUIRED",
            "80.01,PASSED",
            "80,REVIEW_REQUIRED",
            "79.99,REVIEW_REQUIRED"
    })
    void exactBidirectionalThreshold(String price, Status status) {
        for (PriceType type : PriceType.values()) {
            CatalogCheckReportVo report = check("A,商品,100", "A,商品," + price, type);
            assertThat(report.getStatus()).isEqualTo(status);
            assertThat(report.getWarningThreshold()).isEqualByComparingTo("0.20");
        }
    }

    @Test
    void allLegalDuplicateSkusParticipateDespiteOtherErrors() {
        CatalogCheckReportVo report = check("A,商品,100", " A ,,0\nA,商品,100\na,商品,100", PriceType.SELLING_PRICE);
        assertThat(report.getStatus()).isEqualTo(Status.REJECTED);
        assertThat(report.getErrorCount()).isEqualTo(4);
        assertThat(report.getValidRows()).isEqualTo(1);
        assertThat(report.getInfoCount()).isEqualTo(1);
        assertThat(report.getWarningCount()).isZero();
        assertThat(report.getIssues().stream().filter(issue -> "DUPLICATE_SKU".equals(issue.getCode())))
                .extracting(CatalogCheckIssueVo::getRowNumber).containsExactly(1, 2);
        assertThat(report.getIssues().stream().filter(issue -> issue.getRowNumber() == 1)).hasSize(3);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.00", "-1", "+1", "1e2", "00100", "100.", ".5", "100.000", "100000000", "$100"})
    void invalidPricesAreRowErrors(String price) {
        CatalogCheckReportVo report = check("A,商品,100", "A,商品," + price, PriceType.PURCHASE_COST);
        assertThat(report.getErrorCount()).isEqualTo(1);
        assertThat(report.getIssues()).extracting(CatalogCheckIssueVo::getCode).containsExactly("INVALID_PRICE");
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.01", "0.50", "100", "100.0", "100.00", "99999999.99"})
    void validPriceBoundaries(String price) {
        assertThat(check("A,商品," + price, "A,商品," + price, PriceType.SELLING_PRICE).getStatus()).isEqualTo(Status.PASSED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"中文", "A/B", "A B", ".A", "_A", "-A"})
    void invalidSkuDoesNotLeakIntoReport(String sku) {
        CatalogCheckReportVo report = check("A,商品,100", sku + ",商品,100", PriceType.SELLING_PRICE);
        assertThat(report.getIssues()).hasSize(1);
        assertThat(report.getIssues().getFirst().getSku()).isNull();
        assertThat(report.getIssues().getFirst().getCode()).isEqualTo("INVALID_SKU");
    }

    @Test
    void skuAndNameLengthBoundaries() {
        String validSku = "A".repeat(64);
        String validName = "品".repeat(120);
        assertThat(check(validSku + "," + validName + ",100", validSku + "," + validName + ",100", PriceType.SELLING_PRICE)
                .getStatus()).isEqualTo(Status.PASSED);
        CatalogCheckReportVo report = check("A,商品,100", "A".repeat(65) + "," + "品".repeat(121) + ",bad", PriceType.SELLING_PRICE);
        assertThat(report.getErrorCount()).isEqualTo(3);
        assertThat(report.getValidRows()).isZero();
    }

    @Test
    void allNewSkusRequireBatchReviewButPartialMatchDoesNot() {
        CatalogCheckReportVo allNew = check("A,商品,100", "B,商品,100", PriceType.SELLING_PRICE);
        assertThat(allNew.getStatus()).isEqualTo(Status.REVIEW_REQUIRED);
        assertThat(allNew.getInfoCount()).isEqualTo(1);
        assertThat(allNew.getIssues().getLast().getScope()).isEqualTo(Scope.BATCH);
        assertThat(allNew.getIssues().getLast().getRowNumber()).isNull();
        assertThat(allNew.getIssues().getLast().getSku()).isNull();

        CatalogCheckReportVo partial = check("A,商品,100", "A,商品,100\nB,商品,100", PriceType.SELLING_PRICE);
        assertThat(partial.getStatus()).isEqualTo(Status.PASSED);
        assertThat(partial.getInfoCount()).isEqualTo(1);
    }

    @Test
    void baselineErrorsRejectEvenWhenCandidateNeverReferencesThemAndDetailsAreBounded() {
        StringBuilder baseline = new StringBuilder("A,商品,100");
        for (int index = 0; index < 25; index++) {
            baseline.append("\nBAD").append(index).append(",,0");
        }
        assertThatThrownBy(() -> check(baseline.toString(), "A,商品,100", PriceType.SELLING_PRICE))
                .isInstanceOfSatisfying(AppException.class, exception -> {
                    assertThat(exception.getHttpStatus()).isEqualTo(400);
                    assertThat(exception.getErrorType()).isEqualTo("INVALID_BASELINE");
                    assertThat(exception.getMessage()).contains("僅顯示前 20 項");
                    assertThat(exception.getMessage()).contains("第 2 筆");
                    assertThat(exception.getMessage()).doesNotContain("第 12 筆");
                });
        assertThatThrownBy(() -> check("A,商品,100\n A ,商品,100", "B,商品,100", PriceType.SELLING_PRICE))
                .isInstanceOfSatisfying(AppException.class, exception -> {
                    assertThat(exception.getHttpStatus()).isEqualTo(400);
                    assertThat(exception.getMessage()).contains("DUPLICATE_SKU");
                });
    }

    private CatalogCheckReportVo check(String baseline, String candidate, PriceType type) {
        return engine.check(reader.read(file(baseline), "baseline"), reader.read(file(candidate), "candidate"), type);
    }

    private MockMultipartFile file(String rows) {
        return new MockMultipartFile("file", "synthetic.csv", "text/csv", ("sku,name,price\n" + rows).getBytes(StandardCharsets.UTF_8));
    }
}
