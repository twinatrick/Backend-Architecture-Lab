from typing import Any

import check_rules
from check_dual_rail import (
    check_forbidden_getall_endpoints,
    check_missing_dual_rail_endpoints,
    extract_controller_class,
    has_search_rail_endpoint,
    has_stream_rail_endpoint,
)
from java_code_analyzer import analyze_java_source
from review_snapshot import (
    InspectionStatus,
    ReviewSnapshot,
    RuleInspectionResult,
    RuleInspector,
)


class DualRailRuleInspector(RuleInspector):
    """雙軌獲取與無界端點確定性查證器：支援對已驗證分類之非聚合根與完整雙軌 Controller 證明合規。"""

    def __init__(self, rule_name: str = check_rules.RULE_MISSING_DUAL_RAIL_RETRIEVAL) -> None:
        self.rule_name = rule_name

    def inspect(self, finding: dict[str, Any], snapshot: ReviewSnapshot) -> RuleInspectionResult:
        rel_path, line_num = snapshot.parse_location(str(finding.get("location", "")))
        location = str(finding.get("location", ""))
        if not rel_path:
            return RuleInspectionResult(
                status=InspectionStatus.NOT_APPLICABLE,
                rule_name=self.rule_name,
                location=location,
                verdict_reason="缺少有效檔案路徑",
            )
        norm_path = rel_path.replace("\\", "/")
        if "/src/test/" in norm_path or norm_path.endswith("Test.java"):
            return RuleInspectionResult(
                status=InspectionStatus.NOT_APPLICABLE,
                rule_name=self.rule_name,
                location=f"{rel_path}:{line_num}",
                verdict_reason="雙軌獲取與無界清單端點規則僅適用於生產環境 Controller",
            )
        if not norm_path.endswith("Controller.java"):
            return RuleInspectionResult(
                status=InspectionStatus.INCONCLUSIVE,
                rule_name=self.rule_name,
                location=f"{rel_path}:{line_num}",
                verdict_reason="目標檔案非 Controller，雙軌工具不對 Service 或其他層做合規背書",
                missing_context=("non_controller_unbounded_query_review",),
            )

        content = snapshot.get_file_content(rel_path)
        if content is None:
            return RuleInspectionResult(
                status=InspectionStatus.INCONCLUSIVE,
                rule_name=self.rule_name,
                location=f"{rel_path}:{line_num}",
                verdict_reason=f"無法取得 {rel_path} 完整原始碼",
                missing_context=("missing_full_file_content",),
            )

        analysis = analyze_java_source(content)
        if not analysis.parse_complete:
            return RuleInspectionResult(
                status=InspectionStatus.INCONCLUSIVE,
                rule_name=self.rule_name,
                location=f"{rel_path}:{line_num}",
                verdict_reason="Java 原始碼結構未完整閉合，無法執行雙軌與無界端點合規證明",
                missing_context=("incomplete_java_syntax",),
            )

        lines = content.splitlines()
        getall_violations = check_forbidden_getall_endpoints(
            rel_path, content, lines, changed_lines=None, is_test=False
        )
        missing_violations = check_missing_dual_rail_endpoints(
            rel_path, content, changed_lines=None, is_test=False
        )
        target_violations = (
            getall_violations
            if self.rule_name == check_rules.RULE_FORBIDDEN_GETALL_ENDPOINT
            else missing_violations + getall_violations
        )
        if target_violations:
            first_hit = target_violations[0]
            return RuleInspectionResult(
                status=InspectionStatus.VIOLATION,
                rule_name=self.rule_name,
                location=str(first_hit.get("location", f"{rel_path}:{line_num}")),
                verdict_reason=str(first_hit.get("problem", "違反雙軌與無界端點規範")),
                verified_snippet=str(first_hit.get("evidence", "")),
                confirmed_findings=tuple(target_violations),
            )

        controller_name = extract_controller_class(content)
        if not controller_name:
            return RuleInspectionResult(
                status=InspectionStatus.NOT_APPLICABLE,
                rule_name=self.rule_name,
                location=f"{rel_path}:{line_num}",
                verdict_reason="檔案未宣告 Spring Controller 類別",
            )

        if controller_name in check_rules.PENDING_DUAL_RAIL_MIGRATION:
            return RuleInspectionResult(
                status=InspectionStatus.COMPLIANT,
                rule_name=self.rule_name,
                location=f"{rel_path}:{line_num}",
                verdict_reason=f"{controller_name} 列於 PENDING_DUAL_RAIL_MIGRATION 燃盡列管清單",
                verified_snippet=f"class {controller_name}",
            )

        meta = check_rules.NON_AGGREGATE_CONTROLLER_CLASSIFICATIONS.get(controller_name)
        if check_rules.is_valid_non_aggregate_classification(meta) and meta is not None:
            owner = meta.get("list_owner_controller") or "無持久化聚合根清單"
            return RuleInspectionResult(
                status=InspectionStatus.COMPLIANT,
                rule_name=self.rule_name,
                location=f"{rel_path}:{line_num}",
                verdict_reason=(
                    f"{controller_name} 已驗證為非聚合根入口（role={meta.get('role')}, "
                    f"list_owner={owner}），且確認無新增無分頁集合查詢端點"
                ),
                verified_snippet=f"class {controller_name}",
            )

        if has_search_rail_endpoint(content) and has_stream_rail_endpoint(content):
            return RuleInspectionResult(
                status=InspectionStatus.COMPLIANT,
                rule_name=self.rule_name,
                location=f"{rel_path}:{line_num}",
                verdict_reason=(
                    f"{controller_name} 已具備 POST /search 與 GET /stream 雙軌端點且無無界清單"
                ),
                verified_snippet=f"class {controller_name}",
            )

        return RuleInspectionResult(
            status=InspectionStatus.INCONCLUSIVE,
            rule_name=self.rule_name,
            location=f"{rel_path}:{line_num}",
            verdict_reason="未能完成雙軌與無界端點合規證明",
            missing_context=("dual_rail_verification_incomplete",),
        )


def register_dual_rail_inspectors(inspectors: dict[str, RuleInspector]) -> None:
    """註冊雙軌獲取與無界端點查證器至規則註冊表。"""
    missing_insp = DualRailRuleInspector(check_rules.RULE_MISSING_DUAL_RAIL_RETRIEVAL)
    getall_insp = DualRailRuleInspector(check_rules.RULE_FORBIDDEN_GETALL_ENDPOINT)
    inspectors["RULE_MISSING_DUAL_RAIL_RETRIEVAL"] = missing_insp
    inspectors[check_rules.RULE_MISSING_DUAL_RAIL_RETRIEVAL] = missing_insp
    inspectors["RULE_FORBIDDEN_GETALL_ENDPOINT"] = getall_insp
    inspectors[check_rules.RULE_FORBIDDEN_GETALL_ENDPOINT] = getall_insp
