import asyncio
import threading
import time
from collections import deque
from collections.abc import Callable
from dataclasses import dataclass
from typing import TypeVar

from services.stt_exceptions import SttBusyError
from services.stt_exceptions import SttError
from services.stt_exceptions import SttTimeoutError

ResultT = TypeVar("ResultT")
_WORKER_TASK_EXCEPTIONS = (
    SttError,
    RuntimeError,
    ValueError,
    TypeError,
    LookupError,
    OSError,
)


@dataclass
class _PendingSlot:
    """等待取得推論執行名額的排隊項目。"""

    loop: asyncio.AbstractEventLoop
    future: asyncio.Future[bool]
    granted: bool = False
    abandoned: bool = False


def _complete_future_success(future: asyncio.Future[ResultT], value: ResultT) -> None:
    if not future.done():
        future.set_result(value)


def _complete_future_error(future: asyncio.Future[ResultT], exc: Exception) -> None:
    if not future.done():
        future.set_exception(exc)


def _grant_waiter_future(future: asyncio.Future[bool]) -> None:
    if not future.done():
        future.set_result(True)


class BoundedSttExecutor:
    """有界併發與有界排隊的 STT 推論執行器。

    名額一旦授予工作執行緒，僅在工作執行緒真正結束底層推論後才釋放；
    即使呼叫端因逾時或取消先返回，亦不會提前釋放仍佔用 CPU/GPU 的名額。
    """

    def __init__(
        self,
        max_concurrent: int = 1,
        max_queue_size: int = 2,
        queue_timeout_sec: float = 15.0,
        inference_timeout_sec: float = 280.0,
    ) -> None:
        if max_concurrent < 1:
            raise ValueError("max_concurrent must be >= 1")
        if max_queue_size < 0:
            raise ValueError("max_queue_size must be >= 0")
        self.max_concurrent = max_concurrent
        self.max_queue_size = max_queue_size
        self.queue_timeout_sec = queue_timeout_sec
        self.inference_timeout_sec = inference_timeout_sec
        self._lock = threading.Lock()
        self._active_workers = 0
        self._waiting_queue: deque[_PendingSlot] = deque()

    @property
    def active_workers(self) -> int:
        with self._lock:
            return self._active_workers

    @property
    def queued_waiters(self) -> int:
        with self._lock:
            return sum(1 for item in self._waiting_queue if not item.abandoned)

    async def run(
        self,
        task_fn: Callable[[float, threading.Event], ResultT],
    ) -> ResultT:
        running_loop = asyncio.get_running_loop()
        await self._acquire_slot(running_loop)

        cancel_event = threading.Event()
        deadline_monotonic = time.monotonic() + self.inference_timeout_sec
        result_future: asyncio.Future[ResultT] = running_loop.create_future()

        def _worker_target() -> None:
            try:
                if cancel_event.is_set():
                    return
                outcome = task_fn(deadline_monotonic, cancel_event)
                running_loop.call_soon_threadsafe(
                    _complete_future_success,
                    result_future,
                    outcome,
                )
            except _WORKER_TASK_EXCEPTIONS as exc:
                running_loop.call_soon_threadsafe(
                    _complete_future_error,
                    result_future,
                    exc,
                )
            finally:
                self._release_slot()

        worker_thread = threading.Thread(
            target=_worker_target,
            name="stt-inference-worker",
            daemon=True,
        )
        try:
            worker_thread.start()
        except RuntimeError:
            self._release_slot()
            raise

        try:
            return await asyncio.wait_for(
                asyncio.shield(result_future),
                timeout=self.inference_timeout_sec,
            )
        except TimeoutError as exc:
            cancel_event.set()
            raise SttTimeoutError("語音辨識推論逾時") from exc
        except asyncio.CancelledError:
            cancel_event.set()
            raise

    async def _acquire_slot(self, running_loop: asyncio.AbstractEventLoop) -> None:
        pending: _PendingSlot | None = None
        with self._lock:
            active_waiters = sum(1 for item in self._waiting_queue if not item.abandoned)
            if self._active_workers < self.max_concurrent and active_waiters == 0:
                self._active_workers += 1
                return
            if active_waiters >= self.max_queue_size:
                raise SttBusyError()
            pending = _PendingSlot(
                loop=running_loop,
                future=running_loop.create_future(),
            )
            self._waiting_queue.append(pending)

        try:
            await asyncio.wait_for(pending.future, timeout=self.queue_timeout_sec)
        except TimeoutError as exc:
            self._handle_waiter_abort(pending)
            raise SttTimeoutError("語音辨識排隊等待逾時") from exc
        except asyncio.CancelledError:
            self._handle_waiter_abort(pending)
            raise

    def _handle_waiter_abort(self, pending: _PendingSlot) -> None:
        should_release = False
        with self._lock:
            if pending.granted:
                should_release = True
            else:
                pending.abandoned = True
                if pending in self._waiting_queue:
                    self._waiting_queue.remove(pending)
        if should_release:
            self._release_slot()

    def _release_slot(self) -> None:
        next_waiter: _PendingSlot | None = None
        with self._lock:
            while self._waiting_queue:
                candidate = self._waiting_queue.popleft()
                if not candidate.abandoned:
                    candidate.granted = True
                    next_waiter = candidate
                    break
            if next_waiter is None:
                self._active_workers = max(0, self._active_workers - 1)

        if next_waiter is not None:
            next_waiter.loop.call_soon_threadsafe(_grant_waiter_future, next_waiter.future)
