package com.kingmoth.core.config

import com.kingmoth.core.model.Exercise
import com.kingmoth.core.model.ExerciseKind
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.enum
import io.kotest.property.checkAll

/** The ways a Form_Rules or conversion entry can be incomplete. */
private enum class Breakage {
    REMOVE_RULE,
    REMOVE_THRESHOLDS,
    REMOVE_COUNTING_PARAMETER,
    REMOVE_CONVERSION,
    BLANK_FAULT,
}

private fun bundled(): GameConfig = (BundledConfig.load() as ConfigLoadResult.Loaded).config

private fun breakRules(
    rules: FormRulesConfig,
    exercise: Exercise,
    breakage: Breakage,
): FormRulesConfig {
    val rule = rules.ruleFor(exercise)
    val broken: ExerciseRule? =
        when (breakage) {
            Breakage.REMOVE_RULE -> null
            Breakage.REMOVE_THRESHOLDS -> rule.copy(thresholds = emptyList())
            Breakage.REMOVE_COUNTING_PARAMETER ->
                when (exercise.kind) {
                    ExerciseKind.CYCLE -> rule.copy(minCycleMs = null)
                    ExerciseKind.HOLD -> rule.copy(holdRepIntervalSeconds = null)
                }
            Breakage.BLANK_FAULT -> rule.copy(thresholds = rule.thresholds.map { it.copy(fault = " ") })
            Breakage.REMOVE_CONVERSION -> rule
        }
    val exercises = if (broken == null) rules.exercises - exercise else rules.exercises + (exercise to broken)
    return rules.copy(exercises = exercises)
}

class ExerciseRulesPropertyTest :
    FunSpec({
        // Feature: kingmoth, Property 44: Every Supported_Exercise has complete rules
        test("Property 44: a config missing any part of an exercise's rules fails and names the exercise") {
            val config = bundled()
            checkAll(
                PropTestConfig(iterations = 100),
                Arb.enum<Exercise>(),
                Arb.enum<Breakage>(),
            ) { exercise, breakage ->
                val rules =
                    if (breakage ==
                        Breakage.REMOVE_CONVERSION
                    ) {
                        config.formRules
                    } else {
                        breakRules(config.formRules, exercise, breakage)
                    }
                val conversion =
                    if (breakage == Breakage.REMOVE_CONVERSION) {
                        config.conversion.copy(exercises = config.conversion.exercises - exercise)
                    } else {
                        config.conversion
                    }
                val rulesText = ConfigLoader.encode(FormRulesConfig.serializer(), rules)
                val conversionText = ConfigLoader.encode(ConversionTable.serializer(), conversion)
                val result =
                    ConfigLoader.load { name ->
                        when (name) {
                            ConfigLoader.Files.FORM_RULES -> rulesText
                            ConfigLoader.Files.CONVERSION -> conversionText
                            else -> BundledConfig.readFile(name)
                        }
                    }
                result.shouldBeInstanceOf<ConfigLoadResult.Failed>()
                val key = exercise.name.lowercase()
                result.errors
                    .filterIsInstance<ConfigError.Invalid>()
                    .filter { it.field.contains(key) }
                    .shouldNotBeEmpty()
            }
        }

        test("Property 44: the bundled rules are complete for every exercise") {
            val config = bundled()
            Exercise.entries.forEach { exercise ->
                val rule = config.formRules.ruleFor(exercise)
                (rule.thresholds.isNotEmpty() && rule.thresholds.all { it.fault.isNotBlank() }) shouldBe true
                when (exercise.kind) {
                    ExerciseKind.CYCLE -> (rule.minCycleMs != null && rule.phases != null) shouldBe true
                    ExerciseKind.HOLD -> (rule.holdRepIntervalSeconds != null) shouldBe true
                }
            }
        }
    })
