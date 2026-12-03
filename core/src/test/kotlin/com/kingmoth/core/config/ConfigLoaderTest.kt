package com.kingmoth.core.config

import com.kingmoth.core.model.Exercise
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/**
 * The bundled `combat.json` text with its `dash` block replaced by what [change] makes of it, or removed when
 * [change] returns null. Every other field stays as bundled.
 */
private fun combatWithDash(change: (Map<String, JsonElement>) -> Map<String, JsonElement>?): String {
    val bundled = checkNotNull(BundledConfig.readFile(ConfigLoader.Files.COMBAT))
    val root = Json.parseToJsonElement(bundled).jsonObject
    val dash = change(root.getValue("dash").jsonObject)
    return JsonObject(if (dash == null) root - "dash" else root + ("dash" to JsonObject(dash))).toString()
}

/** Loads every bundled config file, with [combatText] in place of `combat.json`. */
private fun loadWithCombat(combatText: String): ConfigLoadResult =
    ConfigLoader.load { name -> if (name == ConfigLoader.Files.COMBAT) combatText else BundledConfig.readFile(name) }

class ConfigLoaderTest :
    FunSpec({
        test("the bundled config files load and pass validation") {
            val result = BundledConfig.load()
            if (result is ConfigLoadResult.Failed) {
                result.errors.map { it.describe() }.shouldBeEmpty()
            }
            result.shouldBeInstanceOf<ConfigLoadResult.Loaded>()
        }

        test("every bundled file is present") {
            ConfigLoader.Files.ALL.forEach { name -> (BundledConfig.readFile(name) != null) shouldBe true }
        }

        test("a missing file fails with an error naming the file") {
            ConfigLoader.Files.ALL.forEach { missing ->
                val result = ConfigLoader.load { name -> if (name == missing) null else BundledConfig.readFile(name) }
                result.shouldBeInstanceOf<ConfigLoadResult.Failed>()
                result.errors shouldContain ConfigError.Missing(missing)
            }
        }

        test("malformed JSON fails with an error naming the file") {
            val result =
                ConfigLoader.load { name ->
                    if (name == ConfigLoader.Files.COMBAT) "{ not json" else BundledConfig.readFile(name)
                }
            result.shouldBeInstanceOf<ConfigLoadResult.Failed>()
            result.errors.map { it.file } shouldContain ConfigLoader.Files.COMBAT
        }

        test("an unknown field is rejected so typos in balance files are caught") {
            val text =
                checkNotNull(
                    BundledConfig.readFile(ConfigLoader.Files.RATING),
                ).replace("\"kFactor\"", "\"kFactr\"")
            val result =
                ConfigLoader.load { name ->
                    if (name ==
                        ConfigLoader.Files.RATING
                    ) {
                        text
                    } else {
                        BundledConfig.readFile(name)
                    }
                }
            result.shouldBeInstanceOf<ConfigLoadResult.Failed>()
            result.errors.map { it.file } shouldContain ConfigLoader.Files.RATING
        }

        test("each invalid dash value fails startup with an error naming its dash field") {
            val table = (BundledConfig.load() as ConfigLoadResult.Loaded).config.combat
            val noFasterThanWalking = table.moveSpeedPerTick * table.dash.durationTicks
            val cases =
                listOf(
                    "distance" to 0,
                    "distance" to -1,
                    "distance" to table.arenaWidth + 1,
                    "distance" to noFasterThanWalking,
                    "durationTicks" to 0,
                    "durationTicks" to -1,
                    "energyCost" to -1,
                    "doubleTapWindowTicks" to 0,
                    "doubleTapWindowTicks" to -1,
                )
            cases.forEach { (field, value) ->
                val text = combatWithDash { it + (field to JsonPrimitive(value)) }
                val result = loadWithCombat(text)
                withClue("dash.$field = $value") {
                    result.shouldBeInstanceOf<ConfigLoadResult.Failed>()
                    val invalid = result.errors.filterIsInstance<ConfigError.Invalid>()
                    invalid.map { it.file }.toSet() shouldBe setOf(ConfigLoader.Files.COMBAT)
                    invalid.map { it.field } shouldContain "dash.$field"
                    invalid.all { it.field.startsWith("dash.") } shouldBe true
                }
            }
        }

        test("a combat table without the dash block fails startup with an error naming dash") {
            val result = loadWithCombat(combatWithDash { null })
            result.shouldBeInstanceOf<ConfigLoadResult.Failed>()
            val malformed = result.errors.filterIsInstance<ConfigError.Malformed>().single()
            malformed.file shouldBe ConfigLoader.Files.COMBAT
            malformed.message shouldContain "'dash'"
        }

        test("a dash block missing a field fails startup with an error naming the field") {
            listOf("distance", "durationTicks", "energyCost", "doubleTapWindowTicks").forEach { field ->
                val result = loadWithCombat(combatWithDash { it - field })
                withClue("dash without $field") {
                    result.shouldBeInstanceOf<ConfigLoadResult.Failed>()
                    val malformed = result.errors.filterIsInstance<ConfigError.Malformed>().single()
                    malformed.file shouldBe ConfigLoader.Files.COMBAT
                    malformed.message shouldContain "'$field'"
                    malformed.message shouldContain "dash"
                }
            }
        }

        test("the workout library covers every Supported_Exercise") {
            val config = (BundledConfig.load() as ConfigLoadResult.Loaded).config
            config.formRules.exercises.keys shouldBe Exercise.entries.toSet()
            config.conversion.exercises.keys shouldBe Exercise.entries.toSet()
        }
    })
