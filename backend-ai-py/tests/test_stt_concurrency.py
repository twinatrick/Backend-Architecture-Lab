import asyncio
import os
import sys
import threading
import time
from unittest.mock import MagicMock
from unittest.mock import patch


class _FakeMinioError(Exception):
    """測試用 MinIO 錯誤替身。"""


sys.modules["uvicorn"] = MagicMock()
sys.modules["sherpa_onnx"] = MagicMock()
sys.modules["soundfile"] = MagicMock()
sys.modules["av"] = MagicMock()
sys.modules["faster_whisper"] = MagicMock()
sys.modules["minio"] = MagicMock()
sys.modules["minio.error"] = MagicMock(
    MinioException=_FakeMinioError,
    MinioError=_FakeMinioError,
)

import httpx

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))

from main import app
from services.stt_exceptions import SttBusyError
from services.stt_exceptions import SttTimeoutError
from services.stt_executor import BoundedSttExecutor


def test_blocking_inference_does_not_block_health_endpoint():
    async def run_scenario():
        entered_inference = threading.Event()
        release_inference = threading.Event()
        isolated_executor = BoundedSttExecutor(
            max_concurrent=1,
            max_queue_size=1,
            queue_timeout_sec=1.0,
            inference_timeout_sec=5.0,
        )

        def blocking_transcribe(
            object_key,
            language="zh",
            provider="",
            deadline_monotonic=None,
            cancel_event=None,
        ):
            entered_inference.set()
            release_inference.wait(timeout=3.0)
            return {
                "text": "完成",
                "language": language,
                "duration_sec": 1.2,
                "audio_url": "http://minio.local/a.wav",
                "engineUsed": "whisper",
                "degraded": False,
            }

        transport = httpx.ASGITransport(app=app)
        with (
            patch.object(
                sys.modules["routers.stt"].stt_service,
                "executor",
                isolated_executor,
            ),
            patch.object(
                sys.modules["routers.stt"].stt_service,
                "transcribe_audio",
                side_effect=blocking_transcribe,
            ),
        ):
            async with httpx.AsyncClient(
                transport=transport,
                base_url="http://testserver",
            ) as async_client:
                stt_task = asyncio.create_task(
                    async_client.post("/stt?object_key=audio/slow.wav&language=zh")
                )
                await asyncio.to_thread(entered_inference.wait, 2.0)

                health_start = time.monotonic()
                health_response = await async_client.get("/health")
                health_elapsed = time.monotonic() - health_start

                assert health_response.status_code == 200
                assert health_elapsed < 0.5

                release_inference.set()
                stt_response = await stt_task
                assert stt_response.status_code == 200
                assert stt_response.json()["text"] == "完成"

    asyncio.run(run_scenario())


def test_timeout_does_not_release_slot_while_underlying_inference_still_running():
    async def run_scenario():
        worker_started = threading.Event()
        release_worker = threading.Event()
        second_worker_entered = threading.Event()
        executor = BoundedSttExecutor(
            max_concurrent=1,
            max_queue_size=1,
            queue_timeout_sec=0.06,
            inference_timeout_sec=0.08,
        )

        def stubborn_gpu_job(deadline_monotonic, cancel_event):
            worker_started.set()
            release_worker.wait(timeout=3.0)
            return "first-finished"

        def second_job(deadline_monotonic, cancel_event):
            second_worker_entered.set()
            return "second-finished"

        try:
            await executor.run(stubborn_gpu_job)
            raise AssertionError("首筆推論應觸發 SttTimeoutError")
        except SttTimeoutError as timeout_err:
            assert timeout_err.status_code == 504

        assert worker_started.is_set()
        assert executor.active_workers == 1

        try:
            await executor.run(second_job)
            raise AssertionError("底層推論未結束前不應提前釋放併發槽位")
        except SttTimeoutError:
            assert second_worker_entered.is_set() is False

        release_worker.set()
        for _ in range(40):
            if executor.active_workers == 0:
                break
            await asyncio.sleep(0.02)
        assert executor.active_workers == 0

        subsequent_result = await executor.run(second_job)
        assert subsequent_result == "second-finished"

    asyncio.run(run_scenario())


def test_bounded_queue_rejects_overflow_with_stt_busy_error():
    async def run_scenario():
        worker_started = threading.Event()
        release_worker = threading.Event()
        executor = BoundedSttExecutor(
            max_concurrent=1,
            max_queue_size=1,
            queue_timeout_sec=1.0,
            inference_timeout_sec=2.0,
        )

        def hold_slot(deadline_monotonic, cancel_event):
            worker_started.set()
            release_worker.wait(timeout=2.0)
            return "ok"

        first_task = asyncio.create_task(executor.run(hold_slot))
        await asyncio.to_thread(worker_started.wait, 1.0)
        second_task = asyncio.create_task(executor.run(hold_slot))
        await asyncio.sleep(0.03)

        try:
            await executor.run(hold_slot)
            raise AssertionError("超出佇列上限時應拋出 SttBusyError")
        except SttBusyError as busy_err:
            assert busy_err.status_code == 503
            assert busy_err.error_code == "STT_QUEUE_FULL"
        finally:
            release_worker.set()
            await asyncio.gather(first_task, second_task)

    asyncio.run(run_scenario())
