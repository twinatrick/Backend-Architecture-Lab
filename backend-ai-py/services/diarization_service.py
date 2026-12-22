import json
import logging
import os
import subprocess
import threading
import time
from typing import Any

from config import settings
from services.stt_exceptions import SttTimeoutError

logger = logging.getLogger(__name__)


def _resolve_conda_python(env_name: str) -> str:
    """透過 conda env list --json 動態解析指定環境的 python.exe 路徑。"""
    try:
        res = subprocess.run(
            ["conda", "env", "list", "--json"],
            capture_output=True,
            text=True,
            check=True,
            timeout=60,
        )
        data = json.loads(res.stdout)
        for env_path in data.get("envs", []):
            if os.path.basename(env_path.rstrip("\\/")) == env_name:
                candidate = os.path.join(env_path, "python.exe")
                if os.path.exists(candidate):
                    return candidate
    except (subprocess.SubprocessError, json.JSONDecodeError, OSError, ValueError) as exc:
        logger.warning("[STT] conda env 解析失敗: %s", exc)
    return ""


def _get_gpu_vram_gb() -> float:
    """透過 nvidia-smi 查詢 GPU 總視訊記憶體，主進程全程不載入 PyTorch。"""
    try:
        res = subprocess.run(
            ["nvidia-smi", "--query-gpu=memory.total", "--format=csv,noheader,nounits"],
            capture_output=True,
            text=True,
            check=True,
            timeout=30,
        )
        vram_mb = float(res.stdout.strip().split("\n")[0])
        return vram_mb / 1024.0
    except (subprocess.SubprocessError, ValueError, OSError) as exc:
        logger.warning("[STT] 查詢 GPU VRAM 失敗: %s", exc)
        return 0.0


def _detect_diarization_device() -> str:
    """動態分析 GPU VRAM 並決定語者分離子進程的設備。"""
    strategy = settings.stt_compute_strategy.lower()
    if strategy == "cpu":
        return "cpu"
    total_vram_gb = _get_gpu_vram_gb()
    if total_vram_gb <= 0:
        logger.info("[STT] 無法偵測 GPU VRAM，語者分離改用 CPU。")
        return "cpu"
    logger.info("[STT] Detected GPU total VRAM: %.2f GB", total_vram_gb)
    if strategy == "full_gpu" or (strategy == "auto" and total_vram_gb >= 8.0):
        logger.info("[STT] 語者分離策略：使用 CUDA GPU")
        return "cuda"
    logger.info("[STT] 語者分離策略：使用 CPU")
    return "cpu"


def _remove_output_quietly(output_json: str | None) -> None:
    if output_json and os.path.exists(output_json):
        try:
            os.remove(output_json)
        except OSError as exc:
            logger.warning("[STT] 清理語者分離暫存檔失敗 %s: %s", output_json, exc)


def _terminate_process_tree(process: subprocess.Popen[str]) -> None:
    """強制終止語者分離子進程（含子程序樹）並回收標準輸出入管道。"""
    if process.poll() is None and os.name == "nt":
        try:
            subprocess.run(
                ["taskkill", "/F", "/T", "/PID", str(process.pid)],
                capture_output=True,
                text=True,
                timeout=5,
                check=False,
            )
        except (subprocess.SubprocessError, OSError) as exc:
            logger.warning("[STT] taskkill 終止語者分離程序樹失敗: %s", exc)

    if process.poll() is None:
        try:
            process.terminate()
            process.wait(timeout=1.0)
        except (subprocess.SubprocessError, OSError):
            logger.debug("[STT] terminate 未於時限內結束子程序，改用 kill")

    if process.poll() is None:
        try:
            process.kill()
        except OSError as exc:
            logger.warning("[STT] kill 語者分離子程序失敗: %s", exc)

    try:
        process.communicate(timeout=2.0)
    except (subprocess.SubprocessError, OSError, ValueError) as exc:
        logger.warning("[STT] 回收語者分離子程序管道失敗: %s", exc)


def _wait_process_with_budget(
    process: subprocess.Popen[str],
    effective_timeout: float,
    cancel_event: threading.Event | None,
) -> tuple[str, str]:
    deadline = time.monotonic() + effective_timeout
    while True:
        if cancel_event is not None and cancel_event.is_set():
            _terminate_process_tree(process)
            raise SttTimeoutError("請求已逾時或取消，語者分離子程序已終止")

        remaining = deadline - time.monotonic()
        if remaining <= 0:
            _terminate_process_tree(process)
            raise SttTimeoutError("語者分離子程序執行逾時並已終止")

        slice_sec = min(0.05, remaining) if cancel_event is not None else remaining
        try:
            return process.communicate(timeout=slice_sec)
        except subprocess.TimeoutExpired:
            continue


def _resolve_diarization_worker_script() -> str:
    return os.path.join(os.path.dirname(__file__), "diarization_worker.py")


def _run_diarization(
    pyannote_python: str,
    audio_path: str,
    output_json: str,
    device: str,
    timeout_sec: float | None = None,
    cancel_event: threading.Event | None = None,
) -> list[dict[str, Any]]:
    """以獨立語者分離環境子進程執行聲紋分離，受時間預算約束並在逾時時終止與清理。"""
    configured_timeout = settings.stt_diarization_timeout_sec
    effective_timeout = (
        configured_timeout if timeout_sec is None else min(configured_timeout, timeout_sec)
    )
    if effective_timeout <= 0 or (cancel_event is not None and cancel_event.is_set()):
        _remove_output_quietly(output_json)
        raise SttTimeoutError("語者分離時間預算不足或已取消")

    worker_script = _resolve_diarization_worker_script()
    cmd = [pyannote_python, "-u", worker_script, audio_path, output_json, device]
    env = os.environ.copy()
    env["PYTHONIOENCODING"] = "utf-8"
    env["HF_TOKEN"] = settings.hf_token
    env["DIARIZATION_MODEL"] = settings.diarization_model

    process: subprocess.Popen[str] | None = None
    try:
        process = subprocess.Popen(
            cmd,
            env=env,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            encoding="utf-8",
        )
        stdout_text, stderr_text = _wait_process_with_budget(
            process,
            effective_timeout,
            cancel_event,
        )
        if stdout_text:
            logger.debug("[STT] Diarization stdout: %s", stdout_text)
        if process.returncode != 0 and stderr_text:
            logger.warning("[STT] Diarization stderr (tail): %s", stderr_text[-500:])
    except SttTimeoutError:
        _remove_output_quietly(output_json)
        raise
    except (subprocess.SubprocessError, OSError) as exc:
        if process is not None and process.poll() is None:
            _terminate_process_tree(process)
        logger.error("[STT] Diarization 子進程執行失敗: %s", exc)
        return []

    if os.path.exists(output_json) and os.path.getsize(output_json) > 0:
        try:
            with open(output_json, encoding="utf-8") as json_file:
                return json.load(json_file)
        except (json.JSONDecodeError, OSError) as exc:
            logger.warning("[STT] Diarization 結果解析失敗: %s", exc)
    return []
