# GitLab 主機容量門禁與 Docker 互斥

## 適用範圍

僅適用 M8 的 GitLab CI，不修改 GitHub Actions、Runner hooks 或業務設定。
Testcontainers、映像建置、部署及建置後快取整理，與主機映像清理器共用
`/gitlab-maintenance-locks/docker-daemon.lock`；既有 resource_group 保留。

## 主機前置條件

由主機管理端備份 Runner 設定後，新增以下 bind mount，不覆蓋其他 volumes：

```text
/home/workSpace/gitlab/maintenance/state/ci-locks:/gitlab-maintenance-locks:rw
```

主機端須先確認此目錄與 `/home/workSpace/gitlab` 位於同一檔案系統，並建立
`.contract`，內容為 `m8-project-filesystem-lock-v1`。鎖檔不可在執行期間替換或刪除。
缺少掛載、標記、flock 或容量資訊時拒絕工作，不能退回檢查容器根目錄。

## 行為與上線順序

1. 先部署主機鎖目錄及 Runner 掛載；Runner 自動重讀設定，不重啟後端或 Docker。
2. 依倉庫既有測試、規範檢查與 PR 流程合併此變更，不直接推送主分支。
3. 主機清理器核對 GitLab 主分支與尚未完成流水線使用的 CI／守衛檔案雜湊。
   舊版未帶互斥的流水線仍存在時，不得開始映像刪除。
4. CI 取得排他鎖後，建置／整合測試讀取主機 bind mount 的 `df -P`；使用率
   大於或等於 90% 時以 75 結束，不開始高耗空間工作，也不取消其他既有工作。
5. 部署與快取清理仍取得鎖，但不受 90% 建置門檻阻擋。after_script 是另一個
   shell，因此必須重新取鎖；鎖等待上限為 600 秒。

CI shell 結束後由核心釋放檔案鎖。已開始的工作不因容量上升遭終止。
尚待部署的流水線 SHA 也由清理器列為保護版本。其他人工 Docker 管理操作亦應
遵守同一把鎖；這不是對既有 privileged Runner 的安全隔離。

## 驗證與回復

`python scripts/test_daemon_guard.py` 驗證門檻、缺少掛載、跨程序互斥與 CI 契約；
原 Portainer 替身測試維持執行。完整 Maven 與規範檢查仍遵守 AGENTS.md。

回復時先停用主機映像自動清理，再透過 PR 回復 CI；未停用清理前不可移除互斥。
不刪除資料卷、備份或救援映像，不以本變更授權 GitLab 停機。
