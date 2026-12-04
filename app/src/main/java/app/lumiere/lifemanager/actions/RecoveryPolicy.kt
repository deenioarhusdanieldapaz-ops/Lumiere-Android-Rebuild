package app.lumiere.lifemanager.actions

class RecoveryPolicy(
    private val maxAttempts: Int = 3,
    private val retryDelayMillis: Long = 30_000L
) {
    init {
        require(maxAttempts > 0)
        require(retryDelayMillis >= 0L)
    }

    fun decide(
        inspection: RecoveryInspection,
        attemptCount: Int,
        nowEpochMillis: Long
    ): Pair<RecoveryDecision, RetryDecision?> {
        require(attemptCount >= 0)
        require(nowEpochMillis >= 0L)

        return when (inspection.result) {
            EffectInspection.APPLIED ->
                RecoveryDecision.COMPLETE to null

            EffectInspection.NOT_APPLIED -> {
                if (
                    attemptCount >= maxAttempts ||
                    nowEpochMillis > Long.MAX_VALUE - retryDelayMillis
                ) {
                    RecoveryDecision.FAIL to RetryDecision(false)
                } else {
                    RecoveryDecision.RETRY to RetryDecision(
                        allowed = true,
                        nextAttemptAtEpochMillis =
                            nowEpochMillis + retryDelayMillis
                    )
                }
            }

            EffectInspection.PARTIALLY_APPLIED ->
                RecoveryDecision.RECONCILE to null

            EffectInspection.UNKNOWN ->
                RecoveryDecision.MANUAL_INTERVENTION to null
        }
    }
}
