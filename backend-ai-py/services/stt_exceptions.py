from dataclasses import dataclass


@dataclass(frozen=True)
class SttTranscriptionResult:
    """語音辨識結果與實際採用引擎中繼資訊。"""

    text: str
    engine_used: str
    degraded: bool


class SttError(Exception):
    """語音辨識領域基礎例外，攜帶明確 HTTP 狀態碼與穩定錯誤代碼。"""

    def __init__(self, status_code: int, error_code: str, message: str) -> None:
        super().__init__(message)
        self.status_code = status_code
        self.error_code = error_code
        self.message = message


class SttInvalidAudioError(SttError):
    """輸入音訊為空、格式不符或內容損壞，屬呼叫端輸入錯誤（不觸發備援）。"""

    def __init__(self, message: str = "音訊格式無效或內容已損壞") -> None:
        super().__init__(400, "INVALID_AUDIO", message)


class SttInvalidProviderError(SttError):
    """指定了不受支援的語音辨識引擎名稱。"""

    def __init__(self, provider: str) -> None:
        super().__init__(400, "INVALID_STT_PROVIDER", f"不支援的語音辨識引擎: {provider}")


class SttEngineFailureError(SttError):
    """單一語音辨識引擎發生可恢復執行故障（通用端點可依預算備援一次）。"""

    def __init__(self, message: str = "語音辨識引擎執行失敗") -> None:
        super().__init__(503, "STT_ENGINE_FAILURE", message)


class SttEngineUnavailableError(SttError):
    """指定引擎不可用，或主引擎與備援引擎皆失敗。"""

    def __init__(self, message: str = "語音辨識引擎暫時不可用") -> None:
        super().__init__(503, "STT_ENGINE_UNAVAILABLE", message)


class SttBusyError(SttError):
    """推論併發與等待佇列皆已滿載。"""

    def __init__(self, message: str = "語音辨識佇列已滿，請稍後再試") -> None:
        super().__init__(503, "STT_QUEUE_FULL", message)


class SttTimeoutError(SttError):
    """排隊等待、語者分離或底層推論超過時間預算。"""

    def __init__(self, message: str = "語音辨識處理逾時") -> None:
        super().__init__(504, "STT_TIMEOUT", message)
