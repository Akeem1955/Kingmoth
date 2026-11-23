package com.kingmoth.core.config

import com.kingmoth.core.model.Exercise
import com.kingmoth.core.model.ExerciseKind
import kotlinx.serialization.Serializable

/** One step of a Workout_Plan or a Daily_Challenge: a target Rep count or a target Hold_Time in seconds. */
@Serializable
public data class ExerciseTarget(
    val exercise: Exercise,
    val reps: Int?,
    val holdSeconds: Int?,
)

/** A guided Workout_Plan. */
@Serializable
public data class WorkoutPlan(
    val id: String,
    val name: String,
    val steps: List<ExerciseTarget>,
)

/** The guided Workout_Plans (`workout-plans.json`). */
@Serializable
public data class WorkoutPlansConfig(
    val version: Int,
    val plans: List<WorkoutPlan>,
) {
    /** Returns every rule this file breaks. */
    public fun problems(): List<FieldProblem> {
        val p = Problems()
        p.check(plans.isNotEmpty(), "plans") { "must contain at least one plan" }
        p.check(plans.map { it.id }.toSet().size == plans.size, "plans") { "plan ids must be unique" }
        plans.forEachIndexed { i, plan ->
            p.check(plan.id.isNotBlank() && plan.name.isNotBlank(), "plans[$i]") { "id and name must not be blank" }
            p.check(plan.steps.isNotEmpty(), "plans[$i].steps") { "must not be empty" }
            plan.steps.forEachIndexed { j, step -> validateTarget(step, "plans[$i].steps[$j]", p) }
        }
        return p.all
    }
}

/** How the Daily_Challenge is drawn for each Calendar_Day (`challenges.json`). */
@Serializable
public data class ChallengeRotationConfig(
    val version: Int,
    val exercisesPerDay: Int,
    val pool: List<ExerciseTarget>,
) {
    /** Returns every rule this file breaks. */
    public fun problems(): List<FieldProblem> {
        val p = Problems()
        p.positive(exercisesPerDay.toLong(), "exercisesPerDay")
        val distinct = pool.map { it.exercise }.toSet()
        p.check(distinct.size == pool.size, "pool") { "each exercise may appear once" }
        // Consecutive days must differ, so the pool needs more than one possible set.
        p.check(distinct.size > exercisesPerDay, "pool") {
            "needs more exercises than exercisesPerDay so consecutive days can differ"
        }
        pool.forEachIndexed { i, step -> validateTarget(step, "pool[$i]", p) }
        return p.all
    }
}

/** A Run_Challenge: a distance to reach within a time window. */
@Serializable
public data class RunChallenge(
    val id: String,
    val name: String,
    val meters: Long,
    val withinSeconds: Long,
    val singleRun: Boolean,
)

/** The Run_Challenges (`run-challenges.json`). */
@Serializable
public data class RunChallengesConfig(
    val version: Int,
    val challenges: List<RunChallenge>,
) {
    /** Returns every rule this file breaks. */
    public fun problems(): List<FieldProblem> {
        val p = Problems()
        p.check(challenges.map { it.id }.toSet().size == challenges.size, "challenges") { "ids must be unique" }
        challenges.forEachIndexed { i, challenge ->
            p.check(challenge.id.isNotBlank() && challenge.name.isNotBlank(), "challenges[$i]") {
                "id and name must not be blank"
            }
            p.positive(challenge.meters, "challenges[$i].meters")
            p.positive(challenge.withinSeconds, "challenges[$i].withinSeconds")
        }
        return p.all
    }
}

internal fun validateTarget(
    target: ExerciseTarget,
    field: String,
    p: Problems,
) {
    when (target.exercise.kind) {
        ExerciseKind.CYCLE ->
            p.check((target.reps ?: 0) > 0 && target.holdSeconds == null, field) {
                "a cycle exercise needs a positive reps target and no holdSeconds"
            }
        ExerciseKind.HOLD ->
            p.check((target.holdSeconds ?: 0) > 0 && target.reps == null, field) {
                "a hold exercise needs a positive holdSeconds target and no reps"
            }
    }
}
