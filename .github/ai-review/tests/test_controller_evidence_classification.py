from check_dual_rail import (
    check_forbidden_getall_endpoints,
    check_missing_dual_rail_endpoints,
)
from check_rules import (
    NON_AGGREGATE_CONTROLLER_CLASSIFICATIONS,
    PENDING_DUAL_RAIL_MIGRATION,
    RULE_FORBIDDEN_GETALL_ENDPOINT,
    RULE_MISSING_DUAL_RAIL_RETRIEVAL,
    is_valid_non_aggregate_classification,
)
from dual_rail_inspector import DualRailRuleInspector
from review_snapshot import InspectionStatus, ReviewSnapshot
from source_budget import SourceReadBudget


def _make_controller_snapshot(path: str, code: str) -> ReviewSnapshot:
    return ReviewSnapshot(
        files=[{"filename": path, "status": "added"}],
        head_sha="1111111111111111111111111111111111111111",
        base_sha="0000000000000000000000000000000000000000",
        repo_name="twinatrick/Backend-Architecture-Lab",
        source_budget=SourceReadBudget(),
        repository_getter=lambda _url, params=None: {"truncated": False, "tree": []},
        content_fetcher=lambda _repo, req_path, _sha: code if req_path == path else "",
    )


def test_non_aggregate_classifications_require_structured_evidence() -> None:
    assert "AiController" in NON_AGGREGATE_CONTROLLER_CLASSIFICATIONS
    assert "OperationalIncidentInternalController" in NON_AGGREGATE_CONTROLLER_CLASSIFICATIONS
    incident_meta = NON_AGGREGATE_CONTROLLER_CLASSIFICATIONS[
        "OperationalIncidentInternalController"
    ]
    assert incident_meta["list_owner_controller"] == "OperationalIncidentController"
    for name, entry in NON_AGGREGATE_CONTROLLER_CLASSIFICATIONS.items():
        assert is_valid_non_aggregate_classification(entry), f"{name} 結構化分類證據不完整"
    assert "DiaryController" not in NON_AGGREGATE_CONTROLLER_CLASSIFICATIONS
    assert "UsageController" not in NON_AGGREGATE_CONTROLLER_CLASSIFICATIONS
    assert len(PENDING_DUAL_RAIL_MIGRATION) == 0


def test_command_only_controllers_pass_dual_rail_and_prove_compliance() -> None:
    ai_path = (
        "backend-external-api-service/src/main/java/"
        "com/example/BackendArchitectureLab/Controller/AiController.java"
    )
    ai_code = """
    package com.example.BackendArchitectureLab.Controller;
    import org.springframework.web.bind.annotation.PostMapping;
    import org.springframework.web.bind.annotation.RequestMapping;
    import org.springframework.web.bind.annotation.RestController;
    @RestController
    @RequestMapping("/ai")
    public class AiController {
        @PostMapping("/chat")
        public ResponseType<ChatResponseVo> chat(@ApiBody ChatCompletionRequest request) {
            return ResponseType.Success(null);
        }
    }
    """
    assert check_missing_dual_rail_endpoints(ai_path, ai_code) == []
    assert check_forbidden_getall_endpoints(ai_path, ai_code, ai_code.splitlines()) == []

    snapshot = _make_controller_snapshot(ai_path, ai_code)
    inspector = DualRailRuleInspector(RULE_MISSING_DUAL_RAIL_RETRIEVAL)
    finding = {"location": f"{ai_path}:7", "rule": RULE_MISSING_DUAL_RAIL_RETRIEVAL}
    result = inspector.inspect(finding, snapshot)
    assert result.status == InspectionStatus.COMPLIANT


def test_command_only_controller_adding_unbounded_list_is_still_blocked() -> None:
    ai_path = (
        "backend-external-api-service/src/main/java/"
        "com/example/BackendArchitectureLab/Controller/AiController.java"
    )
    drifted_code = """
    package com.example.BackendArchitectureLab.Controller;
    import java.util.List;
    import org.springframework.web.bind.annotation.GetMapping;
    import org.springframework.web.bind.annotation.RestController;
    @RestController
    public class AiController {
        @GetMapping("/history")
        @RequirePermission("View")
        @ApiOperationAuth(summary = "歷史紀錄", description = "偷加無分頁清單")
        public ResponseType<List<ChatHistoryVo>> listAllHistory() {
            return ResponseType.Success(List.of());
        }
    }
    """
    findings = check_forbidden_getall_endpoints(ai_path, drifted_code, drifted_code.splitlines())
    assert len(findings) == 1
    assert findings[0]["rule"] == RULE_FORBIDDEN_GETALL_ENDPOINT

    snapshot = _make_controller_snapshot(ai_path, drifted_code)
    inspector = DualRailRuleInspector(RULE_MISSING_DUAL_RAIL_RETRIEVAL)
    finding = {"location": f"{ai_path}:6", "rule": RULE_MISSING_DUAL_RAIL_RETRIEVAL}
    result = inspector.inspect(finding, snapshot)
    assert result.status == InspectionStatus.VIOLATION


def test_unclassified_aggregate_controller_missing_rail_is_blocked() -> None:
    order_path = (
        "backend-job-service/src/main/java/"
        "com/example/BackendArchitectureLab/Controller/OrderRecordController.java"
    )
    order_code = """
    package com.example.BackendArchitectureLab.Controller;
    import org.springframework.web.bind.annotation.PostMapping;
    import org.springframework.web.bind.annotation.RestController;
    @RestController
    public class OrderRecordController {
        @PostMapping("/search")
        public ResponseType<PageResult<OrderVo>> search(@ApiBody OrderSearchQuery query) {
            return ResponseType.Success(null);
        }
    }
    """
    findings = check_missing_dual_rail_endpoints(order_path, order_code)
    assert len(findings) == 1
    assert "GET /stream" in findings[0]["problem"]


def test_internal_post_command_with_input_passes_while_unbounded_get_is_blocked() -> None:
    ai_inner_path = (
        "backend-external-api-service/src/main/java/"
        "com/example/BackendArchitectureLab/Controller/AiInternalController.java"
    )
    ai_inner_code = """
    package com.example.BackendArchitectureLab.Controller;
    import java.util.List;
    import org.springframework.web.bind.annotation.PostMapping;
    import org.springframework.web.bind.annotation.RequestMapping;
    import org.springframework.web.bind.annotation.RequestParam;
    import org.springframework.web.bind.annotation.RestController;
    @RestController
    @RequestMapping("/ai/inner")
    public class AiInternalController {
        @PostMapping("/analyze-jobs")
        public List<AiJobPostingVo> analyzeJobPostings(
                @RequestParam("companyName") String companyName,
                @RequestParam("htmlContent") String htmlContent) {
            return List.of();
        }
    }
    """
    assert (
        check_forbidden_getall_endpoints(ai_inner_path, ai_inner_code, ai_inner_code.splitlines())
        == []
    )

    bad_inner_code = """
    package com.example.BackendArchitectureLab.Controller;
    import java.util.List;
    import org.springframework.web.bind.annotation.GetMapping;
    import org.springframework.web.bind.annotation.RequestMapping;
    import org.springframework.web.bind.annotation.RestController;
    @RestController
    @RequestMapping("/incidents/inner")
    public class OperationalIncidentInternalController {
        @GetMapping("/all")
        public List<OperationalIncidentVo> listAll() {
            return List.of();
        }
    }
    """
    bad_findings = check_forbidden_getall_endpoints(
        ai_inner_path, bad_inner_code, bad_inner_code.splitlines()
    )
    assert len(bad_findings) == 1
    assert bad_findings[0]["rule"] == RULE_FORBIDDEN_GETALL_ENDPOINT
