import os
import sys
import tempfile
import time
from contextlib import ExitStack
from contextlib import contextmanager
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

from fastapi.testclient import TestClient

sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))

from config import settings
from main import app
from services.diarization_service import _run_diarization
from services.stt_engine import SttEngine
from services.stt_exceptions import SttEngineFailureError
from services.stt_exceptions import SttInvalidAudioError
from services.stt_exceptions import SttTimeoutError
from utils.audio import convert_to_wav


@contextmanager
def _make_client():
    with (
        patch("main._nacos_register"),
        patch("main._warmup_ollama"),
        patch("main._nacos_deregister"),
        TestClient(app) as client,
    ):
        yield client


def _fake_whisper_model():
    fake_model = MagicMock()
    fake_model.transcribe.return_value = ([], None)
    return fake_model


def _patch_stt_storage():
    stack = ExitStack()
    stack.enter_context(
        patch("services.stt_service.AudioStorage.download", return_value="tmp/input.wav")
    )
    stack.enter_context(
        patch(
            "services.stt_service.AudioConverter.convert_to_wav",
            return_value="tmp/input-converted.wav",
        )
    )
    stack.enter_context(
        patch("services.stt_service.AudioConverter.get_duration", return_value=1.8)
    )
    stack.enter_context(
        patch(
            "services.stt_engine._prepare_audio",
            return_value=("tmp/input-converted.wav", None),
        )
    )
    stack.enter_context(
        patch("services.stt_engine._get_whisper_model", side_effect=_fake_whisper_model)
    )
    return stack


def test_generic_stt_falls_back_from_whisper_to_sensevoice_once():
    with (
        _patch_stt_storage(),
        patch.object(settings, "stt_provider", "whisper"),
        patch.object(settings, "stt_diarization", False),
        patch(
            "services.stt_engine._transcribe_whisper",
            side_effect=SttEngineFailureError("whisper crashed"),
        ) as mock_whisper,
        patch(
            "services.stt_engine._transcribe_sensevoice",
            return_value="備援辨識結果",
        ) as mock_sensevoice,
        _make_client() as client,
    ):
        response = client.post("/stt?object_key=audio/a.wav&language=zh")

        assert response.status_code == 200
        payload = response.json()
        assert payload["text"] == "備援辨識結果"
        assert payload["engineUsed"] == "sensevoice"
        assert payload["degraded"] is True
        mock_whisper.assert_called_once()
        mock_sensevoice.assert_called_once()


def test_generic_stt_falls_back_from_sensevoice_to_whisper_once():
    with (
        _patch_stt_storage(),
        patch.object(settings, "stt_provider", "sensevoice"),
        patch.object(settings, "stt_diarization", False),
        patch(
            "services.stt_engine._transcribe_sensevoice",
            side_effect=SttEngineFailureError("sensevoice crashed"),
        ) as mock_sensevoice,
        patch(
            "services.stt_engine._transcribe_whisper",
            return_value="Whisper 備援文字",
        ) as mock_whisper,
        _make_client() as client,
    ):
        response = client.post("/stt?object_key=audio/a.wav&language=zh")

        assert response.status_code == 200
        payload = response.json()
        assert payload["text"] == "Whisper 備援文字"
        assert payload["engineUsed"] == "whisper"
        assert payload["degraded"] is True
        mock_sensevoice.assert_called_once()
        mock_whisper.assert_called_once()


def test_explicit_provider_fails_fast_without_switching_engine():
    with (
        _patch_stt_storage(),
        patch.object(settings, "stt_diarization", False),
        patch(
            "services.stt_engine._transcribe_sensevoice",
            side_effect=SttEngineFailureError("sensevoice unavailable"),
        ) as mock_sensevoice,
        patch("services.stt_engine._transcribe_whisper") as mock_whisper,
        _make_client() as client,
    ):
        response = client.post("/stt/sensevoice?object_key=audio/a.wav&language=zh")

        assert response.status_code == 503
        assert response.headers.get("X-Sidecar-Error-Code") == "STT_ENGINE_UNAVAILABLE"
        mock_sensevoice.assert_called_once()
        mock_whisper.assert_not_called()


def test_silence_returns_normal_empty_text_without_degrading():
    with (
        _patch_stt_storage(),
        patch.object(settings, "stt_provider", "sensevoice"),
        patch.object(settings, "stt_diarization", False),
        patch("services.stt_engine._transcribe_sensevoice", return_value="") as mock_sensevoice,
        patch("services.stt_engine._transcribe_whisper") as mock_whisper,
        _make_client() as client,
    ):
        response = client.post("/stt?object_key=audio/silent.wav&language=zh")

        assert response.status_code == 200
        payload = response.json()
        assert payload["text"] == ""
        assert payload["engineUsed"] == "sensevoice"
        assert payload["degraded"] is False
        mock_sensevoice.assert_called_once()
        mock_whisper.assert_not_called()


def test_corrupted_wav_raises_invalid_audio_400_without_fallback():
    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as corrupted_file:
        corrupted_file.write(b"NOT_A_VALID_RIFF_WAV_PAYLOAD_123456")
        corrupted_path = corrupted_file.name

    try:
        with (
            patch(
                "services.stt_service.AudioStorage.download",
                return_value=corrupted_path,
            ),
            patch("services.stt_engine._transcribe_whisper") as mock_whisper,
            patch("services.stt_engine._transcribe_sensevoice") as mock_sensevoice,
            _make_client() as client,
        ):
            response = client.post("/stt?object_key=audio/bad.wav&language=zh")

            assert response.status_code == 400
            assert response.headers.get("X-Sidecar-Error-Code") == "INVALID_AUDIO"
            mock_whisper.assert_not_called()
            mock_sensevoice.assert_not_called()
    finally:
        if os.path.exists(corrupted_path):
            os.unlink(corrupted_path)

    with tempfile.NamedTemporaryFile(suffix=".wav", delete=False) as empty_file:
        empty_path = empty_file.name
    try:
        try:
            convert_to_wav(empty_path)
            raise AssertionError("預期空白 WAV 檔案應拋出 SttInvalidAudioError")
        except SttInvalidAudioError as audio_err:
            assert audio_err.error_code == "INVALID_AUDIO"
    finally:
        if os.path.exists(empty_path):
            os.unlink(empty_path)


def test_fallback_is_skipped_when_remaining_budget_insufficient():
    expired_deadline = time.monotonic() + 0.05
    engine = SttEngine()
    with (
        patch.object(settings, "stt_provider", "whisper"),
        patch.object(settings, "stt_min_fallback_budget_sec", 5.0),
        patch.object(settings, "stt_diarization", False),
        patch(
            "services.stt_engine._prepare_audio",
            return_value=("tmp/input.wav", None),
        ),
        patch("services.stt_engine._get_whisper_model", side_effect=_fake_whisper_model),
        patch(
            "services.stt_engine._transcribe_whisper",
            side_effect=SttEngineFailureError("primary timed out"),
        ) as mock_whisper,
        patch("services.stt_engine._transcribe_sensevoice") as mock_sensevoice,
    ):
        try:
            engine.transcribe_with_metadata(
                "tmp/input.wav",
                "zh",
                "",
                deadline_monotonic=expired_deadline,
            )
            raise AssertionError("預算不足時不應進入備援引擎")
        except SttTimeoutError as timeout_err:
            assert timeout_err.status_code == 504
        mock_whisper.assert_called_once()
        mock_sensevoice.assert_not_called()


def test_diarization_subprocess_timeout_terminates_process_and_cleans_temp():
    pid_file = tempfile.NamedTemporaryFile(suffix=".pid", delete=False)
    pid_file_path = pid_file.name
    pid_file.close()
    output_file = tempfile.NamedTemporaryFile(suffix="_diar.json", delete=False)
    output_json_path = output_file.name
    output_file.close()
    script_file = tempfile.NamedTemporaryFile(mode="w", suffix=".py", delete=False)
    script_file.write(
        "import os, time\n"
        f"open({pid_file_path!r}, 'w').write(str(os.getpid()))\n"
        "time.sleep(30)\n"
    )
    script_path = script_file.name
    script_file.close()

    try:
        with (
            patch.object(settings, "stt_diarization_timeout_sec", 0.35),
            patch(
                "services.diarization_service._resolve_diarization_worker_script",
                return_value=script_path,
            ),
        ):
            try:
                _run_diarization(
                    sys.executable,
                    "tmp/audio.wav",
                    output_json_path,
                    "cpu",
                    timeout_sec=0.35,
                )
                raise AssertionError("子程序逾時應拋出 SttTimeoutError")
            except SttTimeoutError as timeout_err:
                assert timeout_err.status_code == 504

            assert os.path.exists(output_json_path) is False
            time.sleep(0.15)
            with open(pid_file_path, encoding="utf-8") as pid_handle:
                recorded_pid = pid_handle.read().strip()
            if recorded_pid:
                child_pid = int(recorded_pid)
                process_alive = True
                try:
                    os.kill(child_pid, 0)
                except OSError:
                    process_alive = False
                assert process_alive is False
    finally:
        for cleanup_path in (pid_file_path, output_json_path, script_path):
            if os.path.exists(cleanup_path):
                os.unlink(cleanup_path)
