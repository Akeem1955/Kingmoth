package com.kingmoth.core.config

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Every validated config file. The client and the server load the same files. */
public data class GameConfig(
    val formRules: FormRulesConfig,
    val conversion: ConversionTable,
    val combat: CombatTable,
    val activity: ActivityConfig,
    val nutrition: NutritionConfig,
    val goals: GoalsConfig,
    val workoutPlans: WorkoutPlansConfig,
    val challenges: ChallengeRotationConfig,
    val runChallenges: RunChallengesConfig,
    val campaign: CampaignConfig,
    val enemies: EnemiesConfig,
    val controls: ControlsConfig,
    val timeouts: TimeoutsConfig,
    val rating: RatingConfig,
    val fighters: FightersConfig,
    val opponent: OpponentConfig,
)

/** The result of loading all config files. */
public sealed interface ConfigLoadResult {
    /** Every file loaded and passed validation. */
    public data class Loaded(
        val config: GameConfig,
    ) : ConfigLoadResult

    /** At least one file is missing or invalid. Startup must stop and show these errors. */
    public data class Failed(
        val errors: List<ConfigError>,
    ) : ConfigLoadResult
}

/**
 * Loads and validates the config files. [readFile] returns a file's text by name, or null when the file does not
 * exist. The loader never substitutes a default for a missing or invalid file.
 */
public object ConfigLoader {
    /** The file names under `config/`. */
    public object Files {
        public const val FORM_RULES: String = "form-rules.json"
        public const val CONVERSION: String = "conversion.json"
        public const val COMBAT: String = "combat.json"
        public const val ACTIVITY: String = "activity.json"
        public const val NUTRITION: String = "nutrition.json"
        public const val GOALS: String = "goals.json"
        public const val WORKOUT_PLANS: String = "workout-plans.json"
        public const val CHALLENGES: String = "challenges.json"
        public const val RUN_CHALLENGES: String = "run-challenges.json"
        public const val CAMPAIGN: String = "campaign.json"
        public const val ENEMIES: String = "enemies.json"
        public const val CONTROLS: String = "controls.json"
        public const val TIMEOUTS: String = "timeouts.json"
        public const val RATING: String = "rating.json"
        public const val FIGHTERS: String = "fighters.json"
        public const val OPPONENT: String = "opponent.json"

        /** Every config file name. */
        public val ALL: List<String> =
            listOf(
                FORM_RULES,
                CONVERSION,
                COMBAT,
                ACTIVITY,
                NUTRITION,
                GOALS,
                WORKOUT_PLANS,
                CHALLENGES,
                RUN_CHALLENGES,
                CAMPAIGN,
                ENEMIES,
                CONTROLS,
                TIMEOUTS,
                RATING,
                FIGHTERS,
                OPPONENT,
            )
    }

    private val json =
        Json {
            ignoreUnknownKeys = false
            explicitNulls = false
            classDiscriminator = "type"
        }

    /** Loads every config file through [readFile]. */
    public fun load(readFile: (String) -> String?): ConfigLoadResult {
        val reader = Reader(readFile)
        val conversion = reader.read(Files.CONVERSION, ConversionTable.serializer()) { it.problems() }
        val enemies = reader.read(Files.ENEMIES, EnemiesConfig.serializer()) { it.problems() }
        val formRules = reader.read(Files.FORM_RULES, FormRulesConfig.serializer()) { it.problems(conversion) }
        val combat = reader.read(Files.COMBAT, CombatTable.serializer()) { it.problems() }
        val activity = reader.read(Files.ACTIVITY, ActivityConfig.serializer()) { it.problems() }
        val nutrition = reader.read(Files.NUTRITION, NutritionConfig.serializer()) { it.problems() }
        val goals = reader.read(Files.GOALS, GoalsConfig.serializer()) { it.problems() }
        val plans = reader.read(Files.WORKOUT_PLANS, WorkoutPlansConfig.serializer()) { it.problems() }
        val challenges = reader.read(Files.CHALLENGES, ChallengeRotationConfig.serializer()) { it.problems() }
        val runChallenges = reader.read(Files.RUN_CHALLENGES, RunChallengesConfig.serializer()) { it.problems() }
        val campaign = reader.read(Files.CAMPAIGN, CampaignConfig.serializer()) { it.problems(enemies) }
        val controls = reader.read(Files.CONTROLS, ControlsConfig.serializer()) { it.problems() }
        val timeouts = reader.read(Files.TIMEOUTS, TimeoutsConfig.serializer()) { it.problems() }
        val rating = reader.read(Files.RATING, RatingConfig.serializer()) { it.problems() }
        val fighters = reader.read(Files.FIGHTERS, FightersConfig.serializer()) { it.problems() }
        val opponent = reader.read(Files.OPPONENT, OpponentConfig.serializer()) { it.problems() }
        if (reader.errors.isNotEmpty()) return ConfigLoadResult.Failed(reader.errors.toList())
        // A file that failed to decode always records an error, so with no errors every value is present.
        return ConfigLoadResult.Loaded(
            GameConfig(
                formRules = checkNotNull(formRules),
                conversion = checkNotNull(conversion),
                combat = checkNotNull(combat),
                activity = checkNotNull(activity),
                nutrition = checkNotNull(nutrition),
                goals = checkNotNull(goals),
                workoutPlans = checkNotNull(plans),
                challenges = checkNotNull(challenges),
                runChallenges = checkNotNull(runChallenges),
                campaign = checkNotNull(campaign),
                enemies = checkNotNull(enemies),
                controls = checkNotNull(controls),
                timeouts = checkNotNull(timeouts),
                rating = checkNotNull(rating),
                fighters = checkNotNull(fighters),
                opponent = checkNotNull(opponent),
            ),
        )
    }

    /** Decodes one config file's text with the same strict settings as [load], without validating it. */
    public fun <T> decode(
        serializer: KSerializer<T>,
        text: String,
    ): T = json.decodeFromString(serializer, text)

    /** Encodes a config value with the same settings as [load]. */
    public fun <T> encode(
        serializer: KSerializer<T>,
        value: T,
    ): String = json.encodeToString(serializer, value)

    /** Reads files and records every error, so one startup run reports all broken files at once. */
    private class Reader(
        private val readFile: (String) -> String?,
    ) {
        val errors = mutableListOf<ConfigError>()

        fun <T> read(
            file: String,
            serializer: KSerializer<T>,
            problems: (T) -> List<FieldProblem>,
        ): T? {
            val decoded = decode(file, serializer) ?: return null
            problems(decoded).forEach { errors += ConfigError.Invalid(file, it.field, it.reason) }
            return decoded
        }

        private fun <T> decode(
            file: String,
            serializer: KSerializer<T>,
        ): T? {
            val text = readFile(file)
            if (text == null) {
                errors += ConfigError.Missing(file)
                return null
            }
            return try {
                json.decodeFromString(serializer, text)
            } catch (e: SerializationException) {
                errors += ConfigError.Malformed(file, e.message ?: e.toString())
                null
            } catch (e: IllegalArgumentException) {
                errors += ConfigError.Malformed(file, e.message ?: e.toString())
                null
            }
        }
    }
}
