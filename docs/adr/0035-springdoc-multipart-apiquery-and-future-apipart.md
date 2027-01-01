# Springdoc Multipart `@ApiQuery` 契約對齊與未來 `@ApiPart` 語意分離演進

狀態：accepted（2026-12-22；方案 A 已實作於 `backend-common`，方案 B 記錄為未來優化方案）。

## 背景與問題根因

依 [ADR 0018](0018-api-parameter-swagger-contract-and-restful-governance.md) 與《開發規範.md》§3.1，專案所有 Controller 查詢與表單參數統一透過 `com.example.BackendArchitectureLab.Annotation.OpenApi.ApiQuery` 宣告，執行期由 `com.example.BackendArchitectureLab.Config.ApiQueryArgumentResolver` 解析：
- 當參數型別為 `MultipartFile` 時，`ApiQueryArgumentResolver` 會透過 `MultipartRequest.getFile(name)` 讀取 `multipart/form-data` 檔案分塊並執行必填檢查。
- 然而，`ApiQuery` 註解本身固定標註了 `@Parameter(in = ParameterIn.QUERY)`。Springdoc 在產出 OpenAPI 3 規格時，會將標註 `@ApiQuery` 的 `MultipartFile` 參數誤歸類至 `operation.parameters`（`in: "query"`、`type: "string"`、`format: "binary"`），而非 `requestBody.content["multipart/form-data"].schema.properties`。
- 此契約落差使 Swagger UI 將上傳檔案渲染為 URL 查詢區段的檔案欄位，並在點擊 `Execute` 時觸發前端表單校驗阻擋或無法以標準 `multipart/form-data` RequestBody 送出檔案（影響 `com.example.BackendArchitectureLab.Controller.CatalogCheckController`、`com.example.BackendArchitectureLab.Controller.LearnController`、`com.example.BackendArchitectureLab.Controller.SttController` 及 `com.example.BackendArchitectureLab.Controller.TtsRefAudioController`）。

## 決策：本次採納方案 A（Springdoc `GlobalOperationCustomizer` 自動轉掛載）

在不變更既有 Controller 簽名、執行期參數解析器與靜態規範檢查器的最小侵入原則下，於 `com.example.BackendArchitectureLab.Config.SpringdocConfig` 新增 `multipartApiQueryCustomizer()`（回傳 `GlobalOperationCustomizer`，使其同時套用至預設 `/v3/api-docs` 與 Swagger UI 載入之 `GroupedOpenApi` `/v3/api-docs/BackendArchitectureLab`）：

1. **與執行期解析器完全一致的識別規則**：掃描 `HandlerMethod` 中同時標註 `@ApiQuery` 且型別相容於 `MultipartFile` 的參數，依 `ApiQueryArgumentResolver` 相同優先序（`apiQuery.name()` → `MethodParameter.getParameterName()` → 反射參數名）解析欄位名稱。
2. **移除錯置之 Query 參數**：自 `operation.parameters` 移除同名且 `in == "query"` 的錯置參數；若移除後 `parameters` 為空則設為 `null`，避免輸出冗餘空陣列；非 `MultipartFile` 的一般 `@ApiQuery` 查詢參數（如 `priceType`、`language`、`channel`）維持 `in: "query"` 不變。
3. **掛載標準 `multipart/form-data` RequestBody**：自動建立或合併 `operation.requestBody.content["multipart/form-data"].schema`（`type: "object"`），為每個檔案參數寫入 `type: "string"`、`format: "binary"` 與 `description`；當 `apiQuery.required() == true` 時，同步將欄位名稱加入 `schema.required` 並標記 `requestBody.required = true`。

此方案使 OpenAPI 規格與 `ApiQueryArgumentResolver` 執行期行為 100% 對齊，所有既有微服務的上傳端點於 Swagger UI 均可直接透過 `multipart/form-data` RequestBody 選檔與送出請求。

## 未來優化方案：方案 B（新增專屬 `@ApiPart` 複合註解實現語意分離）

雖然方案 A 消除了現階段 OpenAPI 與執行期的落差，但長期而言以 `@ApiQuery` 同時承載「URL 查詢字串參數」與「Multipart 表單分塊」仍存在語意混用，且目前 `ApiQueryArgumentResolver` 僅支援單一 `MultipartFile`，尚未涵蓋多檔上傳（`List<MultipartFile>`／`MultipartFile[]`）或同一 Multipart 請求內附帶結構化 JSON Part 的場景。

未來進行 OpenAPI 複合註解體系演進時，規劃採行方案 B：

1. **新增 `com.example.BackendArchitectureLab.Annotation.OpenApi.ApiPart` 複合註解**：專責描述 `multipart/form-data` 分塊（支援單檔 `MultipartFile`、多檔集合／陣列及結構化 DTO Part），不再標註 `@Parameter(in = ParameterIn.QUERY)`。

```java
package com.example.BackendArchitectureLab.Annotation.OpenApi;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface ApiPart {

    String name() default "";

    boolean required() default true;

    String description();
}
```

2. **新增 `com.example.BackendArchitectureLab.Config.ApiPartArgumentResolver`**：於 `com.example.BackendArchitectureLab.Config.ApiResolverWebMvcConfig` 註冊，統一支援單檔、多檔（`MultipartRequest.getFiles(name)`）與 JSON Part 反序列化及 Bean Validation 校驗，並將 `ApiQueryArgumentResolver` 收斂回純查詢參數職責。
3. **規範與靜態檢查器同步升版**：經架構治理程序核准後，於《開發規範.md》§3.1 增列 `@ApiPart`（禁止直接使用原生 `@RequestPart`），同步更新 `.github/ai-review/` 檢查規則以納管 `@ApiPart` 契約。
4. **平滑遷移與清理**：將 `CatalogCheckController`、`LearnController`、`SttController`、`TtsRefAudioController` 與 `MealController` 的 Multipart 端點統一遷移至 `@ApiPart` 後，即可移除 `ApiQueryArgumentResolver` 中的 `MultipartFile` 分支與 `SpringdocConfig.multipartApiQueryCustomizer()` 過渡轉掛載邏輯。
