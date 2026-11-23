package com.kingmoth.core.config

import com.kingmoth.core.model.Exercise
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf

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

        test("the workout library covers every Supported_Exercise") {
            val config = (BundledConfig.load() as ConfigLoadResult.Loaded).config
            config.formRules.exercises.keys shouldBe Exercise.entries.toSet()
            config.conversion.exercises.keys shouldBe Exercise.entries.toSet()
        }
    })
