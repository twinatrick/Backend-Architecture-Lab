# 0036. 附證據之非聚合根入口分類與模組感知靜態呼叫端查證

日期：2026-12-28

## 狀態

已核准（演進並補充 [ADR 0016](0016-dual-rail-retrieval-and-eradication-of-unpaginated-endpoints.md) §5 與 [ADR 0030](0030-resolved-callers-and-separated-source-budget.md) 之查證邊界）

## 背景與問題

隨著微服務邊界收斂與跨服務韌性治理推進，受信任架構審查門禁（Trusted Architecture Gate）在兩個確定性查證環節浮現模型與真實架構責任不一致的問題：

1. **雙軌獲取義務（`POST /search` + `GET /stream`）的責任單位與永久豁免風險**：
   ADR 0016 將雙軌獲取標準限定於「全域聚合根實體」，早期實作以平面類別白名單 `NON_AGGREGATE_CONTROLLERS` 同時跳過「缺少雙軌檢查」與「禁止無分頁集合端點檢查」。當系統新增純同步推論門面（如 `com.example.BackendArchitectureLab.Controller.AiController`）或與公開查詢端點分離的內部事件回報入口（如 `com.example.BackendArchitectureLab.Controller.OperationalIncidentInternalController`，其公開雙軌清單由同服務 `com.example.BackendArchitectureLab.Controller.OperationalIncidentController` 提供）時：
   - 若把雙軌義務綁定在每一個 `*Controller` 類別上，會迫使無狀態推論或內部寫入入口暴露無業務語意的查詢表面；
   - 反之，若僅把類別名稱塞入平面排除名單且一併跳過無分頁集合檢查，該入口日後一旦偷加無界 `List<*Vo>` 端點便會永久漏檢。
2. **多微服務單一儲存庫（Monorepo）下的固定 Commit SHA Repository 呼叫端查證邊界**：
   ADR 0030 為確保零誤殺死代碼，規定跨檔存在重複型別宣告、同名方法重載或非簡單變數引數時一律保守退回 `INCONCLUSIVE`（觸發 `REVIEW_INCOMPLETE` 阻擋）。然而在本專案的多微服務 Maven 結構中：
   - 兩個獨立微服務（如 `backend-competency-service` 與 `backend-external-api-service`）各自擁有本地交易 Outbox 資料表與同套件名稱的 `OperationalIncidentOutboxRepository`，彼此在 Maven 編譯期完全隔離，卻因全倉扁平名稱掃描而被判為型別碰撞；
   - Spring Data JPA 常見的無歧義分頁重載（如 `(UUID)` 與 `(UUID, Pageable)`）以及傳入字串常值（如 `"OPEN"`）或標準分頁工廠（如 `PageRequest.of(...)`）的呼叫，均因首版僅接受唯一方法名與純變數引數而無法完成靜態證明。

## 考慮選項

### 議題一：雙軌獲取義務與非聚合根入口治理
- **選項 A（採用）**：雙軌義務以「持久化聚合根資源與全域清單查詢責任」為單位；非聚合根／純命令／內部回報入口須以結構化證據登錄（載明角色、所屬資源、對應公開清單負責 Controller 與理由），且**持續接受無分頁集合查詢檢查（`RULE_FORBIDDEN_GETALL_ENDPOINT`）**。
- **選項 B**：要求每一個 `*Controller`（含純推論與 `/inner` 事件回報）一律實作 `/search` 與 `/stream`。
- **選項 C**：維持平面類別名稱白名單，名單內完全跳過所有雙軌與無界清單檢查。

### 議題二：固定版本 Repository 呼叫端靜態查證擴充
- **選項 A（採用）**：在維持固定 Head SHA 快照與 fail-closed 原則下，依 Maven 微服務模組與 `backend-common` 共享邊界解析同模組接收者型別、支援引數型別唯一匹配的無歧義方法重載，並辨識基本常值與受限 Spring Data 靜態工廠型別（`PageRequest.of`、`Pageable.ofSize`/`unpaged`、`Sort.by`/`unsorted`）；其餘歧義一律維持 `INCONCLUSIVE`。
- **選項 B**：維持全倉扁平唯一名稱與零重載限制，每次新增跨服務同模式 Repository 或分頁重載皆改走人工裁定帳本。

## 決策

1. **證據綁定之入口分類與持續有界檢查**：
   - `NON_AGGREGATE_CONTROLLER_CLASSIFICATIONS` 必須為每一筆非聚合根 Controller 完整記錄 `role`、`resource`、`list_owner_controller` 與 `reason`；缺少結構化證據者不得免除 `RULE_MISSING_DUAL_RAIL_RETRIEVAL`。
   - 原先暫置於非聚合根名單但實際屬於持久化資源清單的舊入口（`DiaryController`、`UsageController`）移回 `PENDING_DUAL_RAIL_MIGRATION` 燃盡列管，待雙軌重構完成即清空。
   - `check_forbidden_getall_endpoints` 不再整批豁免已分類的非聚合根入口：任何純命令、推論或內部事件接收入口一旦新增無分頁 `*Vo` 集合查詢端點，立即以 `RULE_FORBIDDEN_GETALL_ENDPOINT` 阻擋。
   - 新增雙軌規則確定性查證器（`DualRailRuleInspector`），對完整解析且證據齊備之非聚合根入口或雙軌齊備之聚合根入口提供可重現的合規／違規判定。
2. **模組感知與無歧義重載之靜態呼叫端解析**：
   - 當目標 `Repository` 位於明確定義的獨立微服務模組（`SERVICE_MODULES`）時，接收者型別唯一性與呼叫端搜尋收斂至「同一微服務模組 + 共享模組 `backend-common`」；若 `backend-common` 存在同完全限定名稱衝突，或路徑不屬於已知獨立微服務模組，維持 `INCONCLUSIVE`。
   - 當 `Repository` 介面存在同名重載方法時，僅在所有重載皆為明確抽象方法（無 `default`、無泛型型別參數、無 varargs、無重複參數型別組）且生產呼叫端的接收者與每一引數型別**唯一匹配目標重載簽名、不同時相容於任何其他重載**時，始認定該重載具備已解析生產呼叫端。
   - 引數型別推導在不執行任意運算式求值的前提下，除既有方法參數與單次初始化局部變數外，僅擴充辨識字串／布林／十進位整數常值，以及明確匯入 `org.springframework.data.domain` 之 `PageRequest.of(...)`（可賦值予 `Pageable`）、`Pageable.ofSize(...)`/`unpaged()` 與 `Sort.by(...)`/`unsorted()`；`null`、未知方法呼叫與跨型別隱式轉換仍一律拒絕。

## 後果與影響

- **正面影響**：消除無狀態推論與內部事件回報入口被迫偽造查詢 API 的反模式，同時堵住「一旦列入非聚合根白名單即可偷加無界 `List` 端點」的治理漏洞；跨微服務獨立 Outbox Repository 與標準 Spring Data 分頁重載可在固定 Head SHA 下獲得確定性證明，大幅降低假性 `REVIEW_INCOMPLETE` 噪音。
- **負面影響與限制**：門禁規則與靜態解析器需維護獨立微服務模組清單與結構化分類表；複雜鏈式 Builder、自訂工廠方法或含 `null` 引數的重載呼叫仍會保守退回 `INCONCLUSIVE` 交由人工裁定。
