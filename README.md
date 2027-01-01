# Backend Architecture Validation Platform

> 個人後端架構設計、技術驗證與工程實踐平台

工程規範：[現行規範](開發規範.md)／[集中治理快照 (0.2.1 正式接軌)](docs/engineering-standards/README.md)。本專案鎖定集中規範 `0.2.1`（來源：[engineering-standards](https://github.com/twinatrick/engineering-standards)，提交 `d208c9275519a5fac2a96f1ae8035a0ee2254f05`）；差異、舊基準與回復方式見 [升版紀錄](docs/engineering-standards-upgrade-0.2.1.md)。

本專案並非單純的教學範例，而是作為後端架構設計、技術驗證與工程實踐的平台，持續驗證企業級分散式系統常見的設計模式、系統架構與開發流程。

專案以 **Java 21** 與 **Spring Boot 3.4.2** 為核心，搭配按需啟動之 **Python 3.11 FastAPI** 純內部 AI 側車，全面整合 Authentication、Authorization、Multi-Level Cache、Event-Driven Architecture (EDA)、Real-Time Notification、AI Integration、Transactional Outbox、SAGA 分散式事務補償、維運收件匣（Operational Incident Inbox）、Grafana k6 / JMeter 效能壓測與 CI/CD Automation 等企業級核心技術。

---

## 系統核心亮點 (Architecture Highlights)

- 🛡️ **安全與權限**：Spring Security + JWT 雙來源解析（Header + Cookie，內嵌 `userId` Claim 達成 0ms 本地解析）+ 宣告式動態三層 RBAC 權限模型（`@RequirePermission`）+ Caffeine 本機近端快取（Near-Cache，10 分鐘自適應延長）與 Fail-Closed 授權防雪崩機制 + IAM 防自我 Feign 死鎖本地校驗。
- 🚪 **網關與隔離**：Spring Cloud Gateway 統一入口 + 動態 OpenAPI 聚合器（`/v3/api-docs-merged`，有界 `WebClient` 逾時）+ 內部端點防護過濾器（阻擋外部直連 `/inner/`，不暴露 Python AI 側車裸路由）+ Resilience4j 四層故障域斷路隔離（一般業務 `10s`、側車同步對話 `70s`、雲端職缺分析 `180s`、側車語音 `310s`）+ **SSE 串流專用路由徹底隔離於一般短請求 CircuitBreaker 之外**（首回應與分塊閒置逾時分離，杜絕長串流誤殺）。
- 📝 **自研複合註解與 RESTful 紀律**：全面自研三大 Spring MVC 複合參數註解（`@ApiBody` 同步驅動 `@ApiField(required = true)` OpenAPI `required` 輸出與執行期遞迴非空／非空白校驗、`@ApiPath`、`@ApiQuery`）+ 全專案寫入端點 100% 採用專屬 Request DTO（靜態門禁禁止 `@ApiBody` 接收 `*Vo`）+ 全面淘汰歷史 RPC 動詞路由並改為資源導向端點。
- 🚀 **高效能實體檢索與細粒度快取**：
  - **實體檢索雙軌制**：`POST /search` 資料庫原生分頁（徹底拔除偽快取互斥鎖，以 `@BatchSize` 自動聚合批次載入消除 N+1）+ `GET /stream` 輕量反應式分塊串流。
  - **全系統 11 大實體批次查詢 (`POST /batch-query`)**：傳入 `BatchIdsRequest`（上限 100 筆防禦）單次獲取多筆實體，回應雙視角 `BatchResultVo`（清單 + 外鍵字典 + 遺失清單）。
  - **細粒度多鍵快取旁路模式 (Granular Multi-Key Cache-Aside with `BatchCacheHelper`)**：複用單筆 `GET /{id}` 快取 Key 逐筆命中，未命中者單次 SQL `WHERE id IN (...)` 批量補查並回填單筆快取，消除快取組合膨脹與前端 N+1 查詢。
- 🗄️ **資料庫遷移與併發控制**：全面導入 **Liquibase 5 DB 宣告式遷移治理**（Baseline + 增量 YAML 鏈，強制可回滾宣告，`ddl-auto: validate`）+ 核心聚合根（`User`, `BotConfig`, `Project` 等）**JPA `@Version` 樂觀鎖併發控制**（防範覆蓋遺失 Lost Update）+ 全域 `CommonSecurityAuditorAware` 自動注入不可變 UUID 審計識別碼。
- ⚡ **快取防穿透**：六層快取防禦機制（Null Marker + Redisson 布隆過濾器 + 本機公平信號量 + 請求合併 Request Collapsing + Redisson 分散式互斥鎖 + 隨機 Jitter 抖動），涵蓋 19 個 Cache Names。
- 🔄 **分散式事務、補償與維運收件匣**：Durable Command + Transactional Outbox + Lease/Fencing Token + SAGA 補償機制（原子 CAS 領取、指數退避重試、死信佇列與自動還原閉環），並建立跨服務**維運收件匣（Operational Incident Inbox）**統一收斂死信與重試耗盡事件之去重聚合、確認知悉、人工結案與 Discord 節流通知（業務復原責任留在來源微服務）。
- 📬 **事件驅動架構**：Kafka 6 大主題（告警推播 `socketSend` 與死信 `socketSend.DLT`、分散式補償 `transaction-compensation` 與死信 `transaction-compensation.DLT`、快取統計 `cache-stats` 與死信 `cache-stats.DLT`），Producer 啟用 `acks=all` 與冪等發送。
- 📡 **即時通訊推播**：Spring WebSocket（`/ws/alarm` 水情告警、`/ws/incidents` 維運收件匣更新）搭配 Reactor Sink 單實例連線廣播（`socketSend` 採固定 consumer group `myGroup`，多實例部署時為競爭消費，非跨節點廣播）。
- 🤖 **AI 深度整合**：
  - **Python 側車 (`backend-ai-py`, 按需啟動內部服務)**：僅供 Java 受保護門面內部呼叫；通用 STT 支援 Faster-Whisper ↔ Sherpa-ONNX SenseVoice 有條件雙向單次備援（回傳 `engineUsed`、`degraded`；指定引擎端點則 fail-fast 不切換）、有界執行緒池槽位保護、PyAnnote 語者分離子進程逾時強制終止，以及雙引擎 TTS 與 Ollama 本地 LLM 串流。
  - **Java 整合中心**：提供受 JWT／RBAC 保護之同步與串流 AI 門面、個人餐點管理與 LINE Outbox 租約推播（附 `X-Line-Retry-Key` 冪等鍵）、LINE/Discord 對話短交易邊界，以及記憶體態配額對齊模型池 `AiModelPool`（尊重 `429 Retry-After` 冷卻、成功晉升與池層總 deadline 動態收緊單次逾時）。
- 📊 **可觀測性、鏈路追蹤與集中日誌**：全微服務標準整合 **Micrometer Tracing (W3C `traceparent` 分散式鏈路追蹤)** + **Grafana Loki 3.0 集中式日誌聚合** + **LogMaskingConverter 敏感資料脫敏保護** + **Prometheus (`/actuator/prometheus`) 指標監控** 與 **Grafana 統一可視化看板**。
- 🧪 **極致品質保證與韌性驗證**：
  - 本地 Pre-commit 確定性守門防線（`check_local.py` 強制 0 違規，含禁 Inbound VO、禁 RPC 動詞路由、禁無逾時外部 HTTP 客戶端與禁無界查詢門禁）。
  - Testcontainers + Toxiproxy 確定性混沌工程驗證（實測 Worker 租約過期搶佔、長 GC 陳舊 Fencing Token 拒絕、以及 Toxiproxy 切斷與恢復 PostgreSQL 連線三項場景）。
  - GitHub Actions / GitLab CI 多階段自動化管線（Java 嚴格要求單執行緒測試與 BUNDLE 覆蓋率 >= 80% + Python Ruff/Pytest + AI Code Review + SonarQube / Strix 安全掃描）。
  - Grafana k6 60 組情境基準壓測與 JMeter 腳本套件（單機 60 組實測 0% HTTP 請求錯誤，並如實揭露高併發下超出嚴格延遲 SLO 門檻之瓶頸分佈）。
  - 嚴格代碼規範：全面建構子注入（`@RequiredArgsConstructor` + `private final`）、Mapper 僅限 Service Impl、Controller 嚴禁出現 Entity、禁止完全限定名稱 (FQN)。
- 🚢 **雙軌部署架構**：提供「模式一：本機開發與單模組除錯軌道（`compose.yaml`）」與「模式二：一鍵全微服務叢集原型軌道（`docker/compose/prototype.yaml` 一鍵啟動 7 服務 + 中間件）」。

---

# 一、 微服務架構與系統拓撲 (Architecture & Topology)

本專案採用 **Database-per-Service** 架構，由 7 個可獨立運行的服務（6 個 Java 微服務 + 1 個 Python FastAPI 側車）與 1 個共用基礎模組組成：

```mermaid
graph TB
    Client["客戶端 Web / App / LINE / Discord"] -->|HTTP / REST| GW["API Gateway<br/>Port: 8000<br/>(Resilience4j 斷路降級 /fallback)"]
    Client -->|WebSocket| WS["AlarmWebSocketHandler<br/>Port: 8008"]

    subgraph "服務註冊中心"
        NC(("Nacos 註冊中心<br/>Port: 8848"))
    end

    subgraph "微服務群 (Spring Boot 3.4 / Java 21)"
        GW -->|/api/auth/**, /api/users/**| IAM["IAM Service<br/>Port: 8002"]
        GW -->|/api/skill/**, /api/project/**| COMP["Competency Service<br/>Port: 8004"]
        GW -->|/api/company/**, /api/job-posting/**| JOB["Job Service<br/>Port: 8006"]
        GW -->|/api/external/**, /api/stt/**| EXT["External API Service<br/>Port: 8007"]
        GW -->|/api/aquarkData/**, /api/cache-stats| ALT["Alert Service<br/>Port: 8008"]
    end

    subgraph "Python AI 側車 (FastAPI / Python 3.11)"
        AIPY["AI-PY Service<br/>Port: 5001"]
    end

    NC -.-> GW & IAM & COMP & JOB & EXT & ALT & AIPY

    %% 跨服務 Feign 調用
    COMP -->|Feign /users/inner| IAM
    JOB -->|Feign /users/inner| IAM
    EXT -->|Feign /users/inner| IAM
    ALT -->|Feign /role/inner/validate| IAM
    EXT -->|Feign OpenFeign| AIPY

    subgraph "基礎設施 (Docker Compose)"
        PG[("PostgreSQL 16<br/>5 個獨立 DB (Liquibase 遷移治理)")]
        RD[("Redis 7<br/>快取與布隆過濾器")]
        KF[("Kafka 集群<br/>Port: 9092")]
        MINIO[("MinIO S3<br/>Port: 9000/9001")]
        LOKI[("Grafana Loki 3.0<br/>Port: 3100")]
        GF[("Grafana 看板<br/>Port: 3000")]
    end

    IAM & COMP & JOB & EXT & ALT --> PG
    IAM & COMP & JOB & EXT & ALT --> RD
    IAM & COMP & JOB & EXT & ALT --> KF
    EXT & AIPY -.-> MINIO
    GW & IAM & COMP & JOB & EXT & ALT -->|Loki4j 非同步 HTTP 推送| LOKI
    LOKI -.->|LogQL / TraceID 關聯| GF
```

### 根目錄與輔助檔案配置

根目錄保留 Maven、主要 Docker Compose、工具設定與專案文件入口；其餘檔案依用途歸位：

| 位置 | 用途 |
|---|---|
| `docker/compose/` | 原型叢集、監控、SonarQube Compose |
| `docker/backend/Dockerfile` | Java 微服務共用建置檔；建置 context 保留專案根目錄 |
| `docker/postgres/init-dbs.sql` | PostgreSQL 首次啟動資料庫初始化 |
| `docker/prometheus/prometheus.yml` | Prometheus 抓取設定 |
| `config/quality/` | 團隊共用 Qodana 掃描設定 |
| `scripts/quality/` | 本機 SonarQube、Strix、Qodana 工具腳本 |
| `docs/` | 正式文件、ADR 與工程規範快照 |
| `.local/` | 本機交接、筆記、審查輸出、音訊、逐字稿與匯出資料；整個目錄不提交 |

以下輔助工具指令從專案根目錄執行。Compose 必須保留 `--project-directory .`，讓 `.env`、相對掛載路徑、專案名稱與既有資料卷命名維持原有基準：

```powershell
docker compose --project-directory . -f docker/compose/monitoring.yaml up -d
docker compose --project-directory . -f docker/compose/sonarqube.yaml up -d
./scripts/quality/run-sonar.ps1
```

兩個輔助 Compose 原本即共用專案名稱；此處不另外建立新專案或遷移資料卷。監控與主要部署的 Grafana 連接埠可能重疊，請擇一啟用或先調整設定。本機 Strix 腳本保留於 `scripts/quality/run-strix.ps1`，自動掃描 workflow 已移除；手動執行前須自行確認服務授權與費用。

不打算提交 Git 的新增檔案，預設優先放入 `.local/`，不要散落根目錄；正式原始碼與預計提交的文件仍放正式目錄。`.local/` 分為 `handover/`、`notes/`、`review/`、`audio/`、`transcripts/`、`exports/`，其他暫存內容放 `tmp/`。工具固定路徑與 CI 輸出契約不變；AI Review 仍可能在根目錄產生已忽略的 `review.md` 與 `ai-review.json`。

Ruff 快取由根目錄 `ruff.toml` 指向 `.local/cache/ruff/`；pytest 由根目錄 `pytest.ini` 指向 `.local/cache/pytest/`。保留這兩個工具的自動探索入口，避免每位成員及 CI 額外傳入快取參數。`CONTEXT.md` 保留根目錄供跨專案 skill 使用。

若不透過 Compose 而直接建置 Java 服務映像，從專案根目錄指定 Dockerfile，末尾的 `.` 不可改成 Dockerfile 所在資料夾：

```powershell
docker build -f docker/backend/Dockerfile --build-arg SERVICE_NAME=backend-gateway -t backend-gateway:local .
```

#### 團隊共用 Qodana 入口

共用設定為 [config/quality/qodana.yaml](config/quality/qodana.yaml)，不再依賴根目錄的預設檔名。請先依 [官方 CLI 說明](https://github.com/JetBrains/qodana-cli#installation)安裝 Qodana CLI，確認 `qodana --version` 可執行；目前設定使用 JVM Docker 分析器，因此也須啟動 Docker，並確認所選版本的授權與 `QODANA_TOKEN` 需求。Token 由執行環境或安全憑證機制提供，不寫入設定檔或腳本。

從專案根目錄執行：

```powershell
./scripts/quality/run-qodana.ps1
```

腳本會自動定位專案根目錄、指定共用設定，並將分析結果放入已忽略的 `.local/review/qodana/`；Qodana 的結束碼會原樣回傳。也可從其他工作目錄以腳本的完整路徑呼叫。這是手動掃描入口，不會自動執行掃描或加入 CI；是否上傳雲端仍依 Qodana 本身的認證與執行設定決定。

IDEA 使用方式（需啟用 Shell Script 執行設定支援）：

1. 開啟 **Run → Edit Configurations → 新增 Shell Script**，名稱設為 `Qodana－本專案`。
2. 使用 **Script text** 模式，命令填入 `powershell.exe -NoProfile -File "$PROJECT_DIR$/scripts/quality/run-qodana.ps1"`；若使用 PowerShell 7，可將 `powershell.exe` 換成 `pwsh`。
3. 工作目錄設為 `$PROJECT_DIR$`，並確認此執行環境的 PATH 能找到 Qodana CLI。
4. 如需另存執行設定，放在本機 `.run/`；此目錄不提交。團隊共用的是設定檔與腳本，不是個人的 `.idea/`、`.iml` 或 Token。

不使用 IDEA 的成員可直接呼叫共用腳本。若改用 Qodana 外掛原本的預設掃描按鈕，不能假設它會讀取搬移後的設定；必須確認其自訂路徑支援，否則仍使用上述共用入口。

### 微服務清單與職責劃分

| 微服務模組 | 基礎埠號 | 資料庫名稱 | 核心職責與技術要點 |
|---|:---:|:---:|---|
| **`backend-gateway`** | `8000` | - | 系統統一對外入口，負責動態路由轉發、路徑前綴剝除 (`StripPrefix=1`)、內部端點隔離 (`InnerEndpointBlockFilter` 攔截 `/inner/`)、跨域 CORS、OpenAPI 規格動態聚合 (`/v3/api-docs-merged`)、Resilience4j 斷路器與降級控制器 (`/fallback`) 與 WebFlux 鏈路追蹤自動上下文傳播。 |
| **`backend-iam-service`** | `8002` | `iam_service` (Liquibase) | 身分識別與存取管理。提供 JWT 簽發驗證、超級使用者初始化、動態權限字典維護、核心 `User` 聚合根 `@Version` 樂觀鎖，以及防止自我 Feign 調用的本地權限校驗器 (`LocalPermissionValidatorImpl`)。 |
| **`backend-competency-service`** | `8004` | `competency_service` (Liquibase) | 職能與專案管理。涵蓋技能庫、技能等級、專案綁定，以及包含 Transactional Outbox、租約鎖定、Fencing Token 與 SAGA 回滾在內的全套分散式事務補償引擎。 |
| **`backend-job-service`** | `8006` | `job_service` (Liquibase) | 企業與職缺媒合服務。提供企業資訊、職缺發布、個人職缺收藏，並整合 Jsoup/Selenium 爬蟲抓取與 AI 職缺結構化分析。 |
| **`backend-external-api-service`** | `8007` | `external_api_service` (Liquibase) | 外部整合、個人餐點與 AI 代理中心。提供個人餐點記錄與 LINE Outbox 租約通知（12 個 `Meal*` 實體、22 個 `/meals` 端點＋LINE Webhook）、受保護 AI 門面（`/ai/chat`, `/ai/tts`, `/ai/stream/chat`, `/stt/**`）、LINE/Discord 對話機器人、MinIO 私有媒體／語音儲存、`BotConfig` `@Version` 樂觀鎖、API 用量審計與失敗事件待報 Outbox。 |
| **`backend-alert-service`** | `8008` | `alert_service` (Liquibase) | 即時水情監控、維運收件匣與告警服務。提供常駐水情擷取與門檻比對、本地雙 DLT 原始毒訊息隔離（`socketSend.DLT`、`cache-stats.DLT`）、跨服務維運收件匣（`/incidents/**` 與 Discord 節流重試通知）、單實例 WebSocket 即時推播（`/ws/alarm`、`/ws/incidents`），以及跨服務快取指標聚合（`/cache-stats`）。 |
| **`backend-common`** | - | - | 基礎共用模組。提供 `BaseEntity` 審計實體、分級逾時 Feign Clients、JWT 安全過濾器、三層權限切面 (`PermissionCheck`)、`DefaultPermissionValidator` Caffeine 近端快取與 Fail-Closed 防雪崩機制、六層快取防穿透管理器、`LogMaskingConverter` 與 `OperationalDiagnosticSanitizer` 脫敏工具、領域例外階層（`ResourceNotFoundException`／`ResourceConflictException`）與全域例外處理。 |
| **`backend-ai-py`** | `5001` | - | Python FastAPI 純內部 AI 側車（按需啟動，不對外暴露於 Gateway）。提供有界併發執行緒池保護之 Faster-Whisper ↔ SenseVoice 有條件雙向單次備援 STT、PyAnnote 語者分離子進程逾時終止保護、GPT-SoVITS / Sherpa-ONNX TTS 與 Ollama 推論。 |

---

### 微服務內部通用分層架構 (Layered Architecture)

每個 Java 微服務嚴格遵守高內聚、低耦合的分層架構設計，確保領域邏輯與資料存取完全解耦：

```mermaid
graph TB
    Client["客戶端請求"] -->|HTTP REST| Filter["Security / JWT 過濾器"]
    Filter --> Controller["Controller 層<br/>僅接收/回傳 Vo，嚴禁出現 Entity"]

    subgraph "AOP 與切面保護"
        AOP["PermissionCheck 切面<br/>動態校驗三層權限"] -.-> Controller
    end

    subgraph "業務邏輯層 (Service)"
        Controller --> ServiceIntf["Service 介面<br/>定義業務契約"]
        ServiceIntf --> ServiceImpl["Service 實作層 (ServiceImpl)<br/>執行交易、快取註解與業務規則"]
        ServiceImpl --> Mapper["MapStruct Mapper<br/>Vo ↔ Entity 雙向安全轉換"]
    end

    subgraph "資料存取層 (Data Access)"
        ServiceImpl --> DataAccessIntf["DataAccess 介面"]
        DataAccessIntf --> DataAccessImpl["DataAccess 實作"]
        DataAccessImpl --> Repo["JPA Repository / Spring Data"]
    end

    subgraph "持久化與外部整合"
        Repo --> DB[("PostgreSQL")]
        ServiceImpl --> RedisCache[("Redis 防穿透快取")]
        ServiceImpl --> KafkaProducer["Kafka 事件發布"]
    end
```

---

# 二、 核心資料模型與 Entity 清冊 (Data Models & JPA Entities)

全專案遵循物件導向與審計規範，所有 JPA 實體均繼承自 `com.example.BackendArchitectureLab.Entity.BaseEntity`，預設具備：
- `id` (UUID 主鍵，自動生成)
- `created_by` / `created_time` (建立者與建立時間)
- `updated_by` / `updated_time` (更新者與更新時間)

### 完整 32 個 JPA Entity 清冊（另列共用 MappedSuperclass）

| 模組名稱 | 實體類別完整路徑 | 對應資料表 | 實體類型 | 業務用途與核心約束 |
|---|---|---|:---:|---|
| **common** | `com.example.BackendArchitectureLab.Entity.BaseEntity` | - | MappedSuperclass | 全系統基礎審計實體 (UUID + 審計欄位)。 |
| **iam-service** | `com.example.BackendArchitectureLab.Entity.User` | `user` | 主實體 | 系統使用者帳號 (@Version 樂觀鎖, `email` 唯一約束)。 |
| | `com.example.BackendArchitectureLab.Entity.Role` | `role` | 主實體 | 角色定義 (`name` 唯一約束)。 |
| | `com.example.BackendArchitectureLab.Entity.Function` | `function` | 主實體 | 階層式功能權限樹 (`parent` 支援樹狀結構)。 |
| | `com.example.BackendArchitectureLab.Entity.UserRole` | `user_role` | 關聯表 | 使用者與角色關聯 (`user_id, role_id` 複合唯一約束)。 |
| | `com.example.BackendArchitectureLab.Entity.RoleFunction` | `role_function` | 關聯表 | 角色與功能權限關聯 (`role_id, function_id` 複合唯一約束)。 |
| **competency-service** | `com.example.BackendArchitectureLab.Entity.Skill` | `skill` | 主實體 | 技能定義字典 (`name` 唯一約束)。 |
| | `com.example.BackendArchitectureLab.Entity.SkillLevel` | `skill_level` | 主實體 | 技能熟練度等級 (`skill_id, level_value` 複合唯一約束)。 |
| | `com.example.BackendArchitectureLab.Entity.Project` | `project` | 主實體 | 專案專案資訊。 |
| | `com.example.BackendArchitectureLab.Entity.UserSkill` | `user_skill` | 關聯表 | 使用者個人技能庫 (`user_id, skill_id` 複合唯一約束)。 |
| | `com.example.BackendArchitectureLab.Entity.ProjectSkill` | `project_skill` | 關聯表 | 專案所需技能清單 (`project_id, skill_id` 複合唯一約束)。 |
| | `com.example.BackendArchitectureLab.Entity.UserProject` | `user_project` | 關聯表 | 專案成員關聯 (`user_id, project_id` 複合唯一約束)。 |
| | `com.example.BackendArchitectureLab.Entity.UserProjectSkill` | `user_project_skill` | 關聯表 | 成員專案技能等級 (`user_id, project_id, skill_id` 複合唯一約束)。 |
| | `com.example.BackendArchitectureLab.Entity.CompensationOutboxEvent` | `compensation_outbox_event` | 事務表 | Transactional Outbox 事件發布佇列與重試狀態。 |
| | `com.example.BackendArchitectureLab.Entity.CompensationEventLog` | `compensation_event_log` | 事務表 | 消費端冪等去重日誌、CAS 狀態機與 Fencing Token。 |
| | `com.example.BackendArchitectureLab.Entity.CompensationRestoreLog` | `compensation_restore_log` | 審計表 | 專案成員技能資料回滾與還原稽核記錄。 |
| | `com.example.BackendArchitectureLab.Entity.ExternalSyncCommand` | `external_sync_command` | 事務表 | 外部系統同步命令持久化、租約控制與防重佇列。 |
| **job-service** | `com.example.BackendArchitectureLab.Entity.Company` | `company` | 主實體 | 企業公司基本資料。 |
| | `com.example.BackendArchitectureLab.Entity.CompanyWebsite` | `company_website` | 子實體 | 企業官方網站與徵才網址列表。 |
| | `com.example.BackendArchitectureLab.Entity.JobPosting` | `job_posting` | 主實體 | 職缺詳細資訊與 AI 結構化分析結果。 |
| | `com.example.BackendArchitectureLab.Entity.UserJobLink` | `user_job_link` | 關聯表 | 使用者職缺收藏與備註 (`user_id, job_posting_id` 複合唯一約束)。 |
| **external-api-service** | `com.example.BackendArchitectureLab.Entity.BotConfig` | `bot_config` | 主實體 | 平台機器人全域參數 (@Version 樂觀鎖, 每日用量預算與警報閥值)。 |
| | `com.example.BackendArchitectureLab.Entity.ApiUsageLog` | `api_usage_log` | 審計表 | 外部 API / LLM 呼叫紀錄與成本估算日誌。 |
| | `com.example.BackendArchitectureLab.Entity.VoiceDiary` | `voice_diary` | 主實體 | 語音日記轉譯文本、語言與音訊來源。 |
| | `com.example.BackendArchitectureLab.Entity.LineGfSession` | `line_gf_session` | 主實體 | LINE 女友對話狀態、Prompt 與歷史上下文 (`user_id` 唯一約束)。 |
| | `com.example.BackendArchitectureLab.Entity.LineGfMessage` | `line_gf_message` | 子實體 | 以 `session_id` 關聯 LINE 會話，逐筆保存角色、訊息內容與發話者。 |
| | `com.example.BackendArchitectureLab.Entity.DiscordGfSession` | `discord_gf_session` | 主實體 | Discord 女友對話狀態與頻道設定 (`channel_id, user_id` 唯一)。 |
| | `com.example.BackendArchitectureLab.Entity.DiscordGfMessage` | `discord_gf_message` | 子實體 | 以 `session_id` 關聯 Discord 會話，逐筆保存角色、訊息內容與發話者。 |
| | `com.example.BackendArchitectureLab.Entity.DiscordSubscription` | `discord_subscription` | 主實體 | Discord 頻道 Webhook 訂閱與推播設定。 |
| | `com.example.BackendArchitectureLab.Entity.UserVoiceUpload` | `user_voice_upload` | 主實體 | 使用者語音檔案上傳記錄與處理狀態。 |
| | `com.example.BackendArchitectureLab.Entity.VoiceTranslation` | `voice_translation` | 子實體 | 多語系語音轉譯與辨識結果明細。 |
| **alert-service** | `com.example.BackendArchitectureLab.Entity.AquarkData` | `aquark_data` | 主實體 | Aquark 感測器水情歷史時序監測資料。 |
| | `com.example.BackendArchitectureLab.Entity.AlertCheckLimit` | `alert_check_limit` | 主實體 | 水質指標告警上限與監控閥值設定 (`table_name, column_name` 唯一)。 |

---

### 全系統領域 ER 模型圖 (Entity-Relationship Diagrams)

#### 1. IAM 身分與權限領域 ER 模型
```mermaid
erDiagram
    USER ||--o{ USER_ROLE: "has"
    ROLE ||--o{ USER_ROLE: "assigned"
    ROLE ||--o{ ROLE_FUNCTION: "grants"
    FUNCTION ||--o{ ROLE_FUNCTION: "granted_to"

    USER {
        uuid id PK
        string email UK "唯一電子信箱"
        string password "BCrypt 雜湊"
        string name "使用者名稱"
        boolean disabled "帳號停用狀態"
        bigint version "樂觀鎖版本號"
    }

    ROLE {
        uuid id PK
        string name UK "角色名稱 (如 Admin, User)"
        string description "角色描述"
    }

    FUNCTION {
        uuid id PK
        string name "權限/功能識別碼"
        string parent "父節點識別碼 (階層樹)"
        integer type "功能類型 (選單/按鈕/API)"
    }

    USER_ROLE {
        uuid id PK
        uuid user_id FK "UK(user_id, role_id)"
        uuid role_id FK "UK(user_id, role_id)"
    }

    ROLE_FUNCTION {
        uuid id PK
        uuid role_id FK "UK(role_id, function_id)"
        uuid function_id FK "UK(role_id, function_id)"
    }
```

#### 2. Competency 職能、專案與 SAGA 補償事務領域 ER 模型
```mermaid
erDiagram
    SKILL ||--o{ SKILL_LEVEL: "has_levels"
    USER ||--o{ USER_SKILL: "owns"
    SKILL ||--o{ USER_SKILL: "learned"
    SKILL_LEVEL ||--o{ USER_SKILL: "at_level"

    PROJECT ||--o{ PROJECT_SKILL: "requires"
    PROJECT ||--o{ USER_PROJECT: "has_members"
    USER ||--o{ USER_PROJECT: "member_of"
    SKILL ||--o{ PROJECT_SKILL: "required"
    SKILL_LEVEL ||--o{ PROJECT_SKILL: "level"

    USER ||--o{ USER_PROJECT_SKILL: "exhibits"
    PROJECT ||--o{ USER_PROJECT_SKILL: "project_context"
    SKILL ||--o{ USER_PROJECT_SKILL: "used_skill"
    SKILL_LEVEL ||--o{ USER_PROJECT_SKILL: "level"

    SKILL {
        uuid id PK
        string name UK "技能名稱"
        string description "技能說明"
    }

    SKILL_LEVEL {
        uuid id PK
        uuid skill_id FK "UK(skill_id, level_value)"
        integer level_value "等級數值 (1-5)"
        string title "等級頭銜"
    }

    PROJECT {
        uuid id PK
        string name "專案名稱"
        string description "專案詳細描述"
        integer version "樂觀鎖版本號"
    }

    COMPENSATION_OUTBOX_EVENT {
        uuid id PK
        uuid event_id UK "事件唯一識別碼"
        string event_type "事件類型 (如 PROJECT_MEMBER_SKILLS_REBIND)"
        string payload "JSON 資料載荷"
        string status "狀態 (TRANSACTION_STARTED/COMMITTED/FAILED/COMPENSATED/DEAD)"
        integer attempt_count "發布重試次數"
        timestamp next_attempt_at "下次重試時間"
    }

    COMPENSATION_EVENT_LOG {
        uuid id PK
        uuid event_id UK "消費端唯一去重鍵"
        string status "消費狀態機"
        uuid owner_id "當前持鎖 Worker UUID"
        integer fencing_version "單調遞增代數 Token"
        timestamp lease_until "租約過期時間"
    }

    COMPENSATION_RESTORE_LOG {
        uuid id PK
        uuid event_id UK "還原去重鍵"
        string restore_state "還原結果狀態"
        uuid owner_id "最新接管持有者"
        integer fencing_version "Fencing Token"
        string last_error "最後錯誤原因"
    }

    EXTERNAL_SYNC_COMMAND {
        uuid id PK
        uuid command_id UK "外部命令識別碼"
        string status "命令狀態 (PENDING/PROCESSING/SENT/FAILED/DEAD)"
        string payload "外部同步資料與快照"
        integer fencing_version "CAS 代數"
        timestamp lease_until "租約鎖定到期時間"
    }
```

#### 3. Job 企業與職缺媒合領域 ER 模型
```mermaid
erDiagram
    COMPANY ||--o{ COMPANY_WEBSITE: "has_websites"
    COMPANY ||--o{ JOB_POSTING: "offers"
    USER ||--o{ USER_JOB_LINK: "bookmarks"
    JOB_POSTING ||--o{ USER_JOB_LINK: "saved_by"

    COMPANY {
        uuid id PK
        string name UK "公司名稱"
        string description "公司簡介"
        date last_scraped_at "最後爬蟲時間"
    }

    COMPANY_WEBSITE {
        uuid id PK
        uuid company_id FK "所屬公司 ID"
        string url "官方/徵才網址"
    }

    JOB_POSTING {
        uuid id PK
        uuid company_id FK "公司 ID"
        string title "職缺職稱"
        string url "職缺詳細網址"
        text requirements "職缺需求"
        text gemini_analysis "AI 結構化能力分析摘要"
    }

    USER_JOB_LINK {
        uuid id PK
        uuid user_id FK "UK(user_id, job_posting_id)"
        uuid job_posting_id FK "UK(user_id, job_posting_id)"
        text user_notes "個人求職備註"
    }
```

#### 4. External API 與 AI 代理領域 ER 模型
```mermaid
erDiagram
    USER_VOICE_UPLOAD ||--o{ VOICE_TRANSLATION: "translated_to"

    LINE_GF_SESSION ||--o{ LINE_GF_MESSAGE : "records"
    DISCORD_GF_SESSION ||--o{ DISCORD_GF_MESSAGE : "records"

    BOT_CONFIG {
        uuid id PK
        string platform "平台類型 (LINE/Discord)"
        string config_key UK "配置鍵名"
        string config_value "配置數值"
        decimal cost_limit_daily "每日成本上限 (USD)"
        bigint version "樂觀鎖版本號"
    }

    API_USAGE_LOG {
        uuid id PK
        string service "調用服務 (Gemini/Whisper/Ollama)"
        integer prompt_tokens "Prompt Token 數"
        integer completion_tokens "Completion Token 數"
        decimal estimated_cost "估算花費 (USD)"
    }

    LINE_GF_SESSION {
        uuid id PK
        string user_id UK "LINE 使用者識別碼"
        boolean active "啟用對話狀態"
        string prompt "專屬 System Prompt"
        boolean voice_enabled "是否啟用 TTS 語音回覆"
        string voice_sample_key "GPT-SoVITS 參考音訊 Key"
        string voice_sample_text "參考音訊文字"
        string gf_name "女友自訂稱號"
        string language "回覆語言偏好"
    }

    LINE_GF_MESSAGE {
        uuid id PK
        uuid session_id FK "所屬會話 ID (CASCADE)"
        string role "發話角色 (user/assistant)"
        text content "對話訊息內容"
        string sender_name "發送者名稱"
    }

    DISCORD_GF_SESSION {
        uuid id PK
        string guild_id "Discord 伺服器 ID"
        string channel_id "頻道 ID"
        string user_id "使用者 ID"
        boolean active "啟用狀態"
        string prompt "客製 Prompt"
        boolean voice_enabled "是否啟用 TTS 語音"
        string voice_sample_key "參考音訊 Key"
        string voice_sample_text "參考音訊文字"
        string gf_name "女友稱呼"
        string gf_avatar_url "女友頭像網址"
        string language "語系代碼"
    }

    DISCORD_GF_MESSAGE {
        uuid id PK
        uuid session_id FK "所屬會話 ID (CASCADE)"
        string role "發話角色 (user/assistant)"
        text content "對話訊息內容"
        string sender_name "發送者名稱"
    }

    DISCORD_SUBSCRIPTION {
        uuid id PK
        string guild_id "Discord 伺服器 ID"
        string channel_id "推播頻道 ID"
        string bot_type "機器人類型 (GF/DIARY)"
        string webhook_url "Webhook 接收網址"
        string webhook_id "Webhook 唯一識別碼"
        string language "播報語系 (zh-TW/en/ja)"
    }

    USER_VOICE_UPLOAD {
        uuid id PK
        uuid user_id "上傳者 ID"
        string minio_object_key "MinIO 物件路徑"
        string original_filename "原始檔案名稱"
        string stt_text "語音辨識文字"
        string status "處理狀態 (PENDING/COMPLETED/FAILED)"
    }

    VOICE_TRANSLATION {
        uuid id PK
        uuid upload_id FK "所屬語音上傳任務"
        string target_language "目標語言代碼 (en/ja/zh)"
        text translated_text "翻譯後文本內容"
    }
```

#### 5. Alert 即時水情監控與告警領域 ER 模型
```mermaid
erDiagram
    AQUARK_DATA {
        uuid id PK
        string station_id "水情站點代碼"
        timestamp trans_time "感測傳輸時間"
        float temperature "水溫 (°C)"
        float ph "酸鹼值 (pH)"
        float dissolved_oxygen "溶氧量 (mg/L)"
        float turbidity "濁度 (NTU)"
    }

    ALERT_CHECK_LIMIT {
        uuid id PK
        string table_name "監控資料表名 (UK(table_name, column_name))"
        string column_name "監控指標欄位名 (UK(table_name, column_name))"
        float min_value "正常警戒下限"
        float max_value "正常警戒上限"
        boolean enabled "是否啟用即時告警"
    }
```

#### (5) 個人餐點與私密媒體子系統 (`backend-external-api-service` — 12 實體)
* 涵蓋餐廳與菜單（`meal_restaurant`、`meal_dish`、`meal_dish_photo`）、用餐紀錄與評分（`meal_visit`、`meal_visit_item`、`meal_visit_photo`）、口袋名單與隨機推薦（`meal_pocket_entry`、`meal_recommendation_log`）、以及 LINE 互動與通知 Outbox（`meal_line_user_binding`、`meal_draft`、`meal_draft_photo`、`meal_line_notification_outbox` 含租約 `claim_id`／`lease_expires_at`），另附跨服務待報表 `operational_incident_outbox`（`backend-competency-service` 亦配置同名本地同交易待報表）。

#### (6) 維運收件匣與死信隔離 (`backend-alert-service` — 6 實體)
* 涵蓋維運事件主表（`operational_incident`）、來源去重表（`operational_incident_dedup`）、遮蔽診斷樣本表（`operational_incident_sample`）、外部通知嘗試表（`operational_notification_attempt`）、本地原始位元組死信表（`operational_dead_letter_record`）與管理動作稽核表（`operational_incident_audit_log`）。

---

# 三、 API 介面清單與 Gateway 路由規則 (API Catalog & Routing)

### 1. 路由規則與隔離機制
* **外部存取規則**：外部客戶端請求統一發送至 Gateway（埠號 `8000`），URL 前綴一律為 `/api/*`。Gateway 透過 `StripPrefix=1` 剝除 `/api` 後轉發至後端微服務；`backend-ai-py`（埠號 `5001`）不掛載公開 Gateway 直通路由，統一經由 `backend-external-api-service` 受 JWT 與三層權限保護之門面調用。
* **內部端點隔離保護 (`InnerEndpointBlockFilter`)**：
  所有微服務間內部調用端點一律命名為 `/inner/`（如 `/users/inner/*`、`/role/inner/*`、`/ai/inner/*`、`/incidents/inner/*`）。Gateway 在 `@Order(-100)` 攔截外部所有匹配 `.*/inner(/.*)?` 的請求並直接回傳 **HTTP 404 Not Found**，確保內部介面絕不對外暴露。

### 2. 完整 API 端點清單

以下列出目前 Controller 路由；11 類資源的批次載入契約見 [批次查詢 API 規格](docs/batch-query-api.md)。對外呼叫走 Gateway，內部 `/inner/` 端點不對外開放。

#### (1) backend-gateway (埠號: 8000)
| HTTP 方法與子路徑 | 內部直接存取路徑 | Gateway 對外存取路徑 | 端點類型 | 說明 |
|---|---|---|:---:|---|
| `GET /v3/api-docs-merged` | `/v3/api-docs-merged` | `/v3/api-docs-merged` | **Public** | 動態聚合全微服務之 OpenAPI 規格文檔。 |

#### (2) backend-iam-service (埠號: 8002, 路由: `/api/auth/**`, `/api/users/**`, `/api/role/**`, `/api/function/**`)
| Controller 類別名稱 | HTTP 方法與子路徑 | 內部直接路徑 | Gateway 對外路徑 | 端點類型 | 權限需求 / 說明 |
|---|---|---|---|:---:|---|
| `com.example.BackendArchitectureLab.Controller.AuthController` | `POST /signup` | `/auth/signup` | `/api/auth/signup` | **Public** | 註冊新使用者 (`@Ignore`)。 |
| | `POST /login` | `/auth/login` | `/api/auth/login` | **Public** | 登入取得 JWT Token (`@Ignore`)。 |
| | `POST /superuser` | `/auth/superuser` | `/api/auth/superuser` | **Public** | 透過 Superuser Key 初始化系統管理者。 |
| `com.example.BackendArchitectureLab.Controller.UserController` | `POST /` | `/users` | `/api/users` | **Protected** | `Create` 權限。 |
| | `GET /infoVo` | `/users/infoVo` | `/api/users/infoVo` | **Protected** | 取得當前登入使用者詳細資料。 |
| | `GET /{id}` | `/users/{id}` | `/api/users/{id}` | **Protected** | `View` 權限。 |
| | `GET /stream` | `/users/stream` | `/api/users/stream` | **Protected** | `View` 權限（響應式分塊 SSE 串流）。 |
| | `PUT /{id}` | `/users/{id}` | `/api/users/{id}` | **Protected** | `Edit` 權限。 |
| | `POST /batch-query` | `/users/batch-query` | `/api/users/batch-query` | **Protected** | `View` 權限；依 UUID 批次載入。 |
| | `GET /{id}/roles` | `/users/{id}/roles` | `/api/users/{id}/roles` | **Protected** | `View` 權限（查詢指定使用者已綁定角色）。 |
| | `POST /{userId}/roles/rebind` | `/users/{userId}/roles/rebind` | `/api/users/{userId}/roles/rebind` | **Protected** | `Edit` 權限（重新綁定使用者角色）。 |
| | `DELETE /{id}/roles` | `/users/{id}/roles` | `/api/users/{id}/roles` | **Protected** | `Edit` 權限（解除使用者指定角色綁定）。 |
| | `DELETE /{id}` | `/users/{id}` | `/api/users/{id}` | **Protected** | `Edit` 權限（單向解除角色綁定並刪除使用者）。 |
| | `POST /search` | `/users/search` | `/api/users/search` | **Protected** | `View` 權限（動態條件分頁搜尋）。 |
| `com.example.BackendArchitectureLab.Controller.UserInternalController` | `GET /{id}` | `/users/inner/{id}` | *Gateway 阻擋* | **Internal** | Feign 查詢使用者是否存在與詳情。 |
| | `POST /by-email` | `/users/inner/by-email` | *Gateway 阻擋* | **Internal** | Feign 依 Email 取得使用者。 |
| | `GET /exists/{id}` | `/users/inner/exists/{id}` | *Gateway 阻擋* | **Internal** | Feign 檢查使用者 ID 存在性。 |
| | `GET /by-email-exists` | `/users/inner/by-email-exists` | *Gateway 阻擋* | **Internal** | Feign 檢查 Email 存在性。 |
| `com.example.BackendArchitectureLab.Controller.RoleController` | `POST /` | `/role` | `/api/role` | **Protected** | `Edit` 權限；可同時綁定功能。 |
| | `GET /stream` | `/role/stream` | `/api/role/stream` | **Protected** | `View` 權限（響應式分塊 SSE 串流）。 |
| | `GET /{id}` | `/role/{id}` | `/api/role/{id}` | **Protected** | `View` 權限。 |
| | `POST /batch-query` | `/role/batch-query` | `/api/role/batch-query` | **Protected** | `View` 權限；依角色 UUID 批次查詢。 |
| | `PUT /{id}` | `/role/{id}` | `/api/role/{id}` | **Protected** | `Edit` 權限；可覆蓋功能綁定。 |
| | `DELETE /{id}` | `/role/{id}` | `/api/role/{id}` | **Protected** | `Edit` 權限。 |
| | `GET /{id}/functions` | `/role/{id}/functions` | `/api/role/{id}/functions` | **Protected** | `View` 權限（查詢角色已綁定功能清單）。 |
| | `GET /{id}/users` | `/role/{id}/users` | `/api/role/{id}/users` | **Protected** | `View` 權限（查詢擁有該角色之使用者清單）。 |
| | `POST /{id}/users` | `/role/{id}/users` | `/api/role/{id}/users` | **Protected** | `Edit` 權限（批次將使用者加入角色）。 |
| | `DELETE /{id}/users` | `/role/{id}/users` | `/api/role/{id}/users` | **Protected** | `Edit` 權限（批次移除角色下指定使用者）。 |
| | `POST /search` | `/role/search` | `/api/role/search` | **Protected** | `View` 權限。 |
| `com.example.BackendArchitectureLab.Controller.FunctionController` | `POST /` | `/function` | `/api/function` | **Protected** | `Edit` 權限。 |
| | `PUT /{id}` | `/function/{id}` | `/api/function/{id}` | **Protected** | `Edit` 權限。 |
| | `DELETE /{id}` | `/function/{id}` | `/api/function/{id}` | **Protected** | `Edit` 權限。 |
| | `GET /{id}` | `/function/{id}` | `/api/function/{id}` | **Protected** | `View` 權限。 |
| | `POST /batch-query` | `/function/batch-query` | `/api/function/batch-query` | **Protected** | `View` 權限。 |
| | `GET /stream` | `/function/stream` | `/api/function/stream` | **Protected** | `View` 權限（響應式分塊 SSE 串流）。 |
| | `GET /{id}/roles` | `/function/{id}/roles` | `/api/function/{id}/roles` | **Protected** | `View` 權限（查詢已綁定此功能之角色清單）。 |
| | `POST /{id}/roles` | `/function/{id}/roles` | `/api/function/{id}/roles` | **Protected** | `Edit` 權限（批次綁定功能至角色）。 |
| | `DELETE /{id}/roles` | `/function/{id}/roles` | `/api/function/{id}/roles` | **Protected** | `Edit` 權限（批次解除功能與角色綁定）。 |
| | `POST /batch` | `/function/batch` | `/api/function/batch` | **Protected** | `Edit` 權限；批次變更功能。 |
| | `POST /search` | `/function/search` | `/api/function/search` | **Protected** | `View` 權限。 |
| `com.example.BackendArchitectureLab.Controller.PermissionInternalController` | `GET /all` | `/role/inner/all` | *Gateway 阻擋* | **Internal** | Feign 獲取全部角色。 |
| | `GET /by-name/{name}` | `/role/inner/by-name/{name}` | *Gateway 阻擋* | **Internal** | Feign 依名稱查詢角色。 |
| | `POST /user-bind-role` | `/role/inner/user-bind-role` | *Gateway 阻擋* | **Internal** | Feign 使用者角色綁定。 |
| | `POST /validate` | `/role/inner/validate` | *Gateway 阻擋* | **Internal** | Feign 動態校驗三層權限。 |
| | `GET /user-permissions` | `/role/inner/user-permissions` | *Gateway 阻擋* | **Internal** | 依 Email 取得使用者完整權限。 |

#### (3) backend-competency-service (埠號: 8004, 路由: `/api/skill/**`, `/api/project/**`, `/api/user/bindings/skill/**`, `/api/user/bindings/project/**`)
| Controller 類別名稱 | HTTP 方法與子路徑 | 內部直接路徑 | Gateway 對外路徑 | 端點類型 | 權限需求 / 說明 |
|---|---|---|---|:---:|---|
| `com.example.BackendArchitectureLab.Controller.SkillController` | `POST /` | `/skill` | `/api/skill` | **Protected** | `Edit` 權限。 |
| | `GET /stream` | `/skill/stream` | `/api/skill/stream` | **Protected** | `View` 權限（響應式分塊 SSE 串流）。 |
| | `PUT /{id}` | `/skill/{id}` | `/api/skill/{id}` | **Protected** | `Edit` 權限。 |
| | `DELETE /{id}` | `/skill/{id}` | `/api/skill/{id}` | **Protected** | `Edit` 權限。 |
| | `GET /{id}` | `/skill/{id}` | `/api/skill/{id}` | **Protected** | `View` 權限。 |
| | `POST /batch-query` | `/skill/batch-query` | `/api/skill/batch-query` | **Protected** | `View` 權限。 |
| | `POST /search` | `/skill/search` | `/api/skill/search` | **Protected** | `View` 權限。 |
| | `GET /current` | `/skill/current` | `/api/skill/current` | **Protected** | `View` 權限（查詢當前使用者技能）。 |
| | `POST /current/search` | `/skill/current/search` | `/api/skill/current/search` | **Protected** | `View` 權限。 |
| `com.example.BackendArchitectureLab.Controller.SkillLevelController` | `POST /` | `/skill/level` | `/api/skill/level` | **Protected** | `Edit` 權限。 |
| | `GET /by-skill/{skillId}` | `/skill/level/by-skill/{skillId}` | `/api/skill/level/by-skill/{skillId}` | **Protected** | `View` 權限。 |
| | `GET /{id}` | `/skill/level/{id}` | `/api/skill/level/{id}` | **Protected** | `View` 權限。 |
| | `POST /batch-query` | `/skill/level/batch-query` | `/api/skill/level/batch-query` | **Protected** | `View` 權限。 |
| | `PUT /{id}` | `/skill/level/{id}` | `/api/skill/level/{id}` | **Protected** | `Edit` 權限。 |
| | `DELETE /{id}` | `/skill/level/{id}` | `/api/skill/level/{id}` | **Protected** | `Edit` 權限。 |
| | `POST /search` | `/skill/level/search` | `/api/skill/level/search` | **Protected** | `View` 權限。 |
| `com.example.BackendArchitectureLab.Controller.PersonalSkillController` | `POST /` | `/skill/personal` | `/api/skill/personal` | **Protected** | `Edit` 權限（個人技能新增）。 |
| | `PUT /{skillId}` | `/skill/personal/{skillId}` | `/api/skill/personal/{skillId}` | **Protected** | `Edit` 權限（修改個人技能）。 |
| | `PUT /{skillId}/level` | `/skill/personal/{skillId}/level` | `/api/skill/personal/{skillId}/level` | **Protected** | `Edit` 權限（修改個人技能綁定等級）。 |
| | `DELETE /{skillId}` | `/skill/personal/{skillId}` | `/api/skill/personal/{skillId}` | **Protected** | `Edit` 權限（解除個人技能綁定）。 |
| `com.example.BackendArchitectureLab.Controller.ProjectController` | `POST /` | `/project` | `/api/project` | **Protected** | `Edit` 權限。 |
| | `GET /stream` | `/project/stream` | `/api/project/stream` | **Protected** | `View` 權限（響應式分塊 SSE 串流）。 |
| | `PUT /{id}` | `/project/{id}` | `/api/project/{id}` | **Protected** | `Edit` 權限。 |
| | `DELETE /{id}` | `/project/{id}` | `/api/project/{id}` | **Protected** | `Edit` 權限。 |
| | `GET /{id}` | `/project/{id}` | `/api/project/{id}` | **Protected** | `View` 權限。 |
| | `POST /batch-query` | `/project/batch-query` | `/api/project/batch-query` | **Protected** | `View` 權限。 |
| | `GET /{projectId}/skills` | `/project/{projectId}/skills` | `/api/project/{projectId}/skills` | **Protected** | `View` 權限。 |
| | `POST /search` | `/project/search` | `/api/project/search` | **Protected** | `View` 權限。 |
| | `GET /current` | `/project/current` | `/api/project/current` | **Protected** | `View` 權限（查詢當前使用者專案）。 |
| | `POST /current/search` | `/project/current/search` | `/api/project/current/search` | **Protected** | `View` 權限。 |
| `com.example.BackendArchitectureLab.Controller.PersonalProjectController` | `POST /` | `/project/personal` | `/api/project/personal` | **Protected** | `Edit` 權限（個人專案新增）。 |
| | `PUT /{projectId}` | `/project/personal/{projectId}` | `/api/project/personal/{projectId}` | **Protected** | `Edit` 權限（個人專案修改）。 |
| | `DELETE /{projectId}` | `/project/personal/{projectId}` | `/api/project/personal/{projectId}` | **Protected** | `Edit` 權限（個人專案刪除）。 |
| | `GET /{projectId}/skills` | `/project/personal/{projectId}/skills` | `/api/project/personal/{projectId}/skills` | **Protected** | `View` 權限。 |
| | `POST /{projectId}/skills` | `/project/personal/{projectId}/skills` | `/api/project/personal/{projectId}/skills` | **Protected** | `Edit` 權限（個人專案綁定技能）。 |
| | `PUT /{projectId}/skill/{skillId}/level` | `/project/personal/{projectId}/skill/{skillId}/level` | `/api/project/personal/{projectId}/skill/{skillId}/level` | **Protected** | `Edit` 權限。 |
| | `DELETE /{projectId}/skill/{skillId}` | `/project/personal/{projectId}/skill/{skillId}` | `/api/project/personal/{projectId}/skill/{skillId}` | **Protected** | `Edit` 權限。 |
| `com.example.BackendArchitectureLab.Controller.ProjectManagementController` | `POST /{projectId}/skills` | `/project/{projectId}/skills` | `/api/project/{projectId}/skills` | **Protected** | `Edit` 權限（管理端綁定專案技能）。 |
| | `GET /{projectId}/member-skills` | `/project/{projectId}/member-skills` | `/api/project/{projectId}/member-skills` | **Protected** | `View` 權限。 |
| `com.example.BackendArchitectureLab.Controller.ProjectAdminController` | `POST /user-project/rebind` | `/project/admin/bindings/user-project/rebind` | `/api/project/admin/bindings/user-project/rebind` | **Protected** | `Edit` 權限（覆蓋式綁定）。 |
| | `POST /user-skill/rebind` | `/project/admin/bindings/user-skill/rebind` | `/api/project/admin/bindings/user-skill/rebind` | **Protected** | `Edit` 權限。 |
| | `POST /project-skill/rebind` | `/project/admin/bindings/project-skill/rebind` | `/api/project/admin/bindings/project-skill/rebind` | **Protected** | `Edit` 權限。 |
| | `POST /project-members-skills/rebind` | `/project/admin/bindings/project-members-skills/rebind` | `/api/project/admin/bindings/project-members-skills/rebind` | **Protected** | `Edit` 權限（觸發 SAGA 外部同步與 Outbox 事務補償）。 |
| `com.example.BackendArchitectureLab.Controller.UserBindingController` | `POST /skill/rebind` | `/user/bindings/skill/rebind` | `/api/user/bindings/skill/rebind` | **Protected** | `Edit` 權限。 |
| | `POST /project/{projectId}/skill/rebind` | `/user/bindings/project/{projectId}/skill/rebind` | `/api/user/bindings/project/{projectId}/skill/rebind` | **Protected** | `Edit` 權限。 |

#### (4) backend-job-service (埠號: 8006, 路由: `/api/company/**`, `/api/job-posting/**`, `/api/user-job-link/**`, `/api/user/bindings/job/**`)
| Controller 類別名稱 | HTTP 方法與子路徑 | 內部直接路徑 | Gateway 對外路徑 | 端點類型 | 權限需求 / 說明 |
|---|---|---|---|:---:|---|
| `com.example.BackendArchitectureLab.Controller.CompanyController` | `POST /` | `/company` | `/api/company` | **Protected** | `Edit` 權限。 |
| | `GET /stream` | `/company/stream` | `/api/company/stream` | **Protected** | `View` 權限（響應式分塊 SSE 串流）。 |
| | `GET /{id}` | `/company/{id}` | `/api/company/{id}` | **Protected** | `View` 權限。 |
| | `PUT /{id}` | `/company/{id}` | `/api/company/{id}` | **Protected** | `Edit` 權限。 |
| | `POST /search` | `/company/search` | `/api/company/search` | **Protected** | `View` 權限。 |
| | `DELETE /{id}` | `/company/{id}` | `/api/company/{id}` | **Protected** | `Edit` 權限。 |
| | `POST /batch-query` | `/company/batch-query` | `/api/company/batch-query` | **Protected** | `View` 權限。 |
| `com.example.BackendArchitectureLab.Controller.JobPostingController` | `POST /` | `/job-posting` | `/api/job-posting` | **Protected** | `Edit` 權限。 |
| | `GET /stream` | `/job-posting/stream` | `/api/job-posting/stream` | **Protected** | `View` 權限（響應式分塊 SSE 串流）。 |
| | `GET /{id}` | `/job-posting/{id}` | `/api/job-posting/{id}` | **Protected** | `View` 權限。 |
| | `GET /company/{companyId}` | `/job-posting/company/{companyId}` | `/api/job-posting/company/{companyId}` | **Protected** | `View` 權限。 |
| | `PUT /{id}` | `/job-posting/{id}` | `/api/job-posting/{id}` | **Protected** | `Edit` 權限。 |
| | `DELETE /{id}` | `/job-posting/{id}` | `/api/job-posting/{id}` | **Protected** | `Edit` 權限。 |
| | `POST /scrape/{companyId}` | `/job-posting/scrape/{companyId}` | `/api/job-posting/scrape/{companyId}` | **Protected** | `Scrape` 權限（啟動爬蟲與 AI 分析）。 |
| | `POST /search` | `/job-posting/search` | `/api/job-posting/search` | **Protected** | `View` 權限。 |
| | `POST /batch-query` | `/job-posting/batch-query` | `/api/job-posting/batch-query` | **Protected** | `View` 權限。 |
| `com.example.BackendArchitectureLab.Controller.UserJobLinkController` | `POST /` | `/user-job-link` | `/api/user-job-link` | **Protected** | `Edit` 權限。 |
| | `PUT /{id}` | `/user-job-link/{id}` | `/api/user-job-link/{id}` | **Protected** | `Edit` 權限。 |
| | `POST /search` | `/user-job-link/search` | `/api/user-job-link/search` | **Protected** | `View` 權限。 |
| | `POST /batch-query` | `/user-job-link/batch-query` | `/api/user-job-link/batch-query` | **Protected** | `View` 權限。 |
| | `GET /stream` | `/user-job-link/stream` | `/api/user-job-link/stream` | **Protected** | `View` 權限（響應式分塊 SSE 串流）。 |
| | `GET /{id}` | `/user-job-link/{id}` | `/api/user-job-link/{id}` | **Protected** | `View` 權限。 |
| | `GET /user/{userId}` | `/user-job-link/user/{userId}` | `/api/user-job-link/user/{userId}` | **Protected** | `View` 權限。 |
| | `GET /job-posting/{jobPostingId}` | `/user-job-link/job-posting/{jobPostingId}` | `/api/user-job-link/job-posting/{jobPostingId}` | **Protected** | `View` 權限。 |
| | `DELETE /{id}` | `/user-job-link/{id}` | `/api/user-job-link/{id}` | **Protected** | `Edit` 權限。 |
| `com.example.BackendArchitectureLab.Controller.UserJobBindingController` | `POST /{jobPostingId}` | `/user/bindings/job/{jobPostingId}` | `/api/user/bindings/job/{jobPostingId}` | **Protected** | 當前登入使用者收藏職缺。 |
| | `DELETE /{jobPostingId}` | `/user/bindings/job/{jobPostingId}` | `/api/user/bindings/job/{jobPostingId}` | **Protected** | 當前登入使用者取消收藏。 |
| | `GET ` | `/user/bindings/job` | `/api/user/bindings/job` | **Protected** | 查詢當前登入使用者收藏職缺清單。 |

#### (5) backend-external-api-service (埠號: 8007, 路由: `/api/stt/**`, `/api/ai/**`, `/api/external/**`, `/api/voice-uploads/**`, `/api/meals/**`)
| Controller 類別名稱 | HTTP 方法與子路徑 | 內部直接路徑 | Gateway 對外路徑 | 端點類型 | 權限需求 / 說明 |
|---|---|---|---|:---:|---|
| `com.example.BackendArchitectureLab.Controller.DiaryController` | `POST /search` | `/external/diary/search` | `/api/external/diary/search` | **Protected** | `View` 權限（本人語音日記分頁搜尋）。 |
| | `GET /stream` | `/external/diary/stream` | `/api/external/diary/stream` | **Protected** | `View` 權限（本人語音日記分塊 SSE 串流）。 |
| `com.example.BackendArchitectureLab.Controller.ConfigController` | `POST /search` | `/external/config/search` | `/api/external/config/search` | **Protected** | `View` 權限（動態條件分頁搜尋）。 |
| | `GET /stream` | `/external/config/stream` | `/api/external/config/stream` | **Protected** | `View` 權限（響應式分塊 SSE 串流）。 |
| | `GET /status` | `/external/config/status` | `/api/external/config/status` | **Protected** | `View` 權限（外部平台執行時狀態探針）。 |
| | `GET /{id}` | `/external/config/{id}` | `/api/external/config/{id}` | **Protected** | `View` 權限。 |
| | `POST /batch-query` | `/external/config/batch-query` | `/api/external/config/batch-query` | **Protected** | `View` 權限。 |
| | `POST ` | `/external/config` | `/api/external/config` | **Protected** | `Edit` 權限。 |
| | `PUT /{id}` | `/external/config/{id}` | `/api/external/config/{id}` | **Protected** | `Edit` 權限。 |
| | `DELETE /{id}` | `/external/config/{id}` | `/api/external/config/{id}` | **Protected** | `Edit` 權限。 |
| `com.example.BackendArchitectureLab.Controller.DiscordManagementController` | `POST /sessions/search` | `/external/discord/sessions/search` | `/api/external/discord/sessions/search` | **Protected** | `View` 權限（會話動態條件分頁搜尋）。 |
| | `GET /sessions/stream` | `/external/discord/sessions/stream` | `/api/external/discord/sessions/stream` | **Protected** | `View` 權限（會話響應式分塊 SSE 串流）。 |
| | `GET /sessions/{id}` | `/external/discord/sessions/{id}` | `/api/external/discord/sessions/{id}` | **Protected** | `View` 權限（單筆會話明細）。 |
| | `GET /sessions/{id}/messages` | `/external/discord/sessions/{id}/messages` | `/api/external/discord/sessions/{id}/messages` | **Protected** | `View` 權限（有界分頁調閱歷史訊息 `PageResult`）。 |
| | `PATCH /sessions/{id}/toggle` | `/external/discord/sessions/{id}/toggle` | `/api/external/discord/sessions/{id}/toggle` | **Protected** | `Edit` 權限（切換啟用狀態）。 |
| | `DELETE /sessions/{id}` | `/external/discord/sessions/{id}` | `/api/external/discord/sessions/{id}` | **Protected** | `Edit` 權限（刪除會話與歷史訊息）。 |
| | `POST /subscriptions/search` | `/external/discord/subscriptions/search` | `/api/external/discord/subscriptions/search` | **Protected** | `View` 權限（訂閱動態條件分頁搜尋）。 |
| | `GET /subscriptions/stream` | `/external/discord/subscriptions/stream` | `/api/external/discord/subscriptions/stream` | **Protected** | `View` 權限（訂閱響應式分塊 SSE 串流）。 |
| | `DELETE /subscriptions/{id}` | `/external/discord/subscriptions/{id}` | `/api/external/discord/subscriptions/{id}` | **Protected** | `Edit` 權限（刪除訂閱）。 |
| `com.example.BackendArchitectureLab.Controller.VoiceUploadController` | `POST /` | `/api/voice-uploads` | `/api/voice-uploads` | **Protected** | 上傳使用者語音紀錄（`CreateVoiceUploadRequest`）。 |
| | `GET /{id}` | `/api/voice-uploads/{id}` | `/api/voice-uploads/{id}` | **Protected** | 取得特定語音上傳狀態與明細。 |
| | `POST /current/search` | `/api/voice-uploads/current/search` | `/api/voice-uploads/current/search` | **Protected** | 搜尋當前使用者之語音上傳紀錄。 |
| | `POST /{id}/translations` | `/api/voice-uploads/{id}/translations` | `/api/voice-uploads/{id}/translations` | **Protected** | 新增語音轉譯紀錄（`CreateVoiceTranslationRequest`）。 |
| | `GET /{id}/translations` | `/api/voice-uploads/{id}/translations` | `/api/voice-uploads/{id}/translations` | **Protected** | 取得轉譯多語系結果。 |
| `com.example.BackendArchitectureLab.Controller.UsageController` | `POST /search` | `/external/usage/search` | `/api/external/usage/search` | **Protected** | `ExternalApi/ApiUsage/View` 管理權限（分頁搜尋 API 用量記錄）。 |
| | `GET /stream` | `/external/usage/stream` | `/api/external/usage/stream` | **Protected** | `ExternalApi/ApiUsage/View` 管理權限（分塊 SSE 串流）。 |
| | `GET /summary` | `/external/usage/summary` | `/api/external/usage/summary` | **Protected** | `ExternalApi/ApiUsage/View` 管理權限（資料庫聚合統計摘要）。 |
| `com.example.BackendArchitectureLab.Controller.TtsRefAudioController` | `POST /external/tts/ref-audio` | `/external/tts/ref-audio` | `/api/external/tts/ref-audio` | **Protected** | `ExternalApi/TtsRefAudio/Edit` 管理權限（multipart `file` + 聲紋識別碼白名單正則 + WAV 魔數與大小驗證）。 |
| `com.example.BackendArchitectureLab.Controller.SttController` | `POST /whisper` | `/stt/whisper` | `/api/stt/whisper` | **Protected** | `ExternalApi/SpeechToText/Edit` 權限（指定 Faster-Whisper，失敗 503 fail-fast 不切換）。 |
| | `POST /sensevoice` | `/stt/sensevoice` | `/api/stt/sensevoice` | **Protected** | `ExternalApi/SpeechToText/Edit` 權限（指定 SenseVoice，失敗 503 fail-fast 不切換）。 |
| `com.example.BackendArchitectureLab.Controller.LearnController` | `POST /{lan}/{mode}` | `/stt/v1/{lan}/{mode}` | `/api/stt/v1/{lan}/{mode}` | **Protected** | `ExternalApi/SpeechToText/Edit` 權限（通用 STT 雙向單次備援，回傳 `engineUsed`/`degraded` + 拼音注音）。 |
| `com.example.BackendArchitectureLab.Controller.AiController` | `POST /chat` | `/ai/chat` | `/api/ai/chat` | **Protected** | `ExternalApi/Ai/Edit` 權限（同步對話門面 -> Python/Ollama，獨立 `sidecarChatCircuitBreaker`）。 |
| | `POST /tts` | `/ai/tts` | `/api/ai/tts` | **Protected** | `ExternalApi/Ai/Edit` 權限（語音合成門面 -> Python TTS，獨立 `sidecarSpeechCircuitBreaker`）。 |
| `com.example.BackendArchitectureLab.Controller.AiStreamController` | `POST /chat` | `/ai/stream/chat` | `/api/ai/stream/chat` | **Protected** | `ExternalApi/Ai/Edit` 權限（SSE 串流 AI 對話，首回應與分塊閒置逾時分離）。 |
| `com.example.BackendArchitectureLab.Controller.AiInternalController` | `POST /analyze-jobs` | `/ai/inner/analyze-jobs` | *Gateway 阻擋* | **Internal** | 內部 Feign 呼叫記憶體態 `AiModelPool` 雲端模型池分析職缺。 |
| `com.example.BackendArchitectureLab.Controller.LineWebhookController` | `POST /external/line/callback` | `/external/line/callback` | `/api/external/line/callback` | **Public** | LINE 女友機器人簽章驗證 Webhook 回呼 (`@Ignore`)。 |
| | `POST /external/line/diary/callback` | `/external/line/diary/callback` | `/api/external/line/diary/callback` | **Public** | LINE 語音日記簽章驗證 Webhook 回呼 (`@Ignore`)。 |
| | `POST /external/line/meals/callback` | `/external/line/meals/callback` | `/api/external/line/meals/callback` | **Public** | LINE 個人餐點簽章驗證 Webhook 回呼 (`@Ignore`)。 |
| | `GET /external/public/audio/stream/{fileName}` | `/external/public/audio/stream/{fileName}` | `/api/external/public/audio/stream/{fileName}` | **Public** | LINE 音訊公開串流播放端點 (`@Ignore`)。 |
| `com.example.BackendArchitectureLab.Controller.MealController` | `POST /`、`POST /search`、`GET /stream`、`GET /{id}`、`PATCH /{id}`、`DELETE /{id}` | `/meals/**` | `/api/meals/**` | **Protected** | `ExternalApi/Meal/{View,Edit}` 個人餐點聚合根雙軌查詢與 CRUD。 |
| | `POST /{mealId}/photos`、`GET /photos/{photoId}`、`DELETE /photos/{photoId}`、`POST /photos/import-batch` | `/meals/**` | `/api/meals/**` | **Protected** | `ExternalApi/Meal/{View,Edit}` 私有餐點照片上傳、代理串流與批次匯入。 |
| | `POST /{mealId}/items`、`PATCH /{mealId}/items/{itemId}`、`DELETE /{mealId}/items/{itemId}` | `/meals/**` | `/api/meals/**` | **Protected** | `ExternalApi/Meal/Edit` 餐點品項明細維護。 |
| | `GET /preferences`、`PUT /preferences`、`POST /recommendations`、`POST /recommendations/{id}/feedback` | `/meals/**` | `/api/meals/**` | **Protected** | `ExternalApi/Meal/{View,Edit}` 飲食偏好、推薦抽籤與回饋。 |
| | `POST /places/candidates`、`POST /line/bind-code`、`GET /line/binding`、`PATCH /line/notifications`、`DELETE /line/binding` | `/meals/**` | `/api/meals/**` | **Protected** | `ExternalApi/Meal/{View,Edit}` Google 地點候選查詢與個人 LINE 帳號綁定／通知設定（共 22 個 `/meals` 端點）。 |

#### (6) backend-alert-service (埠號: 8008, 路由: `/api/alertCheckLimit/**`, `/api/aquarkData/**`, `/api/incidents/**`, `/api/cache-stats`)
| Controller 類別名稱 | HTTP 方法與子路徑 | 內部直接路徑 | Gateway 對外路徑 | 端點類型 | 權限需求 / 說明 |
|---|---|---|---|:---:|---|
| `com.example.BackendArchitectureLab.Controller.AlertCheckLimitController` | `POST /` | `/alertCheckLimit` | `/api/alertCheckLimit` | **Protected** | `Edit` 權限（`CreateAlertCheckLimitRequest`，`Double limitValue` 必填）。 |
| | `GET /stream` | `/alertCheckLimit/stream` | `/api/alertCheckLimit/stream` | **Protected** | `View` 權限（響應式分塊 SSE 串流）。 |
| | `PUT /{id}` | `/alertCheckLimit/{id}` | `/api/alertCheckLimit/{id}` | **Protected** | `Edit` 權限（`UpdateAlertCheckLimitRequest`）。 |
| | `DELETE /{id}` | `/alertCheckLimit/{id}` | `/api/alertCheckLimit/{id}` | **Protected** | `Edit` 權限。 |
| | `GET /{id}` | `/alertCheckLimit/{id}` | `/api/alertCheckLimit/{id}` | **Protected** | `View` 權限。 |
| | `POST /batch-query` | `/alertCheckLimit/batch-query` | `/api/alertCheckLimit/batch-query` | **Protected** | `View` 權限。 |
| | `POST /search` | `/alertCheckLimit/search` | `/api/alertCheckLimit/search` | **Protected** | `View` 權限。 |
| `com.example.BackendArchitectureLab.Controller.AquarkDataController` | `POST /search` | `/aquarkData/search` | `/api/aquarkData/search` | **Protected** | `View` 權限（16 欄位業務白名單動態條件分頁搜尋）。 |
| | `GET /stream` | `/aquarkData/stream` | `/api/aquarkData/stream` | **Protected** | `View` 權限（響應式分塊 SSE 串流）。 |
| | `GET /columns` | `/aquarkData/columns` | `/api/aquarkData/columns` | **Protected** | `View` 權限（取得水情業務欄位白名單）。 |
| | `POST /averages` | `/aquarkData/averages` | `/api/aquarkData/averages` | **Protected** | `View` 權限（`AquarkAverageQuery` 時間區間平均值，接 `aquarkAverages` 快取與寫入自動失效）。 |
| `com.example.BackendArchitectureLab.Controller.OperationalIncidentController` | `POST /search` | `/incidents/search` | `/api/incidents/search` | **Protected** | `Alert/OperationalIncident/View` 管理權限（維運事件分頁搜尋）。 |
| | `GET /stream` | `/incidents/stream` | `/api/incidents/stream` | **Protected** | `Alert/OperationalIncident/View` 管理權限（維運事件分塊 SSE 串流）。 |
| | `GET /{id}` | `/incidents/{id}` | `/api/incidents/{id}` | **Protected** | `Alert/OperationalIncident/View` 管理權限（單筆明細、遮蔽樣本、通知嘗試、DLT 與稽核紀錄）。 |
| | `POST /{id}/acknowledge` | `/incidents/{id}/acknowledge` | `/api/incidents/{id}/acknowledge` | **Protected** | `Alert/OperationalIncident/Edit` 管理權限（確認知悉降低通知頻率，不等於已修復）。 |
| | `POST /{id}/resolve` | `/incidents/{id}/resolve` | `/api/incidents/{id}/resolve` | **Protected** | `Alert/OperationalIncident/Edit` 管理權限（人工結案，不提供跨服務通用業務重放）。 |
| | `POST /{id}/notifications/resend` | `/incidents/{id}/notifications/resend` | `/api/incidents/{id}/notifications/resend` | **Protected** | `Alert/OperationalIncident/Edit` 管理權限（僅手動重送維運通知）。 |
| `com.example.BackendArchitectureLab.Controller.OperationalIncidentInternalController` | `POST /report` | `/incidents/inner/report` | *Gateway 阻擋* | **Internal** | 內部各來源專屬高熵 `X-Incident-Reporter-Token` 常數時間認證回報。 |
| `com.example.BackendArchitectureLab.Controller.CacheStatsController` | `GET /` | `/cache-stats` | `/api/cache-stats` | **Protected** | 查詢全微服務聚合之快取指標與命中率。 |

#### (7) backend-ai-py (FastAPI 按需純內部側車, 埠號: 5001, 常態可關閉，僅供 Java 微服務內部或本機直連調用，Gateway 已移除裸直通)
| 模組 / Router | HTTP 方法與子路徑 | 內部直接路徑 | 對外狀態 | 說明 |
|---|---|---|:---:|---|
| `main.py` | `GET /health` | `/health` | **Internal** | 側車內部健康檢查端點（推論移出事件迴圈，推論期間保持可回應）。 |
| `routers/stt.py` | `POST /stt` | `/stt` | **Internal** | 通用 STT 轉錄端點（有界執行緒池槽位保護、雙向單次備援，回傳 `engineUsed`/`degraded`，損壞音訊 400 `INVALID_AUDIO`）。 |
| | `POST /stt/whisper` | `/stt/whisper` | **Internal** | 指定 Faster-Whisper 推論（故障時 503 fail-fast 不切換）。 |
| | `POST /stt/sensevoice` | `/stt/sensevoice` | **Internal** | 指定 SenseVoice 推論（故障時 503 fail-fast 不切換）。 |
| `routers/tts.py` | `POST /tts` | `/tts` | **Internal** | 語音合成（GPT-SoVITS 音色克隆 / Sherpa 備援）。 |
| `routers/chat.py` | `POST /chat` | `/chat` | **Internal** | Ollama LLM 對話推論（支援同步與 SSE 串流）。 |

---

# 四、 安全、AOP 與權限設計 (Security, AOP & Authentication)

### 1. JWT 認證與動態三層 RBAC 授權資料流

全系統採用宣告式註解 `@RequirePermission` 進行精細化權限控制。切面 `com.example.BackendArchitectureLab.Aop.PermissionCheck` 會在執行 Controller 前動態解析三層權限：

```mermaid
sequenceDiagram
    autonumber
    actor Client as "客戶端"
    participant GW as "API Gateway (8000)"
    participant Filter as "JwtAuthenticationFilter"
    participant AOP as "PermissionCheck 切面 (@Order 2)"
    participant Validator as "LocalPermissionValidator"
    participant IAMRepo as "IAM 本地 Repository"
    participant IAMFeign as "PermissionCheckFeignClient"
    participant Controller as "目標微服務 Controller"

    Client ->> GW: HTTP Request (帶 Authorization Header 或 Cookie)
    GW ->> Filter: 轉發 Request (/api/* 剝除為 /*)
    
    Filter ->> Filter: Jose4j 解析 JWT Claims
    Filter ->> Filter: 注入 SecurityContext (userId, roles)
    
    Filter ->> AOP: 進入 Controller 攔截切點
    AOP ->> AOP: 動態解析三層權限: {微服務}/{資源層}/{動作層}

    alt 當前微服務為 backend-iam-service
        AOP ->> Validator: LocalPermissionValidatorImpl 驗證
        Validator ->> IAMRepo: 直接查詢本地資料庫 (無網路 RPC)
        IAMRepo -->> Validator: 回傳使用者功能權限清單
    else 其他一般微服務 (Competency / Job / Alert / External)
        AOP ->> Validator: DefaultPermissionValidator 驗證
        Validator ->> IAMFeign: 透過 OpenFeign 呼叫 POST /role/inner/validate
        IAMFeign -->> Validator: 回傳驗證結果 (Boolean)
    end

    alt 權限驗證通過
        AOP ->> Controller: 執行業務方法
        Controller -->> Client: 200 OK (回傳 Vo)
    else 權限不足或 Token 無效
        AOP -->> Client: 403 FORBIDDEN / 401 UNAUTHORIZED
    end
```

### 2. IAM 服務防死鎖本地校驗優化
- **一般微服務**：透過 `DefaultPermissionValidator` 呼叫 Feign Client `PermissionCheckFeignClient` 向 IAM 發送驗證請求。
- **IAM 服務本身**：透過 `com.example.BackendArchitectureLab.Service.Impl.LocalPermissionValidatorImpl` 覆寫抽象類別，直接查詢本地資料庫，**徹底杜絕 IAM 服務在權限校驗時發起自我 Feign 呼叫而導致的連線池死鎖與線程耗盡**。

### 3. JWT 雙來源解析與 Feign 憑證透明轉發
- **雙來源解析**：`JwtAuthenticationFilter` 同步支援 HTTP Header `Authorization: Bearer <token>` 與 Cookie `v3-admin-vite-token-key=<token>`。
- **Feign 鏈路轉發**：`com.example.BackendArchitectureLab.Config.FeignConfig.bearerTokenInterceptor` 於微服務間調用時自動從 `RequestContextHolder` 提取原 Header 轉發，確保跨服務調用之使用者身分不遺失。

---

# 五、 分散式事務補償與外部同步架構 (SAGA & Outbox)

在 `backend-competency-service` 中，專案實作了企業級 **Durable Command + Transactional Outbox + Lease/Fencing Token + SAGA 補償機制**：

```mermaid
sequenceDiagram
    autonumber
    actor Admin as "管理員"
    participant Ctrl as "ProjectAdminController"
    participant DB as "Competency PostgreSQL"
    participant SyncWorker as "ExternalSyncWorker (Timer)"
    participant ExtAPI as "外部系統 (External API)"
    participant OutboxWorker as "CompensationOutboxWorker (Timer)"
    participant Kafka as "Kafka (transaction-compensation)"
    participant Consumer as "CompensationConsumer"
    participant RestoreSvc as "ICompensationRestoreService"

    Admin ->> Ctrl: POST /api/project/admin/bindings/project-members-skills/rebind
    activate Ctrl
    Note over Ctrl, DB: 同一資料庫交易 (Atomic Commit)
    Ctrl ->> DB: 1. 更新 project_members_skills 資料
    Ctrl ->> DB: 2. 寫入 external_sync_command (狀態: PENDING)
    Ctrl ->> DB: 3. 寫入 compensation_outbox_event (狀態: TRANSACTION_STARTED)
    Ctrl -->> Admin: 200 OK (綁定完成)
    deactivate Ctrl

    loop ExternalSyncWorker 排程 (每 5 秒)
        SyncWorker ->> DB: 原子 CAS 領取命令 (狀態 -> PROCESSING, 寫入 leaseUntil, fencingVersion++)
        SyncWorker ->> ExtAPI: 呼叫外部系統同步
        alt 呼叫成功
            SyncWorker ->> DB: 標記 command 為 SENT (成功結束)
        else 暫時性失敗 (重試次數 < 5)
            SyncWorker ->> DB: 標記 command 為 FAILED (指數退避排定 nextAttemptAt)
        else 重試超限 (attemptCount >= 5)
            SyncWorker ->> DB: 標記 command 為 DEAD
            SyncWorker ->> DB: 寫入 Outbox 補償事件 (PROJECT_MEMBER_SKILLS_REBIND, 攜帶 beforeState)
        end
    end

    loop CompensationOutboxWorker 排程
        OutboxWorker ->> DB: 查詢待發布補償事件 (COMMITTED / COMPENSATION_REQUIRED)
        OutboxWorker ->> Kafka: 發布補償事件至 Topic "transaction-compensation"
    end

    Kafka ->> Consumer: 監聽並消費補償事件
    activate Consumer
    Note over Consumer, DB: 冪等還原交易 (Atomic Restore)
    Consumer ->> DB: event_id 原子去重 (INSERT compensation_event_log)
    Consumer ->> DB: 驗證 Fencing Token 代數 (悲觀鎖 PESSIMISTIC_WRITE)
    Consumer ->> RestoreSvc: 執行完全還原 (還原至 beforeState 快照)
    RestoreSvc ->> DB: 擦除錯誤綁定並重建原始狀態
    Consumer ->> DB: 寫入 compensation_restore_log (標記 SUCCESS)
    Consumer -->> Kafka: ACK 確認消費
    deactivate Consumer
```

### Kafka Topics 與事件流一覽

| Topic 名稱 | 發布者 (Publisher) | 消費者 (Consumer) | 說明與用途 |
|---|---|---|---|
| **`socketSend`** | `AlarmKafkaPublisher` (`alert-service`) | `KafkaConsumerService` (`alert-service`, group: `myGroup`) | 即時水情告警發布與消費（固定 Consumer Group `myGroup`：單實例內向所有 WebSocket 連線推播，多實例部署時為競爭消費）。 |
| **`socketSend.DLT`** | `KafkaConfig` `DeadLetterPublishingRecoverer` | `OperationalDltConsumerService` (`alert-service`) | `socketSend` 反序列化或消費重試耗盡之死信佇列，以原始 `byte[]` 落庫至維運收件匣並立即安排外部通知。 |
| **`cache-stats`** | `KafkaCacheStatsPublisher` (`backend-common`) | `CacheStatsConsumer` (`alert-service`, group: `myGroup`) | 快取命中率、Miss 與布隆過濾器阻擋統計聚合至 Redis Hash (`cache:stats:*`)。 |
| **`cache-stats.DLT`** | `KafkaConfig` `DeadLetterPublishingRecoverer` | `OperationalDltConsumerService` (`alert-service`) | `cache-stats` 死信佇列，採分窗計數達門檻才發送外部通知，避免遙測零星雜訊洗版。 |
| **`transaction-compensation`** | `CompensationPublisherImpl` (`competency-service`) | `CompensationConsumer` (`competency-service`, group: `compensation-group`) | 分散式事務補償事件消費與資料回滾（注：`ExternalSyncServiceImpl` 外部職能同步轉接器目前預設 `external-sync.enabled=false` 停用，待選定接收端契約後啟用）。 |
| **`transaction-compensation.DLT`** | `KafkaCompensationConfig` 死信發布器 | 來源 `DEAD` 本地同交易寫入 `operational_incident_outbox` | 永久不可重試或重試耗盡之補償死信，由來源服務背景回報至 `alert-service` 維運收件匣，業務復原責任留在 `competency-service`。 |

---

# 六、 高併發快取防穿透架構 (High-Concurrency Caching)

本專案實作了嚴格的 **六層快取防禦機制 (`CachePenetrationProtectionCache`)**，並由 `BloomFilterInitializer` 於系統啟動時動態預熱資料庫主鍵至 Redisson `RBloomFilter`：

```mermaid
graph TD
    Start["客戶端查詢請求"] --> Layer1{"1. Null Marker 檢查"}
    Layer1 -->|命中空值標記| ReturnNull["回傳 null / 404<br/>(直接阻擋，不打 DB)"]
    Layer1 -->|無空值標記| Layer2{"2. 布隆過濾器過濾<br/>Redisson RBloomFilter"}
    
    Layer2 -->|判定 Key 不存在| BlockBloom["拒絕查詢並記錄指標<br/>(防惡意隨機 Key 穿透)"]
    Layer2 -->|判定 Key 可能存在| Layer3{"3. 讀取 Redis 快取"}
    
    Layer3 -->|快取命中 Hit| ReturnData["回傳快取資料<br/>(非同步發送 hit 指標)"]
    Layer3 -->|快取未命中 Miss| Layer4["4. 請求合併<br/>Request Collapsing"]
    
    Layer4 --> Layer5["5. 本機公平信號量<br/>Semaphore 限制最大 10 個並行"]
    Layer5 --> Layer6{"6. Redisson 分散式互斥鎖<br/>RLock tryLock"}
    
    Layer6 -->|獲取鎖 Leader| DoubleCheck{"雙重檢查 Redis"}
    DoubleCheck -->|已由前執行緒回填| ReturnData
    DoubleCheck -->|確認無資料| QueryDB[("查詢 PostgreSQL 資料庫")]
    
    QueryDB -->|查有資料| SetCache["回填 Redis 快取<br/>TTL + 隨機 Jitter 抖動"]
    QueryDB -->|查無資料| SetNullMarker["寫入 Redis Null Marker<br/>預設 TTL 5 分鐘"]
    SetCache --> ReleaseLock["釋放 RLock 與信號量"] --> ReturnData
    SetNullMarker --> ReleaseLock --> ReturnNull

    Layer6 -->|未獲取鎖 Follower| PollRedis["輪詢 Redis 快取<br/>每 200ms 重試，最長 30s"]
    PollRedis --> ReturnData
```

### 19 個顯式 Cache Names 與 TTL / Jitter 配置表

系統在 `com.example.BackendArchitectureLab.Config.RedisConfig` 中為下列 19 個快取名稱顯式配置存活時間（TTL）與隨機 Jitter 抖動（預設最大 30%），降低快取同時過期的風險。此表不是執行時快取名稱全集；`userInfo`、`userPermissionsVo`、`botConfigs` 等未列入顯式表的名稱仍可由 CacheManager 建立，TTL 依預設配置處理。

| Cache Name | 配置 TTL | 抖動防護 (Jitter) | 作用領域與業務對象 |
|---|:---:|:---:|---|
| `users` | 2 小時 | + 隨機 Jitter | 依 ID 或 Email 查詢的使用者資料；動態分頁搜尋不快取。 |
| `alertCheckLimit` | 1 小時 | + 隨機 Jitter | 水情告警閥值設定快取。 |
| `aquarkData` | 1 小時 | + 隨機 Jitter | 感測器水情歷史時序資料快取。 |
| `skills` | 24 小時 | + 隨機 Jitter | 技能定義與技能列表快取。 |
| `skillLevels` | 24 小時 | + 隨機 Jitter | 技能等級列表快取。 |
| `roles` | 6 小時 | + 隨機 Jitter | 角色定義與角色清單快取。 |
| `roleFunctions` | 6 小時 | + 隨機 Jitter | 角色對應之功能權限列表快取。 |
| `functions` | 24 小時 | + 隨機 Jitter | 系統功能權限清單快取。 |
| `companies` | 6 小時 | + 隨機 Jitter | 企業公司資訊快取。 |
| `jobPostings` | 1 小時 | + 隨機 Jitter | 職缺單筆與依公司查詢清單快取；動態分頁搜尋不快取。 |
| `projectSkills` | 30 分鐘 | + 隨機 Jitter | 專案所需技能關聯快取。 |
| `projectMemberSkills` | 30 分鐘 | + 隨機 Jitter | 專案成員技能關聯快取。 |
| `projects` | 10 分鐘 | + 隨機 Jitter | 專案基本資料與個人專案清單快取。 |
| `currentUserSkills` | 10 分鐘 | + 隨機 Jitter | 當前登入使用者技能清單快取。 |
| `userJobLinks` | 10 分鐘 | + 隨機 Jitter | 使用者收藏職缺清單快取。 |
| `userRoles` | 10 分鐘 | + 隨機 Jitter | 使用者角色綁定關聯快取。 |
| `aquarkAverages` | 30 分鐘 | + 隨機 Jitter | 水質指標平均值運算快取。 |
| `userVoiceUploads` | 10 分鐘 | + 隨機 Jitter | 使用者語音上傳任務與狀態快取。 |
| `voiceTranslations` | 10 分鐘 | + 隨機 Jitter | 語音轉譯多語系結果快取。 |

---

### 分散式快取指標非同步統計資料流

```mermaid
sequenceDiagram
    autonumber
    participant App as "各業務微服務 (IAM / Comp / Job)"
    participant Kafka as "Kafka Topic: cache-stats"
    participant Consumer as "CacheStatsConsumer (Alert)"
    participant Redis as "Redis Hash (cache:stats:*)"
    participant Admin as "監控後台 / 管理員"
    participant Ctrl as "CacheStatsController"

    App ->> App: 觸發快取事件 (Hit / Miss / Bloom Filter 阻擋)
    App ->> Kafka: 非同步發送 CacheStatsEvent (cacheName, field, count)
    Kafka -->> Consumer: 批次消費指標事件
    Consumer ->> Redis: 原子遞增 HINCRBY (cache:stats:{name} field count)
    
    rect rgb(240, 248, 255)
        Note over Admin, Ctrl: 管理員查詢快取命中率
        Admin ->> Ctrl: GET /api/cache-stats
        Ctrl ->> Redis: 讀取全微服務之統計 Hash
        Redis -->> Ctrl: 回傳各快取 Hit / Miss 數據
        Ctrl ->> Ctrl: 計算 Hit Ratio 命中率百分比
        Ctrl -->> Admin: 200 OK (JSON 格式快取效能報表)
    end
```

---

# 七、 AI 語音與大腦推論架構 (AI Sidecar & Bot Pipelines)

### 1. Python AI 側車隔離與語音處理管線

```mermaid
graph LR
    Client["客戶端語音輸入"] -->|1. 上傳音訊| JavaWeb["Java External API Service"]
    JavaWeb -->|2. Feign 調用 POST /stt| PySidecar["Python AI-PY Sidecar<br/>Port: 5001"]

    subgraph "Python AI-PY 雙引擎 STT 管線"
        PySidecar -->|主引擎 GPU CUDA 12| Whisper["Faster-Whisper<br/>large-v3-turbo"]
        PySidecar -->|備援引擎 純 CPU 離線| SenseVoice["Sherpa-ONNX SenseVoice<br/>中英日韓粵 5 語系"]
        PySidecar -->|獨立 Conda 子進程隔離| PyAnnote["PyAnnote 4.x 語者分離（3.1 模型）<br/>pyannote-env 環境"]
    end

    Whisper & SenseVoice -->|3. 上傳轉存音訊| MinIO[("MinIO S3 儲存")]
    PyAnnote -->|4. 小說體/對話排版| Formatter["Transcript Formatter"]
    Formatter -->|5. 台灣習慣用語轉換| OpenCC["OpenCC 繁體轉換<br/>s2twp.json"]
    OpenCC -.->|6. 回傳結構化逐字稿| JavaWeb
    JavaWeb -.->|7. 輸出結果| Client
```

---

### 2. LINE & Discord 機器人對話大腦與語音合成閉環

```mermaid
sequenceDiagram
    autonumber
    actor User as "使用者 (LINE / Discord)"
    participant Webhook as "Webhook 接收端"
    participant JavaBot as "LineGfService / DiscordGfListener"
    participant MinIO as "MinIO S3 儲存庫"
    participant STT as "Python AI-PY (STT 轉譯)"
    participant LLM as "多模型大腦 (CompositeAiService)"
    participant TTS as "Python AI-PY (TTS 合成)"
    participant ClientApp as "LINE App / Discord Client"

    User ->> Webhook: 發送語音訊息 / 文字訊息
    Webhook ->> JavaBot: Webhook 簽名驗證與事件分發
    
    opt 使用者發送語音
        JavaBot ->> MinIO: 暫存原始音訊 byte 陣列
        JavaBot ->> STT: 呼叫 STT 辨識文字內容
        STT -->> JavaBot: 回傳辨識文字
    end

    JavaBot ->> LLM: 注入 System Prompt、女友設定與對話記憶
    Note over LLM: 多模型瀑布級聯降級:<br/>Gemini 2.0 Flash → Groq → DeepSeek → GitHub Models
    LLM -->> JavaBot: 生成對話回覆文字

    JavaBot ->> JavaBot: 動作過濾器 (過濾 (動作)、（心理）與 *動作*，僅留語音對白)
    
    JavaBot ->> TTS: 呼叫 TTS 語音合成 (POST /tts)
    alt GPT-SoVITS 正常
        TTS ->> TTS: GPT-SoVITS 音色克隆 (MinIO 參考音訊)
    else GPT-SoVITS 逾時/失敗
        TTS ->> TTS: 自動降級至本地 Sherpa-ONNX (breeze2-vits.onnx)
    end
    TTS ->> MinIO: 儲存生成音訊 wav
    TTS -->> JavaBot: 回傳音訊 MinIO URL

    alt LINE 平台
        JavaBot ->> ClientApp: 回傳文字 + Public Stream 音訊 URL (GET /external/public/audio/stream/*)
    else Discord 平台
        JavaBot ->> ClientApp: 動態 Webhook 偽裝發送自訂頭像文字 + reply.wav 附件
    end
```

---

# 八、 WebSocket 即時告警架構 (Alert WebSocket)

告警服務使用 `com.example.BackendArchitectureLab.WebSocket.AlarmWebSocketHandler`（`/ws/alarm`）與 `IncidentWebSocketHandler`（`/ws/incidents`），分別透過 `AlarmReactiveSink` 與 `IncidentReactiveSink` 在**單一 `alert-service` 實例內**向已連線訂閱者分發事件（`KafkaConsumerService` 使用固定 Consumer Group `myGroup`，若未來橫向擴展為多實例則屬競爭消費，並非跨節點廣播；斷線重連以 HTTP API 重新查詢為準）。每個連線各自訂閱，慢消費者以 `onBackpressureDrop` 丟棄事件；每 30 秒發送 Ping，關閉連線時釋放訂閱。Gateway 採 WebFlux／Reactor Netty，不代表告警服務也改用 Netty WebSocket Handler。

```mermaid
sequenceDiagram
    autonumber
    participant Timer as "水情定時排程 (Timer)"
    participant Aquark as "Aquark 監測硬體 API"
    participant Service as "CheckApiService (Alert)"
    participant DB as "alert_service DB"
    participant LimitCache as "Redis 閥值快取"
    participant KafkaPub as "AlarmKafkaPublisher"
    participant Kafka as "Kafka Topic: socketSend"
    participant Consumer as "KafkaConsumerService"
    participant Sink as "AlarmReactiveSink"
    participant WS as "AlarmWebSocketHandler (/ws/alarm)"
    actor Frontend as "前端監控看板"

    Timer ->> Aquark: 定時拉取即時感測水質數據
    Aquark -->> Service: 回傳水溫、pH、溶氧量、濁度數據
    Service ->> DB: 寫入/更新 aquark_data 時序記錄
    Service ->> LimitCache: 批次取得 alert_check_limit 監控閥值 Map
    Service ->> Service: 比對數值是否超出正常警戒上限
    
    alt 數值異常超過閥值
        Service ->> KafkaPub: 觸發告警事件
        KafkaPub ->> Kafka: 發布 AlarmEvent 至 Topic "socketSend"
        Kafka ->> Consumer: 固定群組 myGroup 消費（單實例內分發）
        Consumer ->> Sink: tryEmitNext(alarmEvent)
        Sink -->> WS: asFlux() 向各連線訂閱者分發
        WS ->> Frontend: 推送 WebSocket JSON 告警通知
    end
```

---

# 九、 集中式日誌與分散式追蹤架構 (Centralized Logging & Distributed Tracing)

本專案全面整合 **Micrometer Tracing (W3C Trace Context 規範)** 與 **Grafana Loki 3.0** 輕量級分散式日誌聚合平台，並在共用模組 `backend-common` 實作非同步環形緩衝日誌推送與敏感資料自動脫敏保護，兼顧排障效率、效能保護與機密安全：

```mermaid
sequenceDiagram
    autonumber
    actor Client as "客戶端 HTTP"
    participant GW as "Gateway (WebFlux)<br/>Port: 8000"
    participant TraceHook as "Reactor Context 傳播<br/>Hooks.enableAutomaticContextPropagation()"
    participant Feign as "OpenFeign 跨服務請求"
    participant Service as "業務微服務 (Spring MVC)<br/>Port: 8002-8008"
    participant AsyncPool as "ThreadPoolTaskExecutor<br/>ContextSnapshot TaskDecorator"
    participant Masker as "LogMaskingConverter<br/>(密碼/Token/卡號脫敏)"
    participant LokiAppender as "Loki4j Ring Buffer<br/>(4MB 非同步隊列)"
    participant Loki as "Grafana Loki 3.0<br/>Port: 3100"
    participant Grafana as "Grafana Explore<br/>Port: 3000"

    Client ->> GW: 1. 發送請求 (無 Trace 標頭或自訂標頭)
    GW ->> TraceHook: 2. 初始化 W3C traceparent (TraceId=4bf92f3577b34da6, SpanId=00f067aa0ba902b7)
    GW ->> Feign: 3. 轉發請求，注入 HTTP Header: traceparent
    Feign ->> Service: 4. 微服務接收請求，MDC 自動載入 traceId 與 spanId
    
    opt 非同步或排程任務 (@Async)
        Service ->> AsyncPool: 5. 提交 Runnable 任務
        AsyncPool ->> AsyncPool: 6. ContextSnapshot.captureAll().wrap() 跨執行緒拷貝 MDC
    end

    Service ->> Masker: 7. 印出包含敏感參數或例外之業務日誌
    Masker ->> Masker: 8. 正則脫敏 (password/token/Bearer/卡號轉為 ******)
    Masker ->> LokiAppender: 9. 傳送脫敏格式化日誌事件
    LokiAppender ->> LokiAppender: 10. 寫入 In-Memory 批次隊列 (100 筆 / 1000ms)
    
    critical 非阻塞非同步傳輸 (Non-blocking)
        LokiAppender -->> Loki: 11. 背景 HTTP 批次推送至 /loki/api/v1/push
    option Loki 伺服器離線或佇列滿載 (4MB)
        LokiAppender -->> LokiAppender: 12. 啟用 dropRateLimitedBatches 丟棄過載批次，降級保護 Console 輸出
    end

    Grafana ->> Loki: 13. LogQL 查詢日誌 (例: {app="backend-gateway"} |= "error")
    Grafana ->> Grafana: 14. 透過 DerivedFields 支援 TraceID 跨微服務全鏈路穿透跳轉
```

### 1. W3C 分散式鏈路追蹤 (Distributed Tracing with Micrometer & OTel Bridge)
- **W3C Trace Context 規範**：遵循 RFC 標準 `traceparent: 00-{traceId}-{spanId}-{flags}` 格式進行跨服務透傳，統一 Gateway、Feign Client 與微服務內部之全鏈路標識。
- **響應式 WebFlux 上下文傳播**：在 `backend-common` 的 `com.example.BackendArchitectureLab.Config.AsyncTraceContextConfig` 中於啟動階段透過 `reactor.core.publisher.Hooks.enableAutomaticContextPropagation()` 啟用 Reactor 與 ThreadLocal 自動雙向綁定，徹底解決 Spring Cloud Gateway 非阻塞調度時 TraceId 遺失之痛點。
- **非同步執行緒池上下文透傳 (`TaskDecorator`)**：針對 `@Async` 與自訂 `ThreadPoolTaskExecutor`，透過 `io.micrometer.context.ContextSnapshot.captureAll().wrap(runnable)` 在任務投遞瞬間快照父執行緒之 MDC 上下文，確保非同步背景執行緒與定時排程日誌維持相同的 `traceId` 與父子關聯 `spanId`。

### 2. Grafana Loki 3.0 集中式日誌聚合與低基數串流控制
- **輕量低資源消耗**：捨棄傳統 Elasticsearch / OpenSearch 龐大的全文倒排索引，Loki 採用 TSDB v13 儲存格式僅針對日誌元數據（Labels）建立微型索引，日誌本體壓縮存儲於檔案系統（或物件儲存），大幅降低 90% 以上之 CPU 與記憶體負擔。
- **嚴格限制低基數串流標籤 (Low-Cardinality Stream Labels)**：
  - **日誌串流標籤 (Stream Labels)**：嚴格限制為 `app=${APP_NAME},env=${ENV},level=%level`，避免高基數維度（如 user_id、ip 或 traceId）作為標籤壓垮 Loki 索引。
  - **訊息本體結構 (Message Payload)**：在日誌本體嵌入富文本維度，格式為 `traceId=%X{traceId:-} spanId=%X{spanId:-} logger=%logger thread=%thread %mask(%msg) %wEx`，兼顧 LogQL 高效過濾與全維度排障能力。

### 3. 敏感資料自動脫敏防禦 (Sensitive Data Masking)
- **全路徑自動脫敏 (`LogMaskingConverter`)**：繼承 Logback `CompositeConverter<ILoggingEvent>`，並註冊為 `%mask` 轉換規則，由 `com.example.BackendArchitectureLab.Util.LogMaskingConverter` 在日誌格式化輸出前動態執行預編譯正則過濾：
  - **JSON 憑證欄位**：`"password": "..."`、`"token": "..."`、`"secret": "..."`、`"apiKey": "..."` 自動替換為 `******`。
  - **URL 查詢與表單參數**：`password=...`、`accessToken=...` 等鍵值參數自動遮蔽。
  - **RFC 6750 Bearer Token**：支援標準與 URL-Safe Base64 特殊符號（包含 `+`、`/`、`=`、`-`、`_`），全自動替換為 `Bearer ******`。
  - **16 位銀行信用卡號**：符合 Luhn 演算法之 16 位純數字或帶分隔符卡號，自動遮蔽並保留末 4 碼（`****-****-****-XXXX`）。
- **控制台與集中儲存庫雙重加固 (CWE-532 防護)**：在 `logback-spring.xml` 中，Console 控制台與 Loki HTTP Appender 均全面包裹 `%mask(...)`，杜絕任何敏感機密在本地日誌或遠端 Loki 集中儲存庫產生明文洩漏風險。

### 4. 記憶體環形緩衝與防雪崩降級 (Buffer & Degradation Fallback)
- **非阻塞式非同步隊列 (Loki4j)**：
  - 緩衝區大小上限設定為 `sendQueueMaxBytes: 4194304` (4MB)。
  - 批次發送閥值為 `batchMaxItems: 100` 或逾時 `batchTimeoutMs: 1000`。
- **過載主動丟棄防崩潰 (`dropRateLimitedBatches`)**：當 Loki 服務端因網路中斷、維護或突發日誌洪峰造成 HTTP 推送超時時，Loki4j 會主動丟棄溢出之日誌批次，**保證主業務執行緒絕對不會被日誌 I/O 阻塞**，避免應用程式級聯式內存溢出 (OOM) 崩潰，並靜默回退由標準 Console 控制台輸出。
- **測試環境靜音保護**：`logback-spring.xml` 配置 `<springProfile name="!test">` 僅於非測試環境掛載 Loki Appender，而在 `<springProfile name="test">` 僅保留 Console 輸出，確保本地與 CI 單元測試執行時零外部網路連線重試開銷。

---

# 十、 品質保證 (Quality)、CI/CD 與 500 併發壓力測試

### 1. GitHub Actions CI 雙軌驗證
- **Java CI (Unit & Coverage)**：JDK 21 + `./mvnw test jacoco:check`，強制要求 **BUNDLE 覆蓋率 >= 80%**。
- **Testcontainers E2E CI**：使用 `./mvnw verify -Pintegration-test` 於乾淨容器環境（PostgreSQL 16, Kafka KRaft 7.6, Redis 7.2）自動執行分散式 SAGA 補償、快取指標流與 Redisson 併發鎖整合測試。
- **Python CI**：Python 3.11 + `ruff check` + `ruff format --check` + `pytest backend-ai-py`（28+ 測試）。
- **AI Code Review**：獨立之 `ai-review-trigger.yml` 與 `ai-review-trusted.yml` 提供自動化 PR 程式碼審查（支援 Gemini 3.8 Flash 最高優先級模型池、多層級降級防線與二維金鑰冷卻機制）。
- **映像檔建置**：Docker Buildx 多架構建置與 Docker Hub 自動推送。

#### 部署、驗證與維運文件

- [Portainer CI/CD 部署與回復](docs/portainer-cicd.md)：同主機映像標記、部署開關、Buildx 快取清理與回復步驟。
- [部署環境與網路設定](docs/deployment-env-and-network-guide.md)：容器命名、環境變數與服務連線設定。
- [效能檢查報告](docs/performance-review-report.md) 與 [壓力測試結果](stress-test/壓力測試結果.md)：測試條件、結果及限制；不同環境數字不可直接比較。
- [AI Review 規範](.github/AI_REVIEW.md) 與 [發布驗證](docs/ai-review-release-validation.md)：正式工具查證閘門及待驗收事項。
- [AI Review 漏洞證據查證](docs/ai-review-vulnerability-evidence.md)：CVE／GHSA 主張的來源與適用性判定。

### 2. 壓力測試套件 (`stress-test/`)：Grafana k6 (本機推薦) + Apache JMeter
- **CI/CD 與壓測邊界明確隔離**：CI 專注於單元測試與 Testcontainers 整合測試，極限高併發壓力測試則由本機腳本（`stress-test/`）手動觸發執行。
- **Grafana k6 超輕量零失真本機壓測（推薦）**：基於 Go 協程非同步架構（`stress-test/k6/`），500 併發僅需 ~25MB 記憶體，完全消除同機壓測時客戶端與 Spring Boot / 資料庫之間的 CPU/RAM 資源爭奪與假性延遲毛刺。支援一鍵執行腳本 `run-k6-stress.ps1`。
- **資料庫一鍵初始化**：`docker/postgres/init-dbs.sql` 一鍵建立 5 大獨立資料庫。
- **10 個 SQL 大量測試數據生成腳本**：包含 50,003 筆使用者、50,000 個專案、200,000 筆水質時序數據（具備 `ON CONFLICT` 冪等防重特性）。
- **4 大壓測場景 (`.jmx` 與 `.js`)**：
  - `test-iam`：高頻讀取（Login / Users Search / Role / Function）。
  - `test-competency`：80% 讀取 + 20% 寫入（Skill Search / Project Search / Personal Skill Add）。
  - `test-job`：80% 讀取 + 20% 寫入（Company Search / Job Search / Company Add）。
  - `test-alert`：水情時序數據與即時快取統計。
- **四象限階梯式執行腳本**：`run-k6-stress.ps1`、`run-with-cache.ps1` 與 `run-without-cache.ps1`，支援 **50（單機標準負載）/ 200（平臺執行緒飽和門檻）/ 500（極限過載壓測）** 併發階梯與 **Java 21 虛擬執行緒 vs 平臺執行緒** 交叉對比，自動統計 P50/P90/P95/P99 延遲並產出評估報告（詳見 `stress-test/壓力測試結果.md`）。

### 3. 程式碼規範 (Architecture Conventions)
- **建構子注入**：全面採用 Lombok `@RequiredArgsConstructor` + `private final`，生產程式碼嚴禁 `@Autowired` 欄位注入。
- **嚴格分層**：Mapper 僅限於 Service Impl 層使用；Service 介面一律回傳 Vo；Controller 嚴禁出現 JPA Entity。
- **禁止長路徑完全限定名稱 (FQN)**：原始碼檔案一律在頂部顯式 `import`，程式碼內部僅使用簡潔類別名稱 (Simple Name)。

---

# 十一、 重要設定與環境變數對照表 (.env.example)

根目錄 `.env.example` 涵蓋全系統所需之關鍵環境變數：

| 變數類別 | 環境變數名稱 | 預設 / 範例值 | 影響與配置用途 |
|---|---|---|---|
| **基礎網路** | `SERVER_PORT` | `8000` | Gateway 服務監聽埠號。 |
| | `APP_IN_DOCKER` | `false` | 若後端運行於 Docker 容器設為 `true`（Redis/Kafka 自動解析為容器名稱）。 |
| **PostgreSQL** | `POSTGRES_PORT` | `5432` | 資料庫對外埠號。 |
| | `POSTGRES_USER` / `PASSWORD` | `postgres` / `your_postgres_password` | 資料庫登入認證（Compose 預設回退 `verYs3cret`）。 |
| **Redis** | `REDIS_PORT` | `6379` | Redis 埠號。 |
| | `REDIS_PASSWORD` | `your_redis_password` | Redis 連線密碼。 |
| | `REDIS_CACHE_TTL_HOURS` | `1` | 快取預設存活時間（小時）。 |
| **Kafka** | `KAFKA_PORT` | `9092` | Kafka Broker 埠號。 |
| | `KAFKA_ADVERTISED_HOST` | `localhost` | Kafka Advertised Listener Host。 |
| **MinIO** | `MINIO_API_PORT` / `CONSOLE_PORT` | `9000` / `9001` | S3 API 與 Web 控制台埠號。 |
| | `MINIO_URL` | `http://localhost:9000` | 後端連線 MinIO 端點。 |
| | `MINIO_ACCESS_KEY` / `SECRET_KEY` | `minioadmin` / `your_minio_password` | MinIO 存取密鑰。 |
| **集中式日誌** | `LOKI_PORT` | `3100` | Grafana Loki HTTP 接收與查詢埠號（綁定 127.0.0.1 避免未授權曝露）。 |
| | `LOKI_URL` | `http://localhost:3100/loki/api/v1/push` | 微服務推送日誌至 Loki 之 API 端點。 |
| **可觀測性看板** | `GRAFANA_PORT` | `3000` | Grafana 視覺化看板 Web 介面埠號。 |
| | `GRAFANA_ADMIN_USER` | `admin` | Grafana 管理員登入帳號。 |
| | `GRAFANA_ADMIN_PASSWORD` | `change_this_grafana_password` | Grafana 管理員登入密碼（強制約束非預設安全密碼）。 |
| **JWT 安全** | `JWT_SECRET_USE` | `change_to_your_jwt_secret` | JWT 簽名金鑰（至少 256 bits）。 |
| | `JWT_EXPIRATION_MINUTES` | `1440` | JWT 有效期限（24 小時）。 |
| **外部 AI 金鑰** | `GEMINI_API_KEY` | `""` | Google Gemini API 金鑰（後端職缺分析預設優先高日額 `gemini-3.5-flash-lite` / `gemini-3.1-flash-lite` 並自動輪替 `gemini-4-hydrogen`、`gemini-helium`、`gemini-3.8-flash` 等子模型池；CI Code Review 預設優先 `gemini-4-hydrogen` → `gemini-helium` → `gemini-3.8-flash`）。 |
| | `GEMINI_MODELS` | `gemini-3.5-flash-lite,...` | 後端 Gemini 子模型輪替順序清單（支援 429 `Retry-After` 獨立冷卻與自動晉升）。 |
| | `DEEPSEEK_API_KEY` | `""` | DeepSeek API 金鑰 (`deepseek-v4-flash`)。 |
| | `GROQ_API_KEY` | `""` | Groq API 金鑰 (`llama-3.3-70b-versatile`)。 |
| | `GITHUB_MODELS_API_KEY` | `""` | GitHub Models API 金鑰 (`gpt-4o-mini`)。 |
| **社群 Bot** | `LINE_CHANNEL_SECRET` / `TOKEN` | `""` | LINE 通用 Channel Secret 與 Token。 |
| | `DISCORD_GF_TOKEN` / `DIARY_TOKEN`| `""` | Discord 女友與語音日記 Bot Token。 |
| **Python Sidecar** | `AI_PY_PORT` | `5001` | Python FastAPI 側車監聽埠號。 |
| | `WHISPER_MODEL_SIZE` | `large-v3-turbo` | Faster-Whisper 模型規格。 |
| | `WHISPER_DEVICE` | `cuda` (無 GPU 可設 `cpu`) | Whisper 推論裝置。 |
| | `GPT_SOVIT_URL` | `http://127.0.0.1:9880/tts` | GPT-SoVITS 語音合成端點。 |
| | `OLLAMA_BASE_URL` | `http://localhost:11434` | Ollama LLM 服務端點（模型 `gemma4:31b-cloud`）。 |
| **壓力測試** | `K6_BIN` | `k6` | Grafana k6 執行檔路徑（本機推薦壓測工具）。 |
| | `JMETER_BIN` | `C:\path\to\jmeter\bin\jmeter.bat` | Apache JMeter 執行檔路徑。 |

---

# 十二、 快速啟動指南 (Quick Start)

本專案支援**兩種部署與開發軌道**：
- **軌道一：本機開發與單模組除錯軌道（Local Dev Track）**：使用 `compose.yaml` 僅啟動資料庫與中間件，後端微服務於本機 IDE 或命令列依需求啟動。
- **軌道二：一鍵全微服務叢集原型軌道（Prototype Cluster Track）**：使用 `docker/compose/prototype.yaml` 一鍵啟動全套 7 個微服務容器、Python AI 側車及全套基礎設施，快速體驗完整系統。

---

### 軌道一：本機開發與單模組除錯軌道 (Local Dev Track)

#### 步驟 0：環境變數設定
```bash
cp .env.example .env
# 編輯 .env 填入各項 API Key 與資料庫密碼
```

#### 步驟 1：啟動 Docker 基礎設施
```bash
docker compose -f compose.yaml up -d
```
> 初始化會自動執行 `docker/postgres/init-dbs.sql` 建立 5 個微服務獨立資料庫，並同步啟動 Redis、Kafka、MinIO 以及 Grafana Loki (Port 3100) 與 Grafana (Port 3000)。

#### 步驟 2：啟動 Python AI 側車服務
```bash
conda env create -f backend-ai-py/environment.yml  # 首次建立環境
conda run -n backend-ai-py uvicorn main:app --port 5001
```

#### 步驟 3：啟動 Java 後端微服務
依序在獨立終端機啟動微服務（IAM 優先啟動以建立權限字典，Gateway 最後啟動）：
```bash
./mvnw spring-boot:run -pl backend-iam-service
./mvnw spring-boot:run -pl backend-competency-service
./mvnw spring-boot:run -pl backend-job-service
./mvnw spring-boot:run -pl backend-external-api-service
./mvnw spring-boot:run -pl backend-alert-service
./mvnw spring-boot:run -pl backend-gateway
```

---

### 軌道二：一鍵全微服務叢集原型軌道 (Prototype Cluster Track)

適合快速原型驗證或不需要在本機配置 Java 21 / Conda 開發環境的場景：

#### 步驟 1：環境設定與一鍵建置啟動
```bash
cp .env.example .env
docker compose --project-directory . -f docker/compose/prototype.yaml up -d --build
```
> 該命令將自動編譯並啟動全部 7 個微服務映像檔（含 6 個 Java 服務與 1 個 Python FastAPI 側車），並自帶健康檢查與啟動相依順序（PostgreSQL/Redis/Kafka 就緒 -> IAM/AI-PY 啟動 -> 業務服務 -> Gateway）。各服務於啟動時自動透過 Liquibase 執行 Schema 遷移與校驗。

#### 步驟 2：檢視叢集狀態
```bash
docker compose --project-directory . -f docker/compose/prototype.yaml ps
```

---

### 步驟 4：存取 OpenAPI / Swagger UI
開啟瀏覽器訪問 Gateway 聚合文檔：
- **Swagger UI**：`http://localhost:8000/swagger-ui/index.html`
- **OpenAPI 聚合 JSON**：`http://localhost:8000/v3/api-docs-merged`

### 步驟 5：存取 Grafana 集中日誌與指標看板
開啟瀏覽器訪問 Grafana 控制台（預設帳號與密碼依 `.env` 設定）：
- **Grafana Web 介面**：`http://localhost:3000`
- **Loki 日誌檢索 (Explore)**：系統已透過 Docker Provisioning 自動掛載 Loki 與 Prometheus 資料來源。可在 Explore 介面直接輸入 LogQL 查詢（如 `{app="backend-gateway"}` 或 `{level="ERROR"}`），並支援點擊日誌中自動解析出的 `TraceID` 直接跳轉關聯所有微服務的跨節點呼叫鏈路。

---

# 十三、 常見問題排除 (Troubleshooting)

### 1. Kafka 連線失敗 (`Connection could not be established`)
- **本機執行**：確認 `.env` 設定 `KAFKA_ADVERTISED_HOST=localhost`。
- **Docker 容器內執行**：設定 `APP_IN_DOCKER=true`，系統將自動切換為 `kafka:9092`。

### 2. Redis 連線逾時或認證失敗
- 檢查 `compose.yaml` 與 `application.yml` 的密碼配置是否一致。
- 透過容器命令驗證連線：`docker exec -it redis_container redis-cli ping`（預期回傳 `PONG`）。

### 3. PostgreSQL 資料庫不存在 (`database "xxx" does not exist`)
- 若非透過 Docker Compose 首次啟動，請從專案根目錄手動執行 `docker/postgres/init-dbs.sql` 建立 5 個獨立 Database：
  ```bash
  docker exec -i postgres_db_backend psql -U postgres < docker/postgres/init-dbs.sql
  ```

### 4. WebSocket 連線失敗 (`ws://localhost:8000/ws/alarm`)
- 若透過反向代理，請確保 Nginx 配置了 `Upgrade` 與 `Connection "upgrade"` 標頭。
- 確認 `backend-alert-service` 正常運作且 Kafka Broker 可達。

### 5. Loki 集中日誌連線超時或 Grafana 找不到日誌
- **日誌推送逾時**：若未啟動 Docker Compose 中的 Loki 服務（`port 3100`），微服務內部之 Loki4j 環形緩衝區將自動啟用 `dropRateLimitedBatches` 丟棄溢出日誌，並靜默回退至 Console 控制台輸出，保證絕不阻塞業務線程。可透過 `docker compose ps` 確認 Loki 容器運作狀態。
- **Grafana 數據來源檢驗**：進入 Grafana `Connections -> Data sources -> Loki`，點擊 `Save & test` 確認顯示 `Data source is working`。

---

# 十四、 開發藍圖與驗證狀態 (Roadmap & Status)

### Infrastructure & Operations
- [x] Prometheus Metrics (`/actuator/prometheus` 全微服務標準整合)
- [x] Grafana 儀表板整合支援 (預置 Provisioning 資料來源)
- [x] Docker Compose 一鍵啟動環境 (PostgreSQL, Redis, Kafka, MinIO, Loki, Grafana)
- [x] Centralized Logging (Grafana Loki 3.0 + Loki4j Async Ring Buffer)
- [x] Distributed Tracing (Micrometer Tracing + OpenTelemetry Bridge + W3C Trace Context)
- [x] Log Sensitive Data Masking (LogMaskingConverter 敏感資料脫敏防護)
- [x] Liquibase 宣告式資料庫版本控制 (5 個微服務獨立 Changelog 遷移治理，hibernate validate)
- [x] Prototype Cluster Deployment (`docker/compose/prototype.yaml` 7 服務全微服務原型環境一鍵拉起)
- [x] GitLab CI 多階段管線整合 (`.gitlab-ci.yml` 靜態分析、單元測試、建置驗證)

### Architecture & Distributed Patterns
- [x] Transactional Outbox Pattern (`compensation_outbox_event`、`meal_line_notification_outbox`、`operational_incident_outbox`)
- [x] Redisson Distributed Mutex Lock (六層快取防穿透)
- [x] Lease-based Fencing Token 租約控制與 CAS 狀態機
- [x] SAGA 分散式事務補償與自動還原閉環（`ExternalSyncServiceImpl` 外部同步轉接器預設停用，待接收端契約定案後啟用）
- [x] Event-Driven Architecture & Operational Incident Inbox (Kafka 雙死信佇列 `socketSend.DLT`／`cache-stats.DLT` 原始位元組隔離與跨服務維運收件匣)
- [x] Optimistic Locking 併發控制 (`@Version` 樂觀鎖版本防護，`User`、`Project` 與 `BotConfig` 核心聚合根)
- [x] Resilience4j 四層故障域斷路隔離 (一般業務 `10s`、側車對話 `70s`、雲端模型池 `180s`、側車語音 `310s` + `GatewayFallbackController`)
- [x] Near-Cache & Fail-Closed 授權防雪崩 (Caffeine 本機快取 + `PermissionFeignConfig` 短逾時預算)

### Quality & Benchmark
- [x] Unit Test + JaCoCo Coverage Check (BUNDLE >= 80%，核心業務 Service／Exception／AOP 納入計量)
- [x] Testcontainers 端到端整合測試 (PostgreSQL 16, Kafka KRaft, Redis 7 共享容器)
- [x] Toxiproxy 確定性混沌工程驗證 (`CompensationChaosIT`：Outbox 租約過期搶佔、陳舊 Worker Fencing Token 拒絕、PostgreSQL 網路斷線與恢復)
- [x] Pre-commit 本地確定性規範守門防線 (`check_local.py` 強制 0 違規，含禁 Inbound VO、禁 RPC 動詞路由、禁外部 HTTP 無逾時、禁 Service 無界查詢)
- [x] Grafana k6（主基準，另附 JMeter 腳本）50/200/500 階梯式單機壓測與四象限對照（60 組 HTTP 錯誤率 0.00%，高併發單機延遲超出嚴格 SLO threshold 門檻已如實記錄於報告）
- [x] GitHub Actions 雙軌 CI + AI Code Review

### AI Integration
- [x] Faster-Whisper / SenseVoice 語音辨識（按需啟動純內部側車，經 Java JWT 門面存取；通用端點支援雙向單次有條件備援並回傳 `engineUsed`/`degraded`，指定引擎 Fail-Fast）
- [x] GPT-SoVITS / Sherpa-ONNX 語音合成 (TTS) 與受保護參考聲紋管理
- [x] PyAnnote 語者分離 Conda 獨立子進程隔離（含剩餘時間預算與逾時強制終止程序樹清理）
- [x] Java 記憶體態 `AiModelPool` 動態模型池（支援 `Retry-After` 冷卻、成功晉升、暫時錯誤快速降級與池層總 deadline 動態收緊單次 HTTP 逾時）
- [x] LINE / Discord 雙平台智慧助理與語音串流（短交易保存輸入與結果，外部 AI/TTS/推播移出資料庫交易）
- [x] AI Code Review 二維金鑰冷卻機制與模型池
- [ ] Milvus 向量檢索與 RAG 知識庫整合
