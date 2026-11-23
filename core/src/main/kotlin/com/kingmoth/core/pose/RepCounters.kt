package com.kingmoth.core.pose

import com.kingmoth.core.config.ExerciseRule
import com.kingmoth.core.config.ThresholdCheck
import com.kingmoth.core.config.ThresholdRule

/** Advances the counting state for one frame in which the body and every required landmark are visible. */
internal sealed interface RepCounter {
    fun step(
        state: TrackerState,
        sample: Sample,
        events: MutableList<TrackerEvent>,
    ): TrackerState
}

/** Counts Cycle_Exercises: phases in order, thresholds judged per span, minimum cycle duration. */
internal class CycleCounter(
    private val rule: ExerciseRule,
) : RepCounter {
    private val phases = checkNotNull(rule.phases) { "cycle exercises are validated to have phases" }
    private val maxPhaseMs = checkNotNull(rule.maxPhaseMs) { "cycle exercises are validated to have maxPhaseMs" }
    private val minCycleMs = checkNotNull(rule.minCycleMs) { "cycle exercises are validated to have minCycleMs" }
    private val repsPerCycle = checkNotNull(rule.repsPerCycle) { "cycle exercises are validated to have repsPerCycle" }

    override fun step(
        state: TrackerState,
        sample: Sample,
        events: MutableList<TrackerEvent>,
    ): TrackerState {
        val cycle = state.cycle ?: return state.copy(cycle = startIfReady(sample))
        val enters = enters(cycle.nextPhase, sample)
        val backAtStart = cycle.nextPhase == 1 && enters(0, sample)
        return when {
            cycle.nextPhase == 1 && backAtStart && cycle.leftStart -> abort(state, cycle, sample, events)
            sample.atMs - cycle.phaseEnteredAtMs > maxPhaseMs -> timeout(state, cycle, sample, events)
            !enters -> state.copy(cycle = track(cycle, sample).copy(leftStart = cycle.leftStart || !enters(0, sample)))
            cycle.nextPhase < phases.size - 1 -> state.copy(cycle = advance(cycle, sample))
            else -> complete(state, cycle, sample, events)
        }
    }

    private fun enters(
        phase: Int,
        sample: Sample,
    ): Boolean = MeasureEvaluator.allHold(phases[phase].enter, sample.values)

    private fun startIfReady(sample: Sample): CycleProgress? = if (enters(0, sample)) newCycle(sample) else null

    /** Left the start position and came back without reaching the next phase: a partial Rep with a named fault. */
    private fun abort(
        state: TrackerState,
        cycle: CycleProgress,
        sample: Sample,
        events: MutableList<TrackerEvent>,
    ): TrackerState {
        events += TrackerEvent.RepRejected(phases[cycle.nextPhase].missingFault, sample.atMs)
        return state.copy(cycle = newCycle(sample))
    }

    /**
     * A phase was not reached in time. Resting in the start position is not a fault, so the cycle restarts quietly
     * when the player never left it; otherwise the missing phase is reported.
     */
    private fun timeout(
        state: TrackerState,
        cycle: CycleProgress,
        sample: Sample,
        events: MutableList<TrackerEvent>,
    ): TrackerState {
        val moved = cycle.nextPhase > 1 || cycle.leftStart
        if (moved) events += TrackerEvent.RepRejected(phases[cycle.nextPhase].missingFault, sample.atMs)
        return state.copy(cycle = startIfReady(sample))
    }

    private fun advance(
        cycle: CycleProgress,
        sample: Sample,
    ): CycleProgress = track(cycle.copy(nextPhase = cycle.nextPhase + 1, phaseEnteredAtMs = sample.atMs), sample)

    private fun complete(
        state: TrackerState,
        cycle: CycleProgress,
        sample: Sample,
        events: MutableList<TrackerEvent>,
    ): TrackerState {
        val fault = rule.thresholds.firstOrNull { !passes(it, cycle) }?.fault
        val tooFast = sample.atMs - cycle.startedAtMs < minCycleMs
        val reps =
            when {
                fault != null -> state.reps.also { events += TrackerEvent.RepRejected(fault, sample.atMs) }
                tooFast -> state.reps.also { events += TrackerEvent.RepTooFast(sample.atMs) }
                else -> (state.reps + repsPerCycle).also { events += TrackerEvent.RepCounted(it, sample.atMs) }
            }
        // The final phase repeats the first, so this frame starts the next cycle.
        return state.copy(reps = reps, cycle = newCycle(sample))
    }

    private fun newCycle(sample: Sample): CycleProgress {
        val first = sample.values.mapValues { (_, v) -> mapOf(0 to v) }
        return CycleProgress(1, sample.atMs, sample.atMs, sample.pose, leftStart = false, first, first)
    }

    private fun track(
        cycle: CycleProgress,
        sample: Sample,
    ): CycleProgress {
        val span = cycle.nextPhase - 1

        fun merge(
            current: Map<String, Map<Int, Double>>,
            pick: (Double, Double) -> Double,
        ) = sample.values.mapValues { (name, v) ->
            val spans = current[name].orEmpty()
            spans + (span to (spans[span]?.let { pick(it, v) } ?: v))
        }
        return cycle.copy(minBySpan = merge(cycle.minBySpan, ::minOf), maxBySpan = merge(cycle.maxBySpan, ::maxOf))
    }

    private fun passes(
        threshold: ThresholdRule,
        cycle: CycleProgress,
    ): Boolean {
        val index = threshold.phaseIndex

        fun pick(spans: Map<Int, Double>?) =
            spans.orEmpty().let { if (index == null) it.values.toList() else listOfNotNull(it[index]) }
        val mins = pick(cycle.minBySpan[threshold.measure])
        val maxs = pick(cycle.maxBySpan[threshold.measure])
        return mins.isNotEmpty() &&
            when (threshold.check) {
                ThresholdCheck.PEAK_AT_MOST -> mins.min() <= threshold.value
                ThresholdCheck.PEAK_AT_LEAST -> maxs.max() >= threshold.value
                ThresholdCheck.ALWAYS_AT_MOST -> maxs.max() <= threshold.value
                ThresholdCheck.ALWAYS_AT_LEAST -> mins.min() >= threshold.value
            }
    }
}

/** Counts Hold_Exercises: Hold_Time accrues between consecutive valid frames, one Rep per Hold_Rep_Interval. */
internal class HoldCounter(
    private val rule: ExerciseRule,
    private val maxGapMs: Long,
) : RepCounter {
    private val intervalMs =
        checkNotNull(rule.holdRepIntervalSeconds) { "hold exercises are validated to have an interval" } * MS_PER_SECOND

    override fun step(
        state: TrackerState,
        sample: Sample,
        events: MutableList<TrackerEvent>,
    ): TrackerState {
        val fault = rule.thresholds.firstOrNull { !holds(it, sample.values.getValue(it.measure)) }?.fault
        if (fault != null) {
            if (!state.holdPaused) events += TrackerEvent.HoldPaused(fault)
            return state.copy(holdPaused = true, lastValidHoldMs = null)
        }
        if (state.holdPaused) events += TrackerEvent.HoldResumed
        // Time accrues only between two consecutive valid hold frames, so pauses, lost bodies and camera stalls
        // never count toward the Hold_Time.
        val gap = state.lastValidHoldMs?.let { sample.atMs - it } ?: 0L
        val holdMs = state.holdMs + if (gap in 0..maxGapMs) gap else 0L
        val reps = (holdMs / intervalMs).toInt()
        if (reps > state.reps) events += TrackerEvent.RepCounted(reps, sample.atMs)
        return state.copy(holdMs = holdMs, reps = reps, holdPaused = false, lastValidHoldMs = sample.atMs)
    }

    private fun holds(
        threshold: ThresholdRule,
        value: Double,
    ): Boolean =
        when (threshold.check) {
            ThresholdCheck.ALWAYS_AT_MOST, ThresholdCheck.PEAK_AT_MOST -> value <= threshold.value
            ThresholdCheck.ALWAYS_AT_LEAST, ThresholdCheck.PEAK_AT_LEAST -> value >= threshold.value
        }
}
