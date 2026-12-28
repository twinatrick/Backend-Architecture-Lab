import re

NON_AGGREGATE_CONTROLLER_CLASSIFICATIONS: dict[str, dict[str, str | None]] = {
    "AuthController": {
        "role": "command_only",
        "resource": "AuthenticationSession",
        "list_owner_controller": None,
        "reason": "登入、註冊與權杖刷新認證命令入口，非持久化聚合根清單。",
    },
    "GatewayFallbackController": {
        "role": "command_only",
        "resource": "CircuitBreakerFallback",
        "list_owner_controller": None,
        "reason": "Gateway 斷路器降級回應入口，無資料表查詢。",
    },
    "OpenApiAggregatorController": {
        "role": "bounded_subresource",
        "resource": "OpenApiServiceCatalog",
        "list_owner_controller": None,
        "reason": "OpenAPI 文件聚合端點，僅彙整固定微服務規格清單。",
    },
    "CacheStatsController": {
        "role": "bounded_subresource",
        "resource": "NearCacheMetricsSnapshot",
        "list_owner_controller": None,
        "reason": "記憶體快取指標快照端點，固定鍵集觀測，非資料庫無界表。",
    },
    "LineWebhookController": {
        "role": "command_only",
        "resource": "LineWebhookCallback",
        "list_owner_controller": None,
        "reason": "LINE 平台 Webhook 事件接收器，非資源查詢端點。",
    },
    "UserInternalController": {
        "role": "internal_dictionary",
        "resource": "User",
        "list_owner_controller": "UserController",
        "reason": "內部微服務使用者存在性與信箱查驗端點（公開雙軌由 UserController 提供）。",
    },
    "PermissionInternalController": {
        "role": "internal_dictionary",
        "resource": "Function",
        "list_owner_controller": "FunctionController",
        "reason": "內部微服務權限驗證與權限碼查詢端點（公開雙軌由 FunctionController 提供）。",
    },
    "AiInternalController": {
        "role": "internal_command",
        "resource": "JobPostingAiAnalysis",
        "list_owner_controller": None,
        "reason": "內部微服務單次／有界批次職缺 AI 分析推論命令端點，無持久化清單查詢。",
    },
    "OperationalIncidentInternalController": {
        "role": "internal_command",
        "resource": "OperationalIncident",
        "list_owner_controller": "OperationalIncidentController",
        "reason": "內部維運失敗事件回報端點（公開雙軌由 OperationalIncidentController 提供）。",
    },
    "SttController": {
        "role": "command_only",
        "resource": "SpeechToTextInference",
        "list_owner_controller": None,
        "reason": "語音轉文字推論命令端點，無持久化清單查詢。",
    },
    "LearnController": {
        "role": "command_only",
        "resource": "LanguageLearningEvaluation",
        "list_owner_controller": None,
        "reason": "語言學習音訊辨識命令端點，無持久化清單查詢。",
    },
    "AiStreamController": {
        "role": "command_only",
        "resource": "AiChatStreamInference",
        "list_owner_controller": None,
        "reason": "AI 對話即時 SSE 推論串流端點，非聚合根清單。",
    },
    "AiController": {
        "role": "command_only",
        "resource": "AiSynchronousInference",
        "list_owner_controller": None,
        "reason": "同步推論命令門面，未提供持久化聚合根清單；新增清單能力時須重新檢視。",
    },
    "VoiceUploadController": {
        "role": "command_only",
        "resource": "UserVoiceUpload",
        "list_owner_controller": None,
        "reason": "語音上傳與單筆翻譯命令／單筆按 ID 查詢端點，不對外提供集合清單。",
    },
    "TtsRefAudioController": {
        "role": "command_only",
        "resource": "VoiceSampleProfile",
        "list_owner_controller": None,
        "reason": "參考聲紋上傳命令端點，無清單查詢。",
    },
    "UserJobBindingController": {
        "role": "bounded_user_scope",
        "resource": "UserJobLink",
        "list_owner_controller": "UserJobLinkController",
        "reason": "本人職缺綁定命令與本人有界查詢（全域雙軌由 UserJobLinkController 提供）。",
    },
    "UserBindingController": {
        "role": "bounded_user_scope",
        "resource": "UserCompetencyBinding",
        "list_owner_controller": "ProjectController",
        "reason": "使用者技能／專案關聯重綁命令與單一使用者有界綁定檢視端點。",
    },
    "ProjectManagementController": {
        "role": "command_only",
        "resource": "Project",
        "list_owner_controller": "ProjectController",
        "reason": "專案技能單筆綁定／解綁命令端點（全域雙軌清單由 ProjectController 提供）。",
    },
    "ProjectAdminController": {
        "role": "bounded_subresource",
        "resource": "Project",
        "list_owner_controller": "ProjectController",
        "reason": "管理端重綁命令與單一專案成員技能子集（全域雙軌由 ProjectController 提供）。",
    },
    "PersonalSkillController": {
        "role": "bounded_user_scope",
        "resource": "Skill",
        "list_owner_controller": "SkillController",
        "reason": "本人技能命令與本人有限綁定端點（全域雙軌清單由 SkillController 提供）。",
    },
    "PersonalProjectController": {
        "role": "bounded_user_scope",
        "resource": "Project",
        "list_owner_controller": "ProjectController",
        "reason": "本人專案命令與本人有限專案端點（全域雙軌清單由 ProjectController 提供）。",
    },
    "SkillLevelController": {
        "role": "bounded_subresource",
        "resource": "SkillLevel",
        "list_owner_controller": "SkillController",
        "reason": "附屬於單一指定 Skill 聚合根下之有限等級定義子資源端點。",
    },
}

VALID_NON_AGGREGATE_ROLES = frozenset(
    {
        "command_only",
        "internal_command",
        "internal_dictionary",
        "bounded_user_scope",
        "bounded_subresource",
    }
)
COLLECTION_EXEMPT_ROLES = frozenset({"internal_dictionary", "bounded_user_scope"})
CLASS_DECL_PATTERN = re.compile(r"\bpublic\s+(?:abstract\s+)?class\s+(\w+Controller)\b")
PUBLIC_METHOD_HEAD_PATTERN = re.compile(r"^[ \t]*public\s+([^\n(;]+?)\s+(\w+)\s*\(", re.MULTILINE)


def is_valid_non_aggregate_classification(entry: dict[str, str | None] | None) -> bool:
    """驗證非聚合根 Controller 結構化分類證據是否齊備且角色合法。"""
    if not isinstance(entry, dict):
        return False
    role = entry.get("role")
    resource = entry.get("resource")
    reason = entry.get("reason")
    owner = entry.get("list_owner_controller")
    if role not in VALID_NON_AGGREGATE_ROLES:
        return False
    if not isinstance(resource, str) or not resource.strip():
        return False
    if not isinstance(reason, str) or not reason.strip():
        return False
    return owner is None or (isinstance(owner, str) and owner.endswith("Controller"))


def extract_controller_class(content: str) -> str | None:
    """提取宣告 Controller 之類別名稱（若為 RestController 或 Controller）。"""
    if "@RestController" not in content and "@Controller" not in content:
        return None
    match_obj = CLASS_DECL_PATTERN.search(content)
    return match_obj.group(1) if match_obj else None


def _extract_balanced_params(content: str, open_paren_idx: int) -> tuple[str, int] | None:
    depth = 0
    for idx in range(open_paren_idx, len(content)):
        char = content[idx]
        if char == "(":
            depth += 1
        elif char == ")":
            depth -= 1
            if depth == 0:
                return content[open_paren_idx + 1 : idx], idx
    return None


def _extract_method_annotations(lines: list[str], method_line_idx: int) -> str:
    collected: list[str] = []
    paren_balance = 0
    cursor = method_line_idx - 1
    while cursor >= 0:
        stripped = lines[cursor].strip()
        if not stripped:
            if paren_balance == 0 and collected:
                break
            cursor -= 1
            continue
        if stripped.startswith(("//", "/*", "*", "*/")):
            cursor -= 1
            continue
        paren_balance += stripped.count(")") - stripped.count("(")
        if stripped.startswith("@") or paren_balance > 0:
            collected.append(stripped)
            cursor -= 1
            continue
        break
    collected.reverse()
    return "\n".join(collected)


def iter_controller_endpoints(
    content: str,
    lines: list[str],
) -> list[tuple[int, str, str, str, str]]:
    """擷取 Controller 內所有公開端點方法之 (行號, 註解區塊, 回傳型別, 方法名, 參數區)。"""
    endpoints: list[tuple[int, str, str, str, str]] = []
    for match_obj in PUBLIC_METHOD_HEAD_PATTERN.finditer(content):
        return_type = match_obj.group(1).strip()
        method_name = match_obj.group(2).strip()
        if return_type == "class" or method_name.endswith("Controller"):
            continue
        open_paren = match_obj.end() - 1
        balanced = _extract_balanced_params(content, open_paren)
        if balanced is None:
            continue
        params_text, close_idx = balanced
        tail = content[close_idx + 1 : close_idx + 160].lstrip()
        if not tail.startswith("{") and not tail.startswith("throws"):
            continue
        line_num = content[: match_obj.start()].count("\n") + 1
        annotations_text = _extract_method_annotations(lines, line_num - 1)
        if not annotations_text:
            continue
        endpoints.append((line_num, annotations_text, return_type, method_name, params_text))
    return endpoints


NON_AGGREGATE_CONTROLLER_REASONS: dict[str, str] = {
    name: str(meta["reason"]) for name, meta in NON_AGGREGATE_CONTROLLER_CLASSIFICATIONS.items()
}
NON_AGGREGATE_CONTROLLERS = frozenset(NON_AGGREGATE_CONTROLLER_CLASSIFICATIONS)
