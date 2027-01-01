package com.example.BackendArchitectureLab.Util;

import com.example.BackendArchitectureLab.Bo.CatalogCsvRow;
import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.PriceType;
import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.Scope;
import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.Severity;
import com.example.BackendArchitectureLab.Domain.CatalogCheckTypes.Status;
import com.example.BackendArchitectureLab.Exception.AppException;
import com.example.BackendArchitectureLab.Vo.CatalogCheckIssueVo;
import com.example.BackendArchitectureLab.Vo.CatalogCheckReportVo;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Component
public class CatalogCheckEngine {
    public static final String RULE_VERSION = "1.0.0";
    public static final BigDecimal WARNING_THRESHOLD = new BigDecimal("0.20");
    public static final int MAX_BASELINE_ERROR_DETAILS = 20;
    private static final Pattern SKU = Pattern.compile("[A-Za-z0-9][A-Za-z0-9._-]{0,63}");
    private static final Pattern PRICE = Pattern.compile("(?:0|[1-9][0-9]{0,7})(?:\\.[0-9]{1,2})?");

    public CatalogCheckReportVo check(List<CatalogCsvRow> baseline, List<CatalogCsvRow> candidate, PriceType priceType) {
        if (priceType == null) {
            throw new AppException("INVALID_REQUEST", "價格種類必須為 SELLING_PRICE 或 PURCHASE_COST", 400);
        }
        List<CatalogCheckIssueVo> baselineIssues = validate(baseline);
        if (!baselineIssues.isEmpty()) {
            String summary = baselineIssues.stream()
                    .limit(MAX_BASELINE_ERROR_DETAILS)
                    .map(item -> "第 " + item.getRowNumber() + " 筆 " + item.getCode())
                    .collect(Collectors.joining("、"));
            String suffix = baselineIssues.size() > MAX_BASELINE_ERROR_DETAILS
                    ? "（共 " + baselineIssues.size() + " 項錯誤，僅顯示前 20 項）"
                    : "";
            throw new AppException(
                    "INVALID_BASELINE",
                    "基準清單必須全部合法且 SKU 唯一：" + summary + suffix,
                    400);
        }
        Map<String, BigDecimal> prices = new HashMap<>();
        baseline.forEach(row -> prices.put(row.sku(), new BigDecimal(row.price())));
        List<CatalogCheckIssueVo> issues = validate(candidate);
        boolean[] invalidRows = new boolean[candidate.size() + 1];
        issues.forEach(issue -> invalidRows[issue.getRowNumber()] = true);
        int validRows = 0;
        int matchedRows = 0;
        for (CatalogCsvRow row : candidate) {
            if (invalidRows[row.rowNumber()]) {
                continue;
            }
            validRows++;
            BigDecimal oldPrice = prices.get(row.sku());
            if (oldPrice == null) {
                issues.add(issue(row, "NEW_SKU", Severity.INFO, "本次基準清單未匹配此 SKU"));
                continue;
            }
            matchedRows++;
            BigDecimal newPrice = new BigDecimal(row.price());
            if (newPrice.subtract(oldPrice).abs().compareTo(oldPrice.multiply(WARNING_THRESHOLD)) >= 0) {
                CatalogCheckIssueVo warning = issue(
                        row,
                        "PRICE_CHANGE_WARNING",
                        Severity.WARNING,
                        "價格絕對變動比例達百分之二十，請人工確認");
                warning.setBaselinePrice(oldPrice);
                warning.setCandidatePrice(newPrice);
                issues.add(warning);
            }
        }
        if (validRows == candidate.size() && matchedRows == 0) {
            issues.add(issue(null, "NO_MATCHED_SKU", Severity.WARNING, "整批沒有可與基準比價的 SKU，請確認清單口徑"));
        }
        CatalogCheckReportVo report = new CatalogCheckReportVo();
        report.setPriceType(priceType);
        report.setRuleVersion(RULE_VERSION);
        report.setWarningThreshold(WARNING_THRESHOLD);
        report.setTotalRows(candidate.size());
        report.setValidRows(validRows);
        report.setErrorCount(count(issues, Severity.ERROR));
        report.setWarningCount(count(issues, Severity.WARNING));
        report.setInfoCount(count(issues, Severity.INFO));
        report.setStatus(report.getErrorCount() > 0
                ? Status.REJECTED
                : report.getWarningCount() > 0 ? Status.REVIEW_REQUIRED : Status.PASSED);
        report.setIssues(List.copyOf(issues));
        return report;
    }

    private List<CatalogCheckIssueVo> validate(List<CatalogCsvRow> rows) {
        Map<String, Integer> occurrences = new HashMap<>();
        rows.stream()
                .filter(row -> validSku(row.sku()))
                .forEach(row -> occurrences.merge(row.sku(), 1, Integer::sum));
        List<CatalogCheckIssueVo> issues = new ArrayList<>();
        for (CatalogCsvRow row : rows) {
            if (!validSku(row.sku())) {
                issues.add(issue(row, "INVALID_SKU", Severity.ERROR, "SKU 不符合長度或字元限制"));
            } else if (occurrences.get(row.sku()) > 1) {
                issues.add(issue(row, "DUPLICATE_SKU", Severity.ERROR, "清單內 SKU 重複"));
            }
            if (row.name().isEmpty() || row.name().codePointCount(0, row.name().length()) > 120) {
                issues.add(issue(row, "INVALID_NAME", Severity.ERROR, "名稱長度必須為一至一百二十個字元"));
            }
            if (!PRICE.matcher(row.price()).matches() || new BigDecimal(row.price()).signum() <= 0) {
                issues.add(issue(row, "INVALID_PRICE", Severity.ERROR, "價格必須為範圍內的大於零一般十進位，最多兩位小數"));
            }
        }
        return issues;
    }

    private boolean validSku(String sku) {
        return SKU.matcher(sku).matches();
    }

    private CatalogCheckIssueVo issue(CatalogCsvRow row, String code, Severity severity, String message) {
        CatalogCheckIssueVo issue = new CatalogCheckIssueVo();
        issue.setScope(row == null ? Scope.BATCH : Scope.ROW);
        issue.setRowNumber(row == null ? null : row.rowNumber());
        issue.setSku(row != null && validSku(row.sku()) ? row.sku() : null);
        issue.setCode(code);
        issue.setSeverity(severity);
        issue.setMessage(message);
        return issue;
    }

    private int count(List<CatalogCheckIssueVo> issues, Severity severity) {
        return (int) issues.stream().filter(issue -> issue.getSeverity() == severity).count();
    }
}
