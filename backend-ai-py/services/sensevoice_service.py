import logging
from typing import Any

import sherpa_onnx
import soundfile as sf

from config import settings
from services.stt_exceptions import SttEngineFailureError
from services.stt_exceptions import SttInvalidAudioError
from utils.mock_detection import _is_mock
from utils.paths import _resolve_path

logger = logging.getLogger(__name__)

_sensevoice_recognizer = None


def _get_sensevoice_recognizer() -> Any:
    """延遲載入 SenseVoice (sherpa-onnx) 離線辨識器並快取。"""
    global _sensevoice_recognizer
    if _sensevoice_recognizer is None:
        if _is_mock(sherpa_onnx):
            raise ImportError("sherpa_onnx is mocked in testing environment")

        _sensevoice_recognizer = sherpa_onnx.OfflineRecognizer.from_sense_voice(
            model=_resolve_path(settings.sensevoice_model_path),
            tokens=_resolve_path(settings.sensevoice_tokens_path),
            num_threads=settings.sensevoice_num_threads,
            use_itn=settings.sensevoice_use_itn,
            provider=settings.sensevoice_provider,
            debug=False,
        )
    return _sensevoice_recognizer


def _transcribe_sensevoice(audio_path: str) -> str:
    """載入 SenseVoice 執行離線辨識；靜音回傳空字串，引擎故障與無效音訊分別拋出明確例外。"""
    if _is_mock(sherpa_onnx) or _is_mock(sf):
        raise SttEngineFailureError("SenseVoice 推論相依套件未就緒")

    try:
        recognizer = _get_sensevoice_recognizer()
    except (ImportError, RuntimeError, OSError, ValueError) as exc:
        logger.warning("[STT] SenseVoice 引擎載入失敗: %s", exc)
        raise SttEngineFailureError(f"SenseVoice 引擎載入失敗: {exc}") from exc

    try:
        samples, sample_rate = sf.read(audio_path, dtype="float32")
    except (RuntimeError, OSError, ValueError) as exc:
        logger.warning("[STT] SenseVoice 讀取音訊樣本失敗: %s", exc)
        raise SttInvalidAudioError("無法讀取音訊樣本，檔案可能已損壞") from exc

    sample_size = getattr(samples, "size", None)
    if sample_size == 0:
        return ""

    try:
        if len(samples.shape) > 1:
            samples = samples.mean(axis=1)

        stream = recognizer.create_stream()
        stream.accept_waveform(sample_rate, samples)
        recognizer.decode_stream(stream)
        raw_text = stream.result.text if stream.result and stream.result.text else ""
        return raw_text.strip()
    except (RuntimeError, OSError, ValueError, AttributeError) as exc:
        logger.warning("[STT] SenseVoice 推論解碼失敗: %s", exc)
        raise SttEngineFailureError(f"SenseVoice 推論解碼失敗: {exc}") from exc
