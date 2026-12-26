package cn.vectory.plainsip

internal object RegistrationRetry {
    const val BUDGET_MS = 180_000L
    fun retryable(code: Int) = code <= 0 || code in setOf(408, 500, 502, 503, 504)
    fun nextDelayMs(attempt: Int, remainingMs: Long, retryAfterMs: Long = 0L): Long? {
        if (remainingMs <= 0) return null
        val base = 2_000L shl attempt.coerceIn(0, 5)
        val delay = maxOf(base, retryAfterMs)
        return delay.takeIf { it < remainingMs }
    }
}
