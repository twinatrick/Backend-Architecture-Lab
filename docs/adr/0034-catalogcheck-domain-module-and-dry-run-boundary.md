# CatalogCheck 業務邊界、既有服務承接與雙軌乾跑規範對齊

狀態：accepted（2026-12-20，經 Design Review 與使用者正式裁決修訂：併入既有 `backend-external-api-service`、對齊專案既有工程規範）。

CatalogCheck 是商品目錄價格乾跑預檢領域，不是正式商品匯入、職缺管理、認證或共用底層工具。初版曾評估新增獨立微服務模組，但在完整檢視專案 CI／Docker 建置契約、Portainer 叢集拓撲、雙軌實體獲取標準（《開發規範.md》§6.2）、Liquibase YAML 遷移規範（§8.1）及共用例外／安全契約後，為避免因單一業務功能連動修改全站部署拓撲、檢查器或 `backend-common` 共用契約，比照既有 [ADR 0032](0032-personal-meals-and-private-media-boundary.md) 由既有業務服務承接獨立個人領域的做法，決定將 CatalogCheck 整合於 `backend-external-api-service`。

資料與授權邊界維持嚴格隔離：
- 資料表 `catalog_check_batch` 與 `catalog_check_issue` 由 `backend-external-api-service` 以標準 YAML Liquibase 增量檔 `db.changelog-0007-catalog-check.yaml` 獨占管理，不跨模組存取其他服務資料庫。
- 權限節點採用三層結構 `ExternalApi / CatalogCheck / View` 與 `ExternalApi / CatalogCheck / Edit`，於 `com.example.BackendArchitectureLab.Service.Impl.InitAndCheckService` 註冊字典，僅綁定管理員與專用展示角色，不擴大預設 `user` 角色權限。
- 資源擁有權透過 `com.example.BackendArchitectureLab.Service.Impl.CatalogCheckCurrentUserService` 解析目前登入者 UUID，並於 `CatalogCheckBatchRepository` 強制以 `ownerId` 過濾；僅有功能權限無法讀取或檢索他人報告（單筆查詢對不存在或非本人一致回 `404`）。

對齊專案既有規範的介面與共用契約決策：
- 除建立乾跑報告（`POST /catalog-checks`）與單筆查詢（`GET /catalog-checks/{id}`）外，依《開發規範.md》§6.2 雙軌實體獲取標準提供本人範圍的分頁檢索（`POST /catalog-checks/search`）與游標分塊 SSE 串流（`GET /catalog-checks/stream`），不修改靜態規範檢查器白名單；Gateway 同步配置串流無熔斷路由與一般熔斷路由。
- 100% 沿用 `backend-common` 既有 `JwtSecurityConfig`、`GlobalExceptionHandler`、`AppException`、`ResponseType`、`ApiQuery`／`ApiPath`／`ApiBody` 解析器、`SearchSortPolicy` 與 `TransactionExecutor`，不在業務層重造 `SecurityFilterChain` 或專屬 `@RestControllerAdvice`。
- 由於 `backend-external-api-service` 全域 multipart 上限須保留 `50MB` 供語音與餐點照片使用，CatalogCheck 的單檔 `1 MiB`、單次請求 `3 MiB` 與單檔 `500` 筆上限由 `com.example.BackendArchitectureLab.Util.CatalogCsvReader` 強制執行並回傳 `413`。

本領域只產生乾跑預檢報告，不更新來源或正式商品。報告與問題明細於同一交易保存，保留當次 `priceType`、`ruleVersion` 與 `warningThreshold`，不保存完整原始 CSV。本次驗收限定本機原創合成資料，不宣稱已具備正式營運的資料保留、刪除或託管能力。術語定義見 [CONTEXT.md](../../CONTEXT.md)。
