import re
from typing import Any

from check_rules import (
    ALLOWED_STUBS,
    COLLECTION_EXEMPT_ROLES,
    NON_AGGREGATE_CONTROLLER_CLASSIFICATIONS,
    PENDING_DUAL_RAIL_MIGRATION,
    RULE_FORBIDDEN_GETALL_ENDPOINT,
    RULE_MISSING_DUAL_RAIL_RETRIEVAL,
    RULE_UNIMPLEMENTED_METHOD_STUB,
    is_valid_non_aggregate_classification,
    make_finding,
)
from controller_classifications import (
    CLASS_DECL_PATTERN,
    extract_controller_class,
    iter_controller_endpoints,
)

STUB_EXCEPTION_PATTERN = re.compile(
    r"\bthrow\s+new\s+(?:UnsupportedOperationException|NotImplementedException)\b"
)
TODO_IMPLEMENT_PATTERN = re.compile(
    r"(?://|/\*)\s*(?:TODO|FIXME)\s*:\s*implement\b", re.IGNORECASE
)
COLLECTION_VO_RETURN_PATTERN = re.compile(
    r"\b(?:ResponseType|ResponseEntity)\s*<\s*(?:List|Set|Collection)\s*<\s*[A-Z]\w*Vo\b"
    r"|\b(?:List|Set|Collection)\s*<\s*[A-Z]\w*Vo\s*>"
)
PAGING_PARAM_PATTERN = re.compile(
    r"\b(?:SearchQuery|BaseSearchQuery|Pageable|chunkSize)\b"
    r"|@(?:RequestParam|ApiQuery)\b[^\)]*\b(?:page|size)\b"
)
STREAM_RETURN_PATTERN = re.compile(r"\b(?:Flux\s*<\s*ServerSentEvent|SseEmitter)\b")
CLASS_REQUEST_MAPPING_PATTERN = re.compile(r"@RequestMapping\s*\(([^)]*)\)")
CURRENT_USER_SUBPATH_PATTERN = re.compile(r'"/(?:current|me|profile)(?:/|")')
BATCH_COMMAND_SUBPATH_PATTERN = re.compile(r'"/(?:batch|batch-query)(?:/|")')


def _extract_class_base_path(content: str) -> str:
    class_match = CLASS_DECL_PATTERN.search(content)
    header = content[: class_match.start()] if class_match else content
    mapping_match = CLASS_REQUEST_MAPPING_PATTERN.search(header)
    return mapping_match.group(1) if mapping_match else ""


def check_unimplemented_stubs(
    path: str,
    lines: list[str],
    changed_lines: set[int] | None = None,
    is_test: bool = False,
) -> list[dict[str, Any]]:
    """檢測程式碼中是否殘留未實作例外或未實作之 TODO 標記。"""
    if is_test:
        return []
    filename = path.replace("\\", "/").rsplit("/", 1)[-1]
    normalized_path = path.replace("\\", "/").lstrip("./")
    if filename in ALLOWED_STUBS or normalized_path in ALLOWED_STUBS:
        return []

    findings: list[dict[str, Any]] = []
    for line_idx, raw_line in enumerate(lines, start=1):
        if changed_lines is not None and line_idx not in changed_lines:
            continue
        line = raw_line.lstrip("+- ")
        stub_match = STUB_EXCEPTION_PATTERN.search(line)
        if stub_match:
            findings.append(
                make_finding(
                    path,
                    line_idx,
                    "HIGH",
                    "architecture",
                    RULE_UNIMPLEMENTED_METHOD_STUB,
                    "方法內部丟出未實作例外，屬於未完成之存根代碼 (Stub)。",
                    stub_match.group(0),
                    "未完成之存根代碼可能導致執行時拋出異常，破壞契約一致性與功能完整性。",
                    "請落實業務邏輯或底層實作，嚴禁在生產代碼中殘留未實作存根。",
                )
            )
            continue

        todo_match = TODO_IMPLEMENT_PATTERN.search(line)
        if todo_match:
            findings.append(
                make_finding(
                    path,
                    line_idx,
                    "HIGH",
                    "maintainability",
                    RULE_UNIMPLEMENTED_METHOD_STUB,
                    "代碼中留存未實作之 TODO/FIXME 標記。",
                    todo_match.group(0),
                    "殘留 TODO 存根可能導致代碼處於未閉環狀態即提交上線。",
                    "請於提交前完成所有宣告功能並移除 TODO 存根註記。",
                )
            )

    return findings


def check_forbidden_getall_endpoints(
    path: str,
    content: str,
    lines: list[str],
    changed_lines: set[int] | None = None,
    is_test: bool = False,
) -> list[dict[str, Any]]:
    """檢測 Controller（含已分類之純命令入口）是否暴露無分頁或無邊界之集合查詢端點。"""
    if is_test or not path.endswith("Controller.java"):
        return []

    controller_name = extract_controller_class(content)
    if not controller_name or controller_name in PENDING_DUAL_RAIL_MIGRATION:
        return []

    classification = NON_AGGREGATE_CONTROLLER_CLASSIFICATIONS.get(controller_name)
    if (
        is_valid_non_aggregate_classification(classification)
        and classification is not None
        and classification.get("role") in COLLECTION_EXEMPT_ROLES
    ):
        return []

    base_path = _extract_class_base_path(content)
    findings: list[dict[str, Any]] = []
    for line_num, annotations_text, return_type, method_name, params_text in (
        iter_controller_endpoints(content, lines)
    ):
        if not re.search(r"@(?:Get|Post|Request)Mapping\b", annotations_text):
            continue
        if changed_lines is not None and line_num not in changed_lines:
            continue
        if not COLLECTION_VO_RETURN_PATTERN.search(return_type):
            continue
        if STREAM_RETURN_PATTERN.search(return_type) or "stream" in method_name.lower():
            continue
        if PAGING_PARAM_PATTERN.search(params_text):
            continue
        if "{" in annotations_text or "{" in base_path:
            continue
        if CURRENT_USER_SUBPATH_PATTERN.search(annotations_text):
            continue
        if "@PostMapping" in annotations_text and BATCH_COMMAND_SUBPATH_PATTERN.search(
            annotations_text
        ):
            continue
        if (
            "@PostMapping" in annotations_text
            and "/inner" in base_path
            and re.search(r"@(?:RequestBody|ApiBody)\b[\s\S]*?\b(?:List|Set)\s*<", params_text)
        ):
            continue

        findings.append(
            make_finding(
                path,
                line_num,
                "HIGH",
                "performance",
                RULE_FORBIDDEN_GETALL_ENDPOINT,
                f"Controller 方法 '{method_name}' 暴露無分頁之集合查詢端點，違反無界端點根除紀律。",
                f"{return_type} {method_name}({params_text.strip()[:60]})",
                "全量無分頁查詢可能導致巨量資料載入導致 OOM 或閘道連線逾時崩潰。",
                "請改為 POST /search 分頁查詢或 GET /stream 串流端點，嚴禁公開無分頁集合查詢。",
            )
        )

    return findings


def has_search_rail_endpoint(content: str) -> bool:
    """判定 Controller 是否具備合法 POST /search 搜尋軌端點。"""
    return bool(
        re.search(
            r"@PostMapping\b[^{};]*?\bsearch\w*\s*\(",
            content,
            re.DOTALL | re.IGNORECASE,
        )
        or re.search(r"@PostMapping\b[^{};]*?\bSearchQuery\b", content, re.DOTALL)
    )


def has_stream_rail_endpoint(content: str) -> bool:
    """判定 Controller 是否具備合法 GET /stream 串流軌端點。"""
    return bool(
        re.search(
            r"@GetMapping\b[^{};]*?\b(?:SseEmitter|Flux\s*<\s*ServerSentEvent)",
            content,
            re.DOTALL,
        )
    )


def check_missing_dual_rail_endpoints(
    path: str,
    content: str,
    changed_lines: set[int] | None = None,
    is_test: bool = False,
) -> list[dict[str, Any]]:
    """檢測聚合根 Controller 是否具備雙軌獲取端點（POST /search 與 GET /stream）。"""
    if is_test or not path.endswith("Controller.java"):
        return []

    controller_name = extract_controller_class(content)
    if not controller_name or controller_name in PENDING_DUAL_RAIL_MIGRATION:
        return []

    classification = NON_AGGREGATE_CONTROLLER_CLASSIFICATIONS.get(controller_name)
    if is_valid_non_aggregate_classification(classification):
        return []

    class_match = CLASS_DECL_PATTERN.search(content)
    class_line = content[: class_match.start()].count("\n") + 1 if class_match else 1
    if changed_lines is not None and class_line not in changed_lines:
        return []

    has_search = has_search_rail_endpoint(content)
    has_stream = has_stream_rail_endpoint(content)

    findings: list[dict[str, Any]] = []
    if not has_search:
        findings.append(
            make_finding(
                path,
                class_line,
                "HIGH",
                "architecture",
                RULE_MISSING_DUAL_RAIL_RETRIEVAL,
                f"聚合根 Controller '{controller_name}' 缺少 POST /search 分頁檢索端點。",
                f"class {controller_name}",
                "未提供標準分頁搜尋端點，無法支援前端分頁檢索與條件篩選功能。",
                "請依規範實作 POST /search 分頁搜尋端點，並繼承 BaseSearchQuery 結構。",
            )
        )

    if not has_stream:
        findings.append(
            make_finding(
                path,
                class_line,
                "HIGH",
                "architecture",
                RULE_MISSING_DUAL_RAIL_RETRIEVAL,
                f"聚合根 Controller '{controller_name}' 缺少 GET /stream 串流獲取端點。",
                f"class {controller_name}",
                "未提供 Server-Sent Events (SSE) 串流端點，大量資料全量獲取時將引發記憶體與連線問題。",
                "請依規範實作 GET /stream 串流端點，回傳 Flux<ServerSentEvent<List<Vo>>>。",
            )
        )

    return findings
