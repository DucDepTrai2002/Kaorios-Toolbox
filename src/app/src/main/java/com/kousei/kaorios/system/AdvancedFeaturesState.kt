package com.kousei.kaorios.system

/** Evidence returned by system_server, never a local Settings snapshot. */
data class AdvancedPolicyRuntimeState(
    val serviceReady: Boolean,
    val enabled: Boolean,
    val generationToken: String?
)

/** Saved intent and acknowledged system_server policy are separate facts. */
data class AdvancedFeaturesState(
    val desiredEnabled: Boolean = false,
    val policyStatus: AdvancedPolicyRuntimeState? = null,
    val expectedGeneration: String? = null,
    val requiresNewGeneration: Boolean = false,
    val awaitingRuntimeAck: Boolean = false
) {
    val policyActive: Boolean get() = policyStatus?.serviceReady == true && policyStatus.enabled
    val generationAcknowledged: Boolean get() {
        val expected = expectedGeneration ?: return false
        val actual = policyStatus?.generationToken ?: return false
        val expectedNumber = expected.toLongOrNull()
        val actualNumber = actual.toLongOrNull()
        return if (expectedNumber != null && actualNumber != null) {
            if (requiresNewGeneration) actualNumber > expectedNumber else actualNumber >= expectedNumber
        } else !requiresNewGeneration && actual == expected
    }
    val runtimeAcknowledged: Boolean get() =
        policyStatus?.serviceReady == true && policyStatus.enabled == desiredEnabled && generationAcknowledged
    val propagationUncertain: Boolean get() =
        (desiredEnabled || awaitingRuntimeAck || policyStatus != null) && !runtimeAcknowledged
    val effectiveEnabled: Boolean get() =
        desiredEnabled && policyActive && !propagationUncertain
    val needsRecheck: Boolean get() =
        propagationUncertain
}

data class AdvancedFeaturesUpdate(
    val state: AdvancedFeaturesState,
    val writeResult: GlobalWriteResult? = null
)

/** Synchronous IO operations; callers publish the returned immutable state on Main. */
class AdvancedFeaturesStateController(
    private val readDesired: () -> Boolean,
    private val writeDesired: (Boolean) -> GlobalWriteResult,
    private val readPolicyStatus: () -> AdvancedPolicyRuntimeState?,
    private val readGeneration: () -> String?
) {
    fun load(): AdvancedFeaturesState {
        val desired = readDesired()
        return if (desired) recheck(AdvancedFeaturesState(desiredEnabled = true)) else AdvancedFeaturesState()
    }

    fun recheck(state: AdvancedFeaturesState): AdvancedFeaturesState {
        if (!state.desiredEnabled && !state.needsRecheck) return state
        // Retain the pre-write baseline after an epoch write failure; a newer generation can acknowledge it.
        val generation = if (state.requiresNewGeneration) state.expectedGeneration else currentGeneration()
        return acknowledge(state.copy(expectedGeneration = generation, policyStatus = currentPolicy()))
    }

    fun setEnabled(state: AdvancedFeaturesState, requested: Boolean): AdvancedFeaturesUpdate {
        val baselineGeneration = currentGeneration()
        val result = writeDesired(requested)
        if (!result.valueWritten) return AdvancedFeaturesUpdate(state, result)
        return AdvancedFeaturesUpdate(
            acknowledge(state.copy(
                desiredEnabled = requested,
                expectedGeneration = if (result.isPartial) baselineGeneration else currentGeneration(),
                requiresNewGeneration = result.isPartial,
                policyStatus = currentPolicy(),
                awaitingRuntimeAck = true
            )), result
        )
    }

    private fun acknowledge(state: AdvancedFeaturesState): AdvancedFeaturesState = state.copy(
        awaitingRuntimeAck = !state.runtimeAcknowledged,
        requiresNewGeneration = state.requiresNewGeneration && !state.runtimeAcknowledged
    )

    private fun currentPolicy(): AdvancedPolicyRuntimeState? = try {
        readPolicyStatus()
    } catch (_: Throwable) { null }

    private fun currentGeneration(): String? = try {
        readGeneration()
    } catch (_: Exception) { null }
}
