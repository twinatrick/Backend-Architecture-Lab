import logging
import os
import tempfile
import threading
import time
from typing import Any

from config import settings
from services.diarization_service import _detect_diarization_device
from services.diarization_service import _resolve_conda_python
from services.diarization_service import _run_diarization
from services.sensevoice_service import _transcribe_sensevoice
from services.stt_exceptions import SttEngineFailureError
from services.stt_exceptions import SttEngineUnavailableError
from services.stt_exceptions import SttInvalidAudioError
from services.stt_exceptions import SttInvalidProviderError
from services.stt_exceptions import SttTimeoutError
from services.stt_exceptions import SttTranscriptionResult
from services.traditional_chinese_converter import traditional_chinese_converter
from services.whisper_service import _get_whisper_model
from services.whisper_service import _transcribe_whisper
from utils.audio import _prepare_audio

logger = logging.getLogger(__name__)

SUPPORTED_PROVIDERS = ("whisper", "sensevoice")


class SttEngine:
    """語音辨識引擎：負責音訊前置處理、語者分離、雙引擎有條件備援與結果中繼資訊。"""

    def transcribe(self, file_path: str, language: str, provider: str = "") -> str:
        """相容單純文字回傳介面。"""
        return self.transcribe_with_metadata(file_path, language, provider).text

    def transcribe_with_metadata(
        self,
        file_path: str,
        language: str,
        provider: str = "",
        deadline_monotonic: float | None = None,
        cancel_event: threading.Event | None = None,
    ) -> SttTranscriptionResult:
        """執行語音辨識並回傳實際採用引擎與是否降級備援。"""
        normalized_provider = provider.strip().lower()
        if normalized_provider and normalized_provider not in SUPPORTED_PROVIDERS:
            raise SttInvalidProviderError(provider)

        self._check_budget(deadline_monotonic, cancel_event)
        stt_input_file, temp_wav = _prepare_audio(file_path)
        diarization_json: str | None = None

        try:
            diarization_result, diarization_json = self._maybe_run_diarization(
                stt_input_file,
                deadline_monotonic,
                cancel_event,
            )

            if normalized_provider:
                return self._run_explicit_provider(
                    normalized_provider,
                    stt_input_file,
                    language,
                    diarization_result,
                )

            return self._run_with_single_fallback(
                stt_input_file,
                language,
                diarization_result,
                deadline_monotonic,
                cancel_event,
            )
        finally:
            for temp_path in (diarization_json, temp_wav):
                if temp_path and os.path.exists(temp_path):
                    try:
                        os.remove(temp_path)
                    except OSError as exc:
                        logger.warning("[STT] 暫存檔清理失敗 %s: %s", temp_path, exc)

    def _maybe_run_diarization(
        self,
        stt_input_file: str,
        deadline_monotonic: float | None,
        cancel_event: threading.Event | None,
    ) -> tuple[list[dict[str, Any]], str | None]:
        if not (settings.stt_diarization and settings.hf_token):
            return [], None

        pyannote_python = _resolve_conda_python(settings.diarization_env_name)
        if not pyannote_python:
            logger.warning(
                "[STT] 找不到語者分離環境 '%s'，略過語者分離。",
                settings.diarization_env_name,
            )
            return [], None

        remaining_sec = self._remaining_seconds(deadline_monotonic)
        file_desc, diarization_json = tempfile.mkstemp(suffix="_diar.json")
        os.close(file_desc)
        device = _detect_diarization_device()
        logger.info(
            "[STT] Launching Diarization subprocess (%s) on device: %s...",
            settings.diarization_env_name,
            device,
        )
        result = _run_diarization(
            pyannote_python,
            stt_input_file,
            diarization_json,
            device,
            timeout_sec=remaining_sec,
            cancel_event=cancel_event,
        )
        return result, diarization_json

    def _run_explicit_provider(
        self,
        provider_name: str,
        stt_input_file: str,
        language: str,
        diarization_result: list[dict[str, Any]],
    ) -> SttTranscriptionResult:
        try:
            text = self._invoke_engine(provider_name, stt_input_file, language, diarization_result)
            return SttTranscriptionResult(
                text=text,
                engine_used=provider_name,
                degraded=False,
            )
        except SttInvalidAudioError:
            raise
        except SttEngineFailureError as exc:
            raise SttEngineUnavailableError(
                f"指定語音辨識引擎 '{provider_name}' 無法完成辨識"
            ) from exc

    def _run_with_single_fallback(
        self,
        stt_input_file: str,
        language: str,
        diarization_result: list[dict[str, Any]],
        deadline_monotonic: float | None,
        cancel_event: threading.Event | None,
    ) -> SttTranscriptionResult:
        configured_primary = settings.stt_provider.strip().lower()
        primary = configured_primary if configured_primary in SUPPORTED_PROVIDERS else "whisper"
        fallback = "sensevoice" if primary == "whisper" else "whisper"

        try:
            primary_text = self._invoke_engine(
                primary,
                stt_input_file,
                language,
                diarization_result,
            )
            return SttTranscriptionResult(
                text=primary_text,
                engine_used=primary,
                degraded=False,
            )
        except SttInvalidAudioError:
            raise
        except SttEngineFailureError as primary_exc:
            logger.warning("[STT] 主引擎 '%s' 發生故障，評估是否啟動備援: %s", primary, primary_exc)
            self._ensure_fallback_budget(deadline_monotonic, cancel_event, primary_exc)

        try:
            fallback_text = self._invoke_engine(
                fallback,
                stt_input_file,
                language,
                diarization_result,
            )
            return SttTranscriptionResult(
                text=fallback_text,
                engine_used=fallback,
                degraded=True,
            )
        except SttInvalidAudioError:
            raise
        except SttEngineFailureError as fallback_exc:
            raise SttEngineUnavailableError("主引擎與備援引擎皆無法完成辨識") from fallback_exc

    def _invoke_engine(
        self,
        engine_name: str,
        stt_input_file: str,
        language: str,
        diarization_result: list[dict[str, Any]],
    ) -> str:
        if engine_name == "sensevoice":
            raw_text = _transcribe_sensevoice(stt_input_file)
            if not raw_text:
                return ""
            return traditional_chinese_converter.convert(raw_text)

        try:
            model = _get_whisper_model()
            default_lang = settings.whisper_language if settings.whisper_language else None
            effective_lang = language if language else default_lang
            segments, _ = model.transcribe(stt_input_file, beam_size=5, language=effective_lang)
            segment_list = list(segments)
            return _transcribe_whisper(segment_list, diarization_result)
        except SttInvalidAudioError:
            raise
        except (ImportError, RuntimeError, OSError, ValueError) as exc:
            logger.warning("[STT] Whisper 引擎執行失敗: %s", exc)
            raise SttEngineFailureError(f"Whisper 引擎執行失敗: {exc}") from exc

    @staticmethod
    def _remaining_seconds(deadline_monotonic: float | None) -> float | None:
        if deadline_monotonic is None:
            return None
        return deadline_monotonic - time.monotonic()

    def _check_budget(
        self,
        deadline_monotonic: float | None,
        cancel_event: threading.Event | None,
    ) -> None:
        if cancel_event is not None and cancel_event.is_set():
            raise SttTimeoutError("語音辨識請求已逾時或取消")
        remaining = self._remaining_seconds(deadline_monotonic)
        if remaining is not None and remaining <= 0:
            raise SttTimeoutError("語音辨識時間預算已耗盡")

    def _ensure_fallback_budget(
        self,
        deadline_monotonic: float | None,
        cancel_event: threading.Event | None,
        cause: SttEngineFailureError,
    ) -> None:
        if cancel_event is not None and cancel_event.is_set():
            raise SttTimeoutError("請求已逾時或取消，不再啟動備援引擎") from cause
        remaining = self._remaining_seconds(deadline_monotonic)
        if remaining is not None and remaining < settings.stt_min_fallback_budget_sec:
            raise SttTimeoutError("剩餘推論時間不足，略過備援引擎") from cause
