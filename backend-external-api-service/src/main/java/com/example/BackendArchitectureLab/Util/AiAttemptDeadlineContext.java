package com.example.BackendArchitectureLab.Util;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.OptionalLong;
import java.util.function.Supplier;

/**
 * 在單一執行緒呼叫鏈內傳遞雲端模型池剩餘時間預算，供底層 HTTP RequestFactory 動態收緊逾時。
 */
public final class AiAttemptDeadlineContext {

    private record ActiveDeadline(Instant deadline, Clock clock) {
    }

    private static final ThreadLocal<ActiveDeadline> CURRENT = new ThreadLocal<>();

    private AiAttemptDeadlineContext() {
    }

    public static <T> T executeWithDeadline(Instant deadline, Clock clock, Supplier<T> action) {
        ActiveDeadline previous = CURRENT.get();
        CURRENT.set(new ActiveDeadline(deadline, clock));
        try {
            return action.get();
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }

    public static OptionalLong remainingMillis() {
        ActiveDeadline active = CURRENT.get();
        if (active == null) {
            return OptionalLong.empty();
        }
        long millis = Duration.between(active.clock().instant(), active.deadline()).toMillis();
        return OptionalLong.of(millis);
    }

    public static boolean hasRemainingAtLeast(Duration minimum) {
        OptionalLong remaining = remainingMillis();
        return remaining.isEmpty() || remaining.getAsLong() >= minimum.toMillis();
    }
}
