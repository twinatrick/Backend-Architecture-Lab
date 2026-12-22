import logging
import os
import threading
from typing import Any

from config import settings
from services.audio_converter import AudioConverter
from services.audio_storage import AudioStorage
from services.stt_engine import SttEngine
from services.stt_exceptions import SttTranscriptionResult
from services.stt_executor import BoundedSttExecutor
from utils.mock_detection import _is_mock

logger = logging.getLogger(__name__)


def sound_to_text(file_path: str, language: str, provider: str = "") -> str:
    """將音訊檔案轉換為文字（相容入口，委託 SttService 共用引擎）。"""
    return stt_service.engine.transcribe(file_path, language, provider)


class SttService:
    """STT 編排服務：整合有界執行器、下載、轉檔、雙引擎辨識與暫存清理。"""

    def __init__(self) -> None:
        self.storage = AudioStorage()
        self.converter = AudioConverter()
        self.engine = SttEngine()
        self.executor = BoundedSttExecutor(
            max_concurrent=settings.stt_max_concurrent,
            max_queue_size=settings.stt_max_queue_size,
            queue_timeout_sec=settings.stt_queue_timeout_sec,
            inference_timeout_sec=settings.stt_inference_timeout_sec,
        )

    async def transcribe_audio_async(
        self,
        object_key: str,
        language: str = "zh",
        provider: str = "",
    ) -> dict[str, Any]:
        """以有界併發與排隊在背景工作執行緒執行 STT，避免阻塞 FastAPI 事件迴圈。"""
        return await self.executor.run(
            lambda deadline_monotonic, cancel_event: self.transcribe_audio(
                object_key,
                language,
                provider,
                deadline_monotonic=deadline_monotonic,
                cancel_event=cancel_event,
            )
        )

    def transcribe_audio(
        self,
        object_key: str,
        language: str = "zh",
        provider: str = "",
        deadline_monotonic: float | None = None,
        cancel_event: threading.Event | None = None,
    ) -> dict[str, Any]:
        """執行 STT 完整管線（下載 → 轉檔 → 辨識）並回傳含引擎中繼資訊之回應資料。"""
        tmp_input: str | None = None
        wav_path: str | None = None

        try:
            tmp_input = self.storage.download(object_key, settings.minio_bucket_stt)
            wav_path = self.converter.convert_to_wav(tmp_input)
            duration = self.converter.get_duration(wav_path)
            result = self._run_engine(
                wav_path,
                language,
                provider,
                deadline_monotonic,
                cancel_event,
            )
            audio_url = self.storage.build_audio_url(object_key)
        finally:
            self._cleanup([wav_path, tmp_input])

        return {
            "text": result.text,
            "language": language,
            "duration_sec": round(duration, 2),
            "audio_url": audio_url,
            "engineUsed": result.engine_used,
            "degraded": result.degraded,
        }

    def _run_engine(
        self,
        wav_path: str,
        language: str,
        provider: str,
        deadline_monotonic: float | None,
        cancel_event: threading.Event | None,
    ) -> SttTranscriptionResult:
        if _is_mock(self.engine.transcribe):
            text = self.engine.transcribe(wav_path, language, provider)
            resolved_engine = provider.strip().lower() or settings.stt_provider
            return SttTranscriptionResult(
                text=text,
                engine_used=resolved_engine,
                degraded=False,
            )
        return self.engine.transcribe_with_metadata(
            wav_path,
            language,
            provider,
            deadline_monotonic=deadline_monotonic,
            cancel_event=cancel_event,
        )

    @staticmethod
    def _cleanup(paths: list[str | None]) -> None:
        """清理暫存檔案，失敗僅記錄不影響主流程。"""
        for file_path in paths:
            if file_path and os.path.exists(file_path):
                try:
                    os.remove(file_path)
                except OSError as exc:
                    logger.warning("[STT] 暫存檔清理失敗 %s: %s", file_path, exc)


stt_service = SttService()
