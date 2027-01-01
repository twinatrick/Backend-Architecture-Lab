from typing import Any

from fastapi import APIRouter

from services.stt_service import stt_service

router = APIRouter()


@router.post("/stt")
async def stt_endpoint(
    object_key: str,
    language: str = "zh",
    provider: str = "",
) -> dict[str, Any]:
    """通用 STT 端點；未指定 provider 時允許在可恢復引擎故障下最多備援一次。"""
    return await stt_service.transcribe_audio_async(object_key, language, provider)


@router.post("/stt/whisper")
async def stt_whisper_endpoint(
    object_key: str,
    language: str = "zh",
) -> dict[str, Any]:
    """指定 Whisper 引擎的 STT 端點（失敗直接回報，不切換引擎）。"""
    return await stt_service.transcribe_audio_async(object_key, language, "whisper")


@router.post("/stt/sensevoice")
async def stt_sensevoice_endpoint(
    object_key: str,
    language: str = "zh",
) -> dict[str, Any]:
    """指定 SenseVoice 引擎的 STT 端點（失敗直接回報，不切換引擎）。"""
    return await stt_service.transcribe_audio_async(object_key, language, "sensevoice")
