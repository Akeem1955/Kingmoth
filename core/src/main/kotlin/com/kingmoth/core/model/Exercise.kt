package com.kingmoth.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** How a Supported_Exercise is counted. */
@Serializable
public enum class ExerciseKind {
    /** Counted once per completed movement cycle. */
    CYCLE,

    /** Counted once per full Hold_Rep_Interval of valid hold time. */
    HOLD,
}

/** The ten Supported_Exercises the Workout_Tracker can verify. */
@Serializable
public enum class Exercise(
    public val kind: ExerciseKind,
) {
    @SerialName("pushup")
    PUSHUP(ExerciseKind.CYCLE),

    @SerialName("squat")
    SQUAT(ExerciseKind.CYCLE),

    @SerialName("plank")
    PLANK(ExerciseKind.HOLD),

    @SerialName("lunge")
    LUNGE(ExerciseKind.CYCLE),

    @SerialName("jumping_jack")
    JUMPING_JACK(ExerciseKind.CYCLE),

    @SerialName("situp")
    SITUP(ExerciseKind.CYCLE),

    @SerialName("burpee")
    BURPEE(ExerciseKind.CYCLE),

    @SerialName("mountain_climber")
    MOUNTAIN_CLIMBER(ExerciseKind.CYCLE),

    @SerialName("high_knees")
    HIGH_KNEES(ExerciseKind.CYCLE),

    @SerialName("wall_sit")
    WALL_SIT(ExerciseKind.HOLD),
}

/** The Fighter stats a Supported_Exercise can build. Stamina comes from runs, not from exercises. */
@Serializable
public enum class Stat {
    @SerialName("health")
    HEALTH,

    @SerialName("armor")
    ARMOR,

    @SerialName("attack")
    ATTACK,
}
