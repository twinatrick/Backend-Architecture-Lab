#!/bin/sh
# 必須以「DAEMON_LOCK_MODE=模式 . scripts/ci/acquire_daemon_lock.sh」載入，讓鎖涵蓋整個 CI shell。
# 此掛載點與 M8 專案同一檔案系統；缺少掛載時拒絕執行，不能退回容器根目錄。
DAEMON_LOCK_DIRECTORY=/gitlab-maintenance-locks
DAEMON_LOCK_MODE=${DAEMON_LOCK_MODE:-build}
case "$DAEMON_LOCK_MODE" in
    build|integration|deploy|cleanup) ;;
    *) echo "未知的 Docker 互斥模式，拒絕執行" >&2; exit 75 ;;
esac
if [ ! -d "$DAEMON_LOCK_DIRECTORY" ] || [ -L "$DAEMON_LOCK_DIRECTORY" ] ||
    [ "$(cat "$DAEMON_LOCK_DIRECTORY/.contract" 2>/dev/null)" != "m8-project-filesystem-lock-v1" ]; then
    echo "缺少已驗證的主機互斥掛載，拒絕執行 Docker 工作" >&2
    exit 75
fi
command -v flock >/dev/null 2>&1 || { echo "缺少 flock，拒絕執行" >&2; exit 75; }
exec 9>"$DAEMON_LOCK_DIRECTORY/docker-daemon.lock"
flock -x -w 600 9 || { echo "等待主機 Docker 互斥鎖逾時" >&2; exit 75; }

# 清理與部署既有映像仍可在高水位執行；只阻擋新的高耗空間建置與整合測試。
case "$DAEMON_LOCK_MODE" in
    build|integration)
        DAEMON_DISK_PERCENT=$(df -P "$DAEMON_LOCK_DIRECTORY" | awk 'NR == 2 {gsub(/%/, "", $5); print $5}')
        case "$DAEMON_DISK_PERCENT" in
            ''|*[!0-9]*) echo "無法確認主機剩餘容量，拒絕建置" >&2; exit 75 ;;
        esac
        if [ "$DAEMON_DISK_PERCENT" -ge 90 ]; then
            echo "主機磁碟使用率 ${DAEMON_DISK_PERCENT}%，拒絕開始新的高耗空間工作" >&2
            exit 75
        fi
        ;;
esac
echo "已取得主機 Docker 互斥鎖（$DAEMON_LOCK_MODE）"
