"""公開 Controller API 模型依賴圖掃描器。

動態解析對外 Controller 端點之輸入與輸出契約模型，並遞迴展開巢狀欄位型別，
建立公開 API 契約模型白名單，徹底避免非 Controller 物件（如內部 Event、Snapshot 等）被誤判。
"""

import logging
import re
from pathlib import Path
from typing import Any

from check_rules import (
    RULE_OPENAPI_DTO_CONTRACT,
    RULE_RESTFUL_ENDPOINT_NAMING,
    make_finding,
)
from java_code_analyzer import strip_comments_and_strings

BUILTIN_FRAMEWORK_TYPES = frozenset({
    "String", "Integer", "int", "Long", "long", "Double", "double", "Float", "float",
    "Boolean", "boolean", "Byte", "byte", "Short", "short", "Character", "char",
    "Void", "void", "Object", "UUID", "Date", "LocalDate", "LocalDateTime", "LocalTime",
    "Instant", "BigDecimal", "BigInteger", "Map", "HashMap", "List", "ArrayList", "Set",
    "HashSet", "Collection", "PageResult", "ResponseType", "ResponseEntity", "MultipartFile",
    "HttpServletRequest", "HttpServletResponse", "Principal", "Authentication", "Pageable",
    "Sort", "byte[]", "T", "ID", "Flux", "Mono", "ServerSentEvent", "ServerWebExchange",
    "Session", "Model", "RedirectAttributes", "BindingResult", "HttpStatus",
    "ApiBody", "ApiPath", "ApiQuery", "ApiControllerTag", "ApiOperationOk",
    "ApiOperationCreated", "ApiOperationNoContent", "ApiOperationBadRequest",
    "ApiOperationAuth", "ApiOperationForbidden", "ApiOperationNotFound",
    "ApiOperationError", "RequirePermission", "Valid", "Validated", "RequestBody",
    "PathVariable", "RequestParam", "RequestHeader", "RestController", "RequestMapping"
})

_PUBLIC_API_MODELS_CACHE: dict[Path, set[str]] | None = None

ENDPOINT_ANNOTATIONS = (
    "@GetMapping", "@PostMapping", "@PutMapping",
    "@DeleteMapping", "@PatchMapping", "@RequestMapping"
)

MODEL_DIR_KEYWORDS = ("/Vo/", "/vo/", "/Dto/", "/dto/")

BANNED_ROUTE_VERBS = (
    "/add", "/update", "/delete", "/create",
    "/saveUser", "/updateUser", "/deleteUser",
)

RPC_SEGMENT_PREFIX_RE = re.compile(
    r"^(?:add|create|insert|save|update|modify|edit|delete|remove|del|"
    r"get|fetch|query|list|find|bind|unbind)(?:[A-Z0-9_-].*|$)"
)
RPC_SEGMENT_INFIX_RE = re.compile(r"^[a-z]+(?:Bind|Unbind)[A-Z][A-Za-z0-9_]*$")
VO_IMPORT_RE = re.compile(r"^\s*import\s+[\w.]+\.Vo\.(?:[\w.]+\.)?([A-Z]\w*)\s*;", re.MULTILINE)
MAPPING_PATH_RE = re.compile(
    r"@(?:GetMapping|PostMapping|PutMapping|DeleteMapping|PatchMapping|RequestMapping)"
    r"\s*\(\s*(?:(?:value|path)\s*=\s*)?[\"']([^\"']+)[\"']"
)


def _read_java_content(path: Path) -> str:
    """讀取失敗不可產出部分白名單；僅記錄安全診斷以免例外內文洩密。"""
    try:
        return path.read_text(encoding="utf-8", errors="strict")
    except (OSError, UnicodeError) as exc:
        logging.warning("公開 API 模型掃描讀取失敗：%s (%s)", path, type(exc).__name__)
        raise RuntimeError("公開 API 模型掃描未完成：必要檔案無法讀取。") from exc


def is_internal_controller(path_str: str, content: str = "") -> bool:
    """判斷是否為微服務間內部 Feign Controller。"""
    normalized = path_str.replace("\\", "/").lower()
    if any(keyword in normalized for keyword in ("/inner", "/internal", "internalcontroller")):
        return True
    if content and re.search(
        r'@RequestMapping\s*\(\s*(?:(?:value|path)\s*=\s*)?["\'][^"\']*/inner', content
    ):
        return True
    return False


def scan_class_paths(repo_root: Path) -> dict[str, Path]:
    """掃描專案內所有 Java 類別路徑映射。"""
    mapping: dict[str, Path] = {}
    for java_path in repo_root.glob("**/src/main/java/**/*.java"):
        class_name = java_path.stem
        mapping[class_name] = java_path
    return mapping


def find_public_controllers(repo_root: Path) -> list[tuple[Path, str]]:
    """尋找所有對外公開 Controller 及其內容。"""
    controllers: list[tuple[Path, str]] = []
    for controller_path in repo_root.glob("**/src/main/java/**/Controller/**/*.java"):
        if is_internal_controller(str(controller_path)):
            continue
        content = _read_java_content(controller_path)
        annotation_code, complete = strip_comments_and_strings(content, preserve_literals=True)
        if complete and is_internal_controller(str(controller_path), annotation_code):
            continue
        controllers.append((controller_path, content))
    return controllers


def extract_seed_models(
    controllers: list[tuple[Path, str]],
    class_to_path: dict[str, Path]
) -> set[str]:
    """自公開 Controller 端點提取直接引用的輸入與輸出種子模型。"""
    seed_models: set[str] = set()
    for _, content in controllers:
        stripped, complete = strip_comments_and_strings(content)
        if complete:
            content = stripped
        lines = content.splitlines()
        for i, line in enumerate(lines):
            trimmed = line.strip()
            if any(ann in trimmed for ann in ENDPOINT_ANNOTATIONS):
                window_lines: list[str] = []
                paren_depth = 0
                for line_idx in range(i, min(i + 12, len(lines))):
                    current_line = lines[line_idx].strip()
                    window_lines.append(current_line)
                    paren_depth += current_line.count("(") - current_line.count(")")
                    if paren_depth == 0 and ("{" in current_line or ";" in current_line):
                        break
                method_text = " ".join(window_lines)
                tokens = re.findall(r"\b[A-Z][A-Za-z0-9_]+\b", method_text)
                for token in tokens:
                    if token in class_to_path and token not in BUILTIN_FRAMEWORK_TYPES:
                        token_path = str(class_to_path[token]).replace("\\", "/")
                        if any(keyword in token_path for keyword in MODEL_DIR_KEYWORDS):
                            seed_models.add(token)
    return seed_models


def expand_nested_models(
    seed_models: set[str],
    class_to_path: dict[str, Path]
) -> set[str]:
    """遞迴展開種子模型引用的所有自訂巢狀欄位物件。"""
    public_models: set[str] = set(seed_models)
    queue: list[str] = list(seed_models)

    while queue:
        current_name = queue.pop(0)
        model_path = class_to_path.get(current_name)
        if not model_path or not model_path.exists():
            continue
        code = _read_java_content(model_path)
        stripped, complete = strip_comments_and_strings(code)
        if complete:
            code = stripped
        tokens = re.findall(r"\b[A-Z][A-Za-z0-9_]+\b", code)
        for token in tokens:
            if token in class_to_path and token not in BUILTIN_FRAMEWORK_TYPES:
                if token not in public_models:
                    token_path = str(class_to_path[token]).replace("\\", "/")
                    if any(keyword in token_path for keyword in MODEL_DIR_KEYWORDS):
                        public_models.add(token)
                        queue.append(token)
    return public_models


def get_public_api_model_set(repo_root: Path | None = None) -> set[str]:
    """取得對外暴露於公開 Controller 之 API 契約模型白名單集合（含巢狀欄位遞迴解析）。"""
    global _PUBLIC_API_MODELS_CACHE
    if repo_root is None:
        repo_root = Path(__file__).resolve().parent.parent.parent
    repo_root = repo_root.resolve()
    if _PUBLIC_API_MODELS_CACHE is None:
        _PUBLIC_API_MODELS_CACHE = {}
    if repo_root in _PUBLIC_API_MODELS_CACHE:
        return set(_PUBLIC_API_MODELS_CACHE[repo_root])

    class_to_path = scan_class_paths(repo_root)
    controllers = find_public_controllers(repo_root)
    seed_models = extract_seed_models(controllers, class_to_path)
    _PUBLIC_API_MODELS_CACHE[repo_root] = expand_nested_models(seed_models, class_to_path)
    return set(_PUBLIC_API_MODELS_CACHE[repo_root])


def detect_rpc_route_segment(route_path: str) -> str | None:
    """檢測路由字串是否包含非資源導向之 RPC 動詞區段。"""
    for banned_verb in BANNED_ROUTE_VERBS:
        if route_path == banned_verb or route_path.startswith(f"{banned_verb}/"):
            return banned_verb
    for segment in route_path.split("/"):
        if not segment or segment.startswith("{"):
            continue
        if RPC_SEGMENT_PREFIX_RE.match(segment) or RPC_SEGMENT_INFIX_RE.match(segment):
            return f"/{segment}"
    return None


def _extract_api_body_parameter_type(snippet: str) -> str:
    """自 @ApiBody 起始片段提取對應參數之 Java 型別宣告。"""
    marker_idx = snippet.find("@ApiBody")
    if marker_idx < 0:
        return ""
    cursor = marker_idx + len("@ApiBody")
    while cursor < len(snippet) and snippet[cursor].isspace():
        cursor += 1
    if cursor < len(snippet) and snippet[cursor] == "(":
        depth = 0
        in_quote: str | None = None
        while cursor < len(snippet):
            char = snippet[cursor]
            if in_quote:
                if char == "\\" and cursor + 1 < len(snippet):
                    cursor += 2
                    continue
                if char == in_quote:
                    in_quote = None
            elif char in ('"', "'"):
                in_quote = char
            elif char == "(":
                depth += 1
            elif char == ")":
                depth -= 1
                if depth == 0:
                    cursor += 1
                    break
            cursor += 1
    remainder = snippet[cursor:].strip()
    while remainder.startswith("@"):
        remainder = re.sub(r"^@\w+(?:\s*\([^)]*\))?\s*", "", remainder)
    param_match = re.match(r"([A-Za-z0-9_<>,.?\[\] ]+?)\s+[a-z_][A-Za-z0-9_]*\b", remainder)
    return param_match.group(1).strip() if param_match else ""


def check_inbound_vo_and_rpc_routes(
    path: str,
    content: str,
    lines: list[str],
    changed_lines: set[int] | None = None,
) -> list[dict[str, Any]]:
    """檢查公開 Controller 是否違規以 @ApiBody 接收輸出 Vo 或宣告 RPC 動詞路由。"""
    normalized_path = path.replace("\\", "/")
    if "src/test/java/" in normalized_path or is_internal_controller(path, content):
        return []

    findings: list[dict[str, Any]] = []
    vo_imports = set(VO_IMPORT_RE.findall(content))

    for line_num, raw_line in enumerate(lines, start=1):
        clean_line = raw_line.lstrip("+- ").strip()
        if clean_line.startswith(("//", "*", "/*")):
            continue

        if changed_lines is None or line_num in changed_lines:
            route_match = MAPPING_PATH_RE.search(clean_line)
            if route_match:
                route_path = route_match.group(1)
                bad_segment = detect_rpc_route_segment(route_path)
                if bad_segment:
                    findings.append(make_finding(
                        path, line_num, "HIGH", "COMPLIANCE",
                        RULE_RESTFUL_ENDPOINT_NAMING,
                        f"Controller 端點路由包含非標準 RPC 動詞 '{bad_segment}': {route_path}",
                        raw_line.strip(),
                        "違反《開發規範.md》§3.3 RESTful 路由命名標準，混亂的 RPC 動詞降低 API 一致性",
                        "改為資源導向名詞路徑搭配標準 HTTP 動詞（GET/POST/PUT/DELETE）",
                    ))

        if "@ApiBody" in clean_line:
            window_indices = range(line_num, min(line_num + 4, len(lines) + 1))
            if changed_lines is not None and not any(
                idx in changed_lines for idx in window_indices
            ):
                continue
            window_text = " ".join(
                lines[idx - 1].lstrip("+- ").strip() for idx in window_indices
            )
            param_type = _extract_api_body_parameter_type(window_text)
            for token in re.findall(r"\b[A-Z][A-Za-z0-9_]*\b", param_type):
                if token in BUILTIN_FRAMEWORK_TYPES:
                    continue
                if token.endswith(("Vo", "VO")) or token in vo_imports:
                    findings.append(make_finding(
                        path, line_num, "HIGH", "COMPLIANCE",
                        RULE_OPENAPI_DTO_CONTRACT,
                        f"Controller @ApiBody 嚴禁接收輸出模型 '{token}'，請改用專屬 Request/Query DTO",
                        raw_line.strip(),
                        "違反讀寫模型分離原則，共用輸出 VO 易導致客戶端偽造欄位且掩蓋真實必填條件",
                        "於 Dto/Request 或 Dto/Query 建立專屬輸入契約模型並標註 @ApiDto/@ApiField",
                    ))
                    break

    return findings
