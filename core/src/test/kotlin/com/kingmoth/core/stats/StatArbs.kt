package com.kingmoth.core.stats

import com.kingmoth.core.config.BundledConfig
import com.kingmoth.core.config.ConfigLoadResult
import com.kingmoth.core.config.ConversionTable
import com.kingmoth.core.config.GameConfig
import com.kingmoth.core.model.Exercise
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.map

/** The bundled game config, loaded once for all tests in this package. */
val bundledConfig: GameConfig by lazy { (BundledConfig.load() as ConfigLoadResult.Loaded).config }

/** The bundled conversion table. */
val table: ConversionTable get() = bundledConfig.conversion

fun Arb.Companion.repCounts(maxPerExercise: Long = 5_000): Arb<RepCounts> =
    Arb
        .map(Arb.enum<Exercise>(), Arb.long(0L..maxPerExercise), minSize = 0, maxSize = Exercise.entries.size)
        .map { RepCounts(it) }

fun Arb.Companion.runTotals(): Arb<RunTotals> =
    arbitrary { RunTotals(Arb.long(0L..200_000L).bind(), Arb.int(0..10).bind()) }

fun Arb.Companion.dailyBonuses(): Arb<DailyBonuses> =
    arbitrary { DailyBonuses(Arb.boolean().bind(), Arb.boolean().bind(), Arb.boolean().bind()) }

fun ConversionResult.ok(): Derived = (this as ConversionResult.Ok).derived
