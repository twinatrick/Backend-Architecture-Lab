# 0034. 微服務錯誤邊界隔離與領域例外分類

日期：2026-12-21

## 脈絡

原先 `com.example.BackendArchitectureLab.Exception.GlobalExceptionHandler` 以 catch-all `Exception.class` 將多個 Spring MVC 框架輸入錯誤、缺少標頭／參數、方法級驗證失敗與資料庫樂觀鎖／唯一鍵衝突吞為 HTTP 500，並以硬編碼字串 `"Name already exists".equals(message)` 將特定 `IllegalArgumentException` 轉為 409，其餘百餘處查無資源與資源衝突皆回傳 400 `VALIDATION_ERROR`。此外，微服務間 Feign 呼叫與 Gateway 上游連線失敗若直接透傳下游 4xx 或映射為 404，會使呼叫端混淆「自身請求參數有誤」與「上游依賴服務故障或契約不一致」。

主要替代方案有二：
1. **明確領域例外階層＋微服務邊界錯誤隔離**：建立語意化例外型別表達 404／409，移除訊息字串比對；跨服務 Feign 僅在呼叫端明確辨識為業務前置條件（例如使用者不存在）時顯式轉譯為領域例外，未分類下游錯誤一律視為上游依賴異常（502／503）。
2. **全域透傳 Feign 下游 4xx 狀態碼與回應主體**：實作較短，但會將內部微服務路徑、驗證細節與憑證狀態直接暴露給外部客戶端，並使服務間耦合於下游錯誤格式。

## 決策

採方案 1：

1. **領域例外型別化**：於 `backend-common` 新增 `com.example.BackendArchitectureLab.Exception.ResourceNotFoundException`（404 `NOT_FOUND`）與 `com.example.BackendArchitectureLab.Exception.ResourceConflictException`（409 `RESOURCE_CONFLICT`／`DUPLICATE_NAME`），移除 `GlobalExceptionHandler` 與 `GatewayErrorHandler` 中的例外訊息字串比對；`IllegalArgumentException` 僅保留予真實的輸入參數與跨欄位格式／歸屬驗證（400 `VALIDATION_ERROR`）。
2. **框架與資料層語意邊界**：補齊 Spring MVC 參數綁定／驗證／路由查無（400／404／405／406／413／415）、Spring Security 認證／授權（401／403）與樂觀鎖併發衝突（409 `CONCURRENT_MODIFICATION`）。針對 `DataIntegrityViolationException`，僅在因果鏈確認為唯一鍵衝突（Hibernate `ConstraintKind.UNIQUE` 或 SQLState `23505`）時回傳 409，非唯一鍵之完整性錯誤（如 `NOT NULL`、長度溢位、檢查約束）維持記錄錯誤並回傳安全 500，不洩漏資料表與 SQL 細節。
3. **跨服務 Feign 與 Gateway 錯誤隔離**：禁止 `GlobalExceptionHandler` 全域盲透傳下游 Feign 4xx 或原始 body。呼叫端可預期之業務查無（如 `UserServiceFeignClient` 驗證使用者存在性）須於 Service 顯式轉譯為領域例外；未顯式轉譯之連線拒絕／逾時映射為 503 `UPSTREAM_UNAVAILABLE`，其餘非預期下游回應映射為 502 `UPSTREAM_ERROR`；Gateway 對上游 `ConnectException` 統一回傳 502 `UPSTREAM_UNAVAILABLE`。

## 後果

- 外部 API 能穩定區分輸入驗證錯誤（400）、未認證／無權限（401／403）、資源不存在（404）、重複或併發衝突（409）與上游依賴故障（502／503）。
- 新增或修改業務邏輯時，開發者必須依語意選擇 `ResourceNotFoundException`、`ResourceConflictException`、`AccessDeniedException` 或 `IllegalArgumentException`，不得再依賴例外訊息文字觸發特定 HTTP 狀態碼。
- 跨微服務新增 Feign 呼叫時，若需向前端反映特定業務錯誤，必須在呼叫端明確捕獲並轉譯，未轉譯者將以 502／503 呈現並記錄告警日誌。
