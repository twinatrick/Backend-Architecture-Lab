import logging
import os
import subprocess
import sys
import tempfile

import av

from services.stt_exceptions import SttInvalidAudioError

logger = logging.getLogger(__name__)


def _av_error_types() -> tuple[type[BaseException], ...]:
    av_err = getattr(av, "AVError", None)
    if isinstance(av_err, type) and issubclass(av_err, BaseException):
        return (av_err,)
    return ()


def _ensure_non_empty_file(file_path: str) -> None:
    if not file_path or not os.path.exists(file_path) or os.path.getsize(file_path) <= 0:
        raise SttInvalidAudioError("音訊檔案為空或不存在")


def _validate_wav_header(file_path: str) -> None:
    try:
        with open(file_path, "rb") as audio_file:
            header = audio_file.read(12)
    except OSError as exc:
        raise SttInvalidAudioError("無法讀取音訊檔案標頭") from exc
    if len(header) < 12 or header[:4] != b"RIFF" or header[8:12] != b"WAVE":
        raise SttInvalidAudioError("無效或損壞的 WAV 音訊標頭")


def _remove_file_quietly(file_path: str | None) -> None:
    if file_path and os.path.exists(file_path):
        try:
            os.remove(file_path)
        except OSError as cleanup_exc:
            logger.warning("[STT] 暫存檔清理失敗 %s: %s", file_path, cleanup_exc)


def convert_to_wav(input_path: str, sample_rate: int = 16000) -> str:
    _ensure_non_empty_file(input_path)
    container = None
    output = None
    output_path: str | None = None
    recoverable_errors = (*_av_error_types(), OSError, ValueError, RuntimeError, EOFError)
    try:
        container = av.open(input_path)
        output_path = tempfile.NamedTemporaryFile(delete=False, suffix=".wav").name
        output = av.open(output_path, "w", format="wav")
        output_stream = output.add_stream("pcm_s16le", rate=sample_rate, layout="mono")
        for frame in container.decode(audio=0):
            frame.pts = None
            for packet in output_stream.encode(frame):
                output.mux(packet)
        for packet in output_stream.encode(None):
            output.mux(packet)
        return output_path
    except SttInvalidAudioError:
        _remove_file_quietly(output_path)
        raise
    except recoverable_errors as exc:
        _remove_file_quietly(output_path)
        raise SttInvalidAudioError("無法解碼無效或損壞的音訊檔案") from exc
    finally:
        if output is not None:
            try:
                output.close()
            except recoverable_errors as close_exc:
                logger.warning("[STT] 關閉輸出音訊容器失敗: %s", close_exc)
        if container is not None:
            try:
                container.close()
            except recoverable_errors as close_exc:
                logger.warning("[STT] 關閉輸入音訊容器失敗: %s", close_exc)


def get_audio_duration(file_path: str) -> float:
    _ensure_non_empty_file(file_path)
    container = None
    recoverable_errors = (*_av_error_types(), OSError, ValueError, RuntimeError, EOFError)
    try:
        container = av.open(file_path)
        duration = float(container.duration) / 1_000_000 if container.duration else 0.0
        return duration
    except recoverable_errors as exc:
        raise SttInvalidAudioError("無法讀取音訊時長，檔案格式無效或已損壞") from exc
    finally:
        if container is not None:
            try:
                container.close()
            except recoverable_errors as close_exc:
                logger.warning("[STT] 關閉音訊容器失敗: %s", close_exc)


def _prepare_audio(file_path: str) -> tuple[str, str | None]:
    """智慧型格式預處理：驗證 WAV 標頭或將非 WAV 格式轉為 16kHz mono WAV。"""
    _ensure_non_empty_file(file_path)
    ext = os.path.splitext(file_path.lower())[1]
    if ext == ".wav":
        _validate_wav_header(file_path)
        return file_path, None

    temp_wav: str | None = None
    try:
        conda_env_dir = os.path.dirname(sys.executable)
        ffmpeg_exe = os.path.join(conda_env_dir, "Library", "bin", "ffmpeg.exe")
        if not os.path.exists(ffmpeg_exe):
            ffmpeg_exe = "ffmpeg"

        file_desc, temp_wav = tempfile.mkstemp(suffix="_stt_input.wav")
        os.close(file_desc)
        subprocess.run(
            [ffmpeg_exe, "-y", "-i", file_path, "-ar", "16000", "-ac", "1", temp_wav],
            capture_output=True,
            check=True,
            timeout=60,
        )
        return temp_wav, temp_wav
    except (subprocess.CalledProcessError, subprocess.TimeoutExpired) as exc:
        _remove_file_quietly(temp_wav)
        raise SttInvalidAudioError("音訊前置轉檔失敗，輸入格式無效或已損壞") from exc
    except OSError as exc:
        logger.warning("[STT] FFmpeg 無法執行，改以原檔繼續處理: %s", exc)
        _remove_file_quietly(temp_wav)
        return file_path, None


def convert_wav_to_m4a(wav_bytes: bytes) -> bytes:
    with tempfile.NamedTemporaryFile(delete=False, suffix=".wav") as tf_in:
        tf_in.write(wav_bytes)
        tf_in_name = tf_in.name

    tf_out_name = tempfile.NamedTemporaryFile(delete=False, suffix=".m4a").name
    try:
        cmd = [
            "ffmpeg",
            "-y",
            "-i",
            tf_in_name,
            "-c:a",
            "aac",
            "-b:a",
            "128k",
            "-movflags",
            "+faststart",
            tf_out_name,
        ]
        subprocess.run(
            cmd,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            check=True,
            timeout=60,
        )
        with open(tf_out_name, "rb") as m4a_file:
            return m4a_file.read()
    finally:
        _remove_file_quietly(tf_in_name)
        _remove_file_quietly(tf_out_name)
