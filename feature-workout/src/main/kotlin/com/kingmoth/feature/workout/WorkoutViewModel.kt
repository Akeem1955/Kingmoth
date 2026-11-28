package com.kingmoth.feature.workout

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kingmoth.core.config.ExerciseConversion
import com.kingmoth.core.config.ExerciseRule
import com.kingmoth.core.config.GameConfig
import com.kingmoth.core.model.Exercise
import com.kingmoth.core.pose.CaterpillarAnchor
import com.kingmoth.core.pose.FormVerifier
import com.kingmoth.core.pose.Pose
import com.kingmoth.core.pose.PoseFrame
import com.kingmoth.core.pose.ScreenPoint
import com.kingmoth.core.pose.TrackerEvent
import com.kingmoth.core.pose.TrackerState
import com.kingmoth.core.stats.StatConverter
import com.kingmoth.data.ActivityRepository
import com.kingmoth.protocol.RepRecordDto
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

/** A message on the workout HUD that disappears on its own. */
data class Notice(
    val text: String,
    val untilMs: Long,
)

/** The HUD state of a running Workout_Session. */
data class SessionHud(
    val reps: Int,
    val holdSeconds: Long,
    val pose: Pose?,
    val anchor: ScreenPoint?,
    val caterpillarScale: Float,
    val growPulse: Int,
    val notice: Notice?,
    val promptReposition: Boolean,
    val bodyLost: Boolean,
)

/** Where the workout screen is. */
sealed interface WorkoutUiState {
    /** Choosing an exercise from the library. [gains] says which stat each exercise builds and how much per Rep. */
    data class Library(
        val exercises: List<Pair<Exercise, ExerciseRule>>,
        val gains: Map<Exercise, ExerciseConversion>,
    ) : WorkoutUiState

    /** A Workout_Session is running. */
    data class Session(
        val exercise: Exercise,
        val rule: ExerciseRule,
        val hud: SessionHud,
        val frontCamera: Boolean,
        val cameraError: String?,
    ) : WorkoutUiState

    /** The session ended and its Reps were saved on the device for sync. [gain] is what those Reps build. */
    data class Saved(
        val exercise: Exercise,
        val reps: Int,
        val gain: ExerciseConversion?,
    ) : WorkoutUiState
}

/** Things the player or the camera pipeline report to the workout screen. */
sealed interface WorkoutEvent {
    /** An exercise was picked from the library. */
    data class Select(
        val exercise: Exercise,
    ) : WorkoutEvent

    /** The pose model produced a frame. */
    data class Frame(
        val frame: PoseFrame,
    ) : WorkoutEvent

    /** The camera failed or stopped delivering frames. */
    data class CameraFailed(
        val message: String,
    ) : WorkoutEvent

    /** The player switched between the front and rear camera. Counters are kept. */
    data object SwitchCamera : WorkoutEvent

    /** The player ended the session. */
    data object End : WorkoutEvent

    /** Back to the library after the summary. */
    data object Done : WorkoutEvent
}

/**
 * Runs a Workout_Session: pose frames go through the core FormVerifier, verified Reps become records, and the
 * records are saved on the device for the Workout_Ledger when the session ends.
 */
@HiltViewModel
class WorkoutViewModel
    @Inject
    constructor(
        private val config: GameConfig,
        private val activity: ActivityRepository,
    ) : ViewModel() {
        private val library = Exercise.entries.map { it to config.formRules.ruleFor(it) }
        private val mutable =
            MutableStateFlow<WorkoutUiState>(WorkoutUiState.Library(library, config.conversion.exercises))
        private var verifier: FormVerifier? = null
        private var tracker: TrackerState? = null
        private val repTimes = mutableListOf<Long>()

        /** The current state. */
        val state: StateFlow<WorkoutUiState> = mutable.asStateFlow()

        /** Handles one event. */
        fun onEvent(event: WorkoutEvent) {
            when (event) {
                is WorkoutEvent.Select -> start(event.exercise)
                is WorkoutEvent.Frame -> onFrame(event.frame)
                is WorkoutEvent.CameraFailed -> updateSession { it.copy(cameraError = event.message) }
                WorkoutEvent.SwitchCamera ->
                    updateSession {
                        it.copy(
                            frontCamera = !it.frontCamera,
                            cameraError = null,
                        )
                    }
                WorkoutEvent.End -> end()
                WorkoutEvent.Done -> mutable.value = WorkoutUiState.Library(library, config.conversion.exercises)
            }
        }

        private fun start(exercise: Exercise) {
            val rule = config.formRules.ruleFor(exercise)
            verifier = FormVerifier(rule, exercise.kind, config.formRules.minLandmarkVisibility, config.timeouts)
            tracker = TrackerState.start(exercise)
            repTimes.clear()
            val hud = SessionHud(0, 0, null, null, scaleFor(0), 0, null, promptReposition = false, bodyLost = false)
            mutable.value = WorkoutUiState.Session(exercise, rule, hud, frontCamera = true, cameraError = null)
        }

        private fun onFrame(frame: PoseFrame) {
            val v = verifier ?: return
            val current = tracker ?: return
            val (next, events) = v.onFrame(current, frame)
            tracker = next
            val counted = events.filterIsInstance<TrackerEvent.RepCounted>()
            counted.forEach { event -> repeat(event.totalReps - (repTimes.size)) { repTimes += event.atMs } }
            val pose = FormVerifier.closest(frame.poses)
            updateSession { session ->
                val hud = session.hud
                session.copy(
                    cameraError = null,
                    hud =
                        hud.copy(
                            reps = next.reps,
                            holdSeconds = next.holdSeconds,
                            pose = pose,
                            anchor = pose?.let { CaterpillarAnchor.place(it, ANCHOR_OFFSET, ANCHOR_MARGIN) },
                            caterpillarScale = scaleFor(next.reps),
                            growPulse = hud.growPulse + counted.size,
                            notice =
                                noticeFor(events, frame.timestampMs)
                                    ?: hud.notice?.takeIf { it.untilMs > frame.timestampMs },
                            promptReposition = next.repositionShown,
                            bodyLost = next.bodyLost,
                        ),
                )
            }
        }

        private fun noticeFor(
            events: List<TrackerEvent>,
            now: Long,
        ): Notice? {
            val until = now + config.timeouts.formFaultVisibleMs
            return events.firstNotNullOfOrNull { event ->
                when (event) {
                    is TrackerEvent.RepRejected -> Notice(faultText(event.fault), until)
                    is TrackerEvent.RepTooFast -> Notice("Too fast: slow down so each rep counts", until)
                    is TrackerEvent.HoldPaused -> Notice(faultText(event.fault), until)
                    TrackerEvent.MultiplePeople -> Notice("More than one person in view: tracking the closest", until)
                    is TrackerEvent.RepCounted,
                    TrackerEvent.HoldResumed,
                    TrackerEvent.BodyLost,
                    TrackerEvent.BodyFound,
                    TrackerEvent.AdjustPosition,
                    TrackerEvent.PositionOk,
                    -> null
                }
            }
        }

        /** Saves the session's verified Reps on the device; the sync worker sends them to the ledger. */
        private fun end() {
            val session = mutable.value as? WorkoutUiState.Session ?: return
            val name = session.exercise.name.lowercase()
            val records = repTimes.map { RepRecordDto(UUID.randomUUID().toString(), name, sessionClockToWall(it)) }
            mutable.value =
                WorkoutUiState.Saved(session.exercise, records.size, config.conversion.exercises[session.exercise])
            verifier = null
            tracker = null
            viewModelScope.launch { if (records.isNotEmpty()) activity.saveReps(records) }
        }

        /**
         * MediaPipe timestamps come from the camera's monotonic clock. Rep records need wall-clock time, so each one
         * is shifted by the offset between the two clocks measured when the session ends.
         */
        private fun sessionClockToWall(monotonicMs: Long): Long {
            val offset = System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime()
            return monotonicMs + offset
        }

        /** The Caterpillar_Model size for the energy this session's Reps have earned so far. */
        private fun scaleFor(reps: Int): Float {
            val table = config.conversion
            val energy = table.energyPerRep.floorTimes(reps.toLong()).toInt()
            return StatConverter.caterpillarScale(energy, table.baseEnergyCap, MIN_SCALE, MAX_SCALE).toFloat()
        }

        private fun updateSession(change: (WorkoutUiState.Session) -> WorkoutUiState.Session) {
            mutable.update { s -> if (s is WorkoutUiState.Session) change(s) else s }
        }

        private companion object {
            const val ANCHOR_OFFSET = 0.6
            const val ANCHOR_MARGIN = 0.08
            const val MIN_SCALE = 0.15
            const val MAX_SCALE = 0.6
        }
    }

/** A readable message for a fault name from `form-rules.json`, such as "shallow_depth". */
fun faultText(fault: String): String = fault.replace('_', ' ').replaceFirstChar { it.uppercase() }
