from typing import Any

from redaction import STATIC_SECRET_REGEXES

# 規則名稱與真源常數（對齊《開發規範.md》）
RULE_MICROSERVICE_ISOLATION = "開發規範 §1.1 微服務資料庫與實體隔離規範"
RULE_IAM_UNIDIRECTIONAL = "開發規範 §1.1 IAM 單向依賴原則"
RULE_PROHIBIT_SELF_FEIGN = "開發規範 §1.2 禁止同服務自我 Feign 呼叫規範"
RULE_CONTROLLER_DATA_ISOLATION = "開發規範 §1.3 Controller 與資料層隔離規範"
RULE_CONTROLLER_DEPENDENCY = "開發規範 §1.3 Controller 依賴規範"
RULE_ENTITY_USAGE = "開發規範 §1.3 Entity 使用規範"
RULE_SERVICE_ENTITY_MANAGER = "開發規範 §1.3 Service 禁止操作 EntityManager"
RULE_DEPENDENCY_INJECTION = "開發規範 §1.4 依賴注入規範"
RULE_CONSTRUCTOR_INJECTION = "開發規範 §1.4/§5.7 依賴注入與建構子規範"
RULE_PERMISSION_DICTIONARY = "開發規範 §2 權限字典與禁用字串規範"
RULE_SECRET_PROTECTION = "開發規範 §2 敏感資訊與金鑰保護規範"
RULE_CI_TRUST_BOUNDARY = "開發規範 §2 CI 信任邊界防護"
RULE_CI_EXPRESSION_INJECTION = "開發規範 §2 CI 腳本表達式注入防護"
RULE_CI_ACTION_PINNING = "開發規範 §2 CI Action 版本鎖定規範"
RULE_CI_LEAST_PRIVILEGE = "開發規範 §2 CI 最小權限原則"
RULE_OPENAPI_ANNOTATION = "開發規範 §3 OpenAPI 標註規範"
RULE_PYTHON_NO_NOQA = "開發規範 §4.1 集中規則管理（禁止 # noqa 行內抑制註解）"
RULE_PYTHON_IMPORT_TOP = "開發規範 §4.1 Import 置頂規範"
RULE_PYTHON_SINGLE_LETTER = "開發規範 §4.2 禁止單字母變數規範"
RULE_PYTHON_LINE_LENGTH = "開發規範 §4.2 程式碼格式與行長規範"
RULE_PYTHON_MODULE_LOC = "開發規範 §4.3 單一職責與單檔行數限制"
RULE_PYTHON_TYPE_HINTS = "開發規範 §4.3 型別標註規範"
RULE_PYTHON_SPECIFIC_EXCEPTION = "開發規範 §4.4 具體例外處理規範"
RULE_PYTHON_ERROR_HANDLING = "開發規範 §4.4 錯誤處理與安全規範"
RULE_PROHIBIT_FQN = "開發規範 §5.12 禁寫完全限定名稱規範"
RULE_DEAD_CODE_REPOSITORY = "開發規範 §5.8 程式碼精簡與死代碼防護（YAGNI 原則）"
RULE_DERIVED_DELETE_TRANSACTIONAL = "開發規範 §1.3/§5 資料存取衍生刪除交易邊界規範"
RULE_WEAK_TYPED_COLLECTION = "開發規範 §1.3/§5.3 契約型別安全性（禁止弱型別 Map 回傳）"
RULE_UNIMPLEMENTED_METHOD_STUB = "開發規範 §6.4/§5.3 未實作存根守門門禁（禁止未實作例外或虛假殘留）"
RULE_FORBIDDEN_GETALL_ENDPOINT = "開發規範 §6.1 根除無界端點原則（嚴禁對外暴露無分頁 getAll 端點）"
RULE_MISSING_DUAL_RAIL_RETRIEVAL = "開發規範 §6.2 雙軌實體獲取標準（必須同時提供 /search 與 /stream 端點）"
RULE_OPENAPI_DTO_CONTRACT = "開發規範 §3.2 輸入參數與 DTO 契約規範"
RULE_RESTFUL_ENDPOINT_NAMING = "開發規範 §3.3 RESTful 路由命名慣例"
RULE_PROHIBIT_CROSS_BEAN_LAZY = "開發規範 §1.4/§5.10 全面嚴禁 @Lazy 遮蔽環形依賴與自我代理注入規範"
RULE_SELF_INVOCATION_BYPASS = (
    "開發規範 §1.4/§5.10 禁止同類別切面自調用繞過代理規範（請改用 TransactionExecutor / CacheExecutor）"
)
RULE_CIRCULAR_DEPENDENCY = "開發規範 §5.10 有向無環依賴圖（嚴禁環形依賴 DAG）規範"
RULE_SPRING_CIRCULAR_REF_CONFIG = "開發規範 §1.4/§5.10 嚴禁開啟 allow-circular-references 規範"
RULE_JPA_CHILD_CASCADE = "開發規範 §5.10.1 JPA 實體單向級聯規範（禁止 @ManyToOne 反向 Cascade REMOVE/ALL）"
RULE_EXTERNAL_HTTP_TIMEOUT = "開發規範 §9.3 外部 HTTP 客戶端與跨服務呼叫逾時預算規範"
RULE_UNBOUNDED_SERVICE_QUERY = (
    "開發規範 §3.3/§5 禁止 Service 層無界全表查詢、findAll().size() 與記憶體截取規範"
)

PENDING_DUAL_RAIL_MIGRATION = frozenset()

NON_AGGREGATE_CONTROLLER_REASONS: dict[str, str] = {
    "AuthController": "登入／註冊／權杖刷新認證命令入口，非持久化聚合根清單。",
    "GatewayFallbackController": "Gateway 斷路器降級回應入口，無資料表查詢。",
    "OpenApiAggregatorController": "OpenAPI 文件聚合端點，僅彙整固定微服務規格清單。",
    "CacheStatsController": "記憶體快取指標快照端點，固定鍵集觀測，非資料庫無界表。",
    "LineWebhookController": "LINE 平台 Webhook 事件接收器，非資源查詢端點。",
    "UserInternalController": "內部微服務單筆使用者存在性／信箱查詢端點。",
    "PermissionInternalController": "內部微服務單一使用者權限驗證與權限碼查詢端點。",
    "AiInternalController": "內部微服務批次職缺 AI 分析命令端點。",
    "OperationalIncidentInternalController": (
        "內部微服務維運失敗事件寫入回報端點（清單由 OperationalIncidentController 提供）。"
    ),
    "SttController": "語音轉文字推論命令端點，無持久化清單查詢。",
    "LearnController": "語言學習音訊辨識命令端點，無持久化清單查詢。",
    "AiStreamController": "AI 對話即時 SSE 推論串流端點，非聚合根清單。",
    "AiController": "同步推論命令門面，未提供持久化聚合根清單；新增清單能力時須重新檢視。",
    "VoiceUploadController": "語音上傳與單筆翻譯命令／單筆查詢端點。",
    "TtsRefAudioController": "參考聲紋上傳命令端點，無清單查詢。",
    "UserJobBindingController": "個人職缺單筆綁定／解綁關聯命令端點（清單由 UserJobLinkController 提供）。",
    "UserBindingController": "使用者技能關聯重綁命令與單一使用者綁定檢視端點。",
    "ProjectManagementController": "專案技能單筆綁定命令端點（清單由 ProjectController 提供）。",
    "ProjectAdminController": "管理端關聯覆蓋重綁命令與單一專案成員技能檢視端點。",
    "PersonalSkillController": "個人技能命令與本人有限技能綁定端點（全域清單由 SkillController 提供）。",
    "PersonalProjectController": "個人專案命令與本人專案端點（全域清單由 ProjectController 提供）。",
    "SkillLevelController": "附屬於單一 Skill 聚合根下之有限等級定義子資源端點。",
}
NON_AGGREGATE_CONTROLLERS = frozenset(NON_AGGREGATE_CONTROLLER_REASONS)

BOUNDED_DICTIONARY_FINDALL_REASONS: dict[str, str] = {
    "RoleService.java": "系統角色字典快取載入（有限管理角色集，寫入時主動失效快取）。",
    "FunctionQueryService.java": "三層權限功能節點樹字典快取載入（固定系統功能樹）。",
    "FunctionHierarchyService.java": "三層權限功能節點樹重排後回傳完整功能樹字典。",
    "AlertCheckLimitService.java": "水情欄位告警門檻字典快取載入（固定業務欄位門檻集）。",
}

ALLOWED_STUB_PATHS: dict[str, dict[str, str]] = {
    (
        "backend-competency-service/src/main/java/"
        "com/example/BackendArchitectureLab/Service/Impl/ExternalSyncServiceImpl.java"
    ): {
        "reason": "尚未選定外部職能同步接收端契約，預設 external-sync.enabled=false 停用，避免無契約假造外部 POST。",
        "review_when": "正式選定外部同步平台與 API 契約並啟用 external-sync.enabled=true 時移除此例外。",
    },
}
ALLOWED_STUBS = frozenset(ALLOWED_STUB_PATHS)

JPA_BUILTIN_METHODS = frozenset({
    "save", "saveAll", "saveAndFlush", "findById", "existsById",
    "findAll", "findAllById", "count", "deleteById", "delete",
    "deleteAllById", "deleteAll", "deleteAllInBatch", "deleteInBatch",
    "flush", "getOne", "getById", "getReferenceById", "hashCode", "equals", "toString",
})

BANNED_PERMISSIONS = (
    "PersonalEdit",
    "EditAll",
    "SkillManagement",
    "RolePermission",
    "AquarkDataAvg",
    "LimitSetting",
    "ViewPersonal",
    "DeleteAll",
    "SkillView",
    "UserManagement",
)

SECRET_REGEXES = STATIC_SECRET_REGEXES

SERVICE_MODULES = (
    "backend-iam-service",
    "backend-competency-service",
    "backend-job-service",
    "backend-alert-service",
    "backend-external-api-service",
    "backend-gateway",
)

FOREIGN_ENTITIES = {
    "backend-iam-service": (
        "SkillEntity", "ProjectEntity", "JobPostingEntity", "JobApplicationEntity",
        "CompetencyEntity", "CompensationOutbox", "AlertRuleEntity", "AlarmHistoryEntity",
        "ExternalApiConfigEntity", "BotConfigEntity", "SkillRepository", "ProjectRepository",
        "CompetencyRepository", "JobPostingRepository", "AlertRuleRepository",
        "AlarmHistoryRepository",
    ),
    "backend-competency-service": (
        "UserEntity", "RoleEntity", "PermissionEntity", "GroupEntity", "SystemUserEntity",
        "JobPostingEntity", "JobApplicationEntity", "AlertRuleEntity", "AlarmHistoryEntity",
        "ExternalApiConfigEntity", "BotConfigEntity", "UserRepository", "RoleRepository",
        "PermissionRepository", "JobPostingRepository", "AlertRuleRepository",
    ),
    "backend-job-service": (
        "UserEntity", "RoleEntity", "PermissionEntity", "GroupEntity", "SystemUserEntity",
        "SkillEntity", "ProjectEntity", "CompensationOutbox", "AlertRuleEntity",
        "AlarmHistoryEntity", "ExternalApiConfigEntity", "UserRepository", "SkillRepository",
        "ProjectRepository", "AlertRuleRepository",
    ),
    "backend-alert-service": (
        "UserEntity", "RoleEntity", "PermissionEntity", "GroupEntity", "SkillEntity",
        "ProjectEntity", "JobPostingEntity", "CompensationOutbox", "ExternalApiConfigEntity",
        "UserRepository", "SkillRepository", "JobPostingRepository",
    ),
    "backend-external-api-service": (
        "UserEntity", "RoleEntity", "PermissionEntity", "GroupEntity", "SkillEntity",
        "ProjectEntity", "JobPostingEntity", "CompensationOutbox", "AlertRuleEntity",
        "UserRepository", "SkillRepository", "ProjectRepository",
    ),
    "backend-gateway": (
        "Entity", "Repository",
    ),
}


def make_finding(
    path: str,
    line: int,
    severity: str,
    category: str,
    rule: str,
    problem: str,
    evidence: str,
    risk: str,
    recommendation: str,
) -> dict[str, Any]:
    return {
        "location": f"{path}:{line}",
        "severity": severity,
        "confidence": "HIGH",
        "category": category,
        "rule": rule,
        "problem": problem,
        "evidence": evidence[:100],
        "risk": risk,
        "recommendation": recommendation,
    }
