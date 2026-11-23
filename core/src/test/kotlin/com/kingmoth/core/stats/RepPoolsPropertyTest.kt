package com.kingmoth.core.stats

import com.kingmoth.core.model.Exercise
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll

private val duelIds = listOf("duel-a", "duel-b")

private fun Arb.Companion.repRecord(): Arb<RepRecord> =
    arbitrary {
        val scope = if (Arb.boolean().bind()) RepScope.Lifetime else RepScope.Duel(Arb.element(duelIds).bind())
        RepRecord(
            recordId = Arb.long().bind().toString(),
            exercise = Arb.enum<Exercise>().bind(),
            timestampMs = Arb.long(0L..10_000L).bind(),
            acceptedAtMs = Arb.long(0L..20_000L).bind(),
            verified = Arb.boolean().bind(),
            scope = scope,
        )
    }

class RepPoolsPropertyTest :
    FunSpec({
        // Feature: kingmoth, Property 6: Scope and window filtering of Rep pools
        test("Property 6: each pool counts exactly the records its rules select") {
            checkAll(
                PropTestConfig(iterations = 200),
                Arb.list(Arb.repRecord(), 0..200),
                Arb.long(0L..5_000L),
                Arb.long(1L..5_000L),
                Arb.long(0L..20_000L),
            ) { records, start, length, lockAt ->
                val window = TimeWindow(start, start + length)
                RepPools.lifetime(records) shouldBe
                    RepPools.count(records.filter { it.verified && it.scope == RepScope.Lifetime })
                RepPools.tournament(records, window, null) shouldBe
                    RepPools.count(
                        records.filter {
                            it.verified &&
                                it.scope == RepScope.Lifetime &&
                                it.timestampMs in start..start + length
                        },
                    )
                RepPools.duel(records, "duel-a", start) shouldBe
                    RepPools.count(
                        records.filter {
                            it.verified &&
                                it.scope == RepScope.Duel("duel-a") &&
                                it.timestampMs <= start
                        },
                    )

                // Records accepted after the lock do not change the locked pool.
                val locked = RepPools.tournament(records, window, lockAt)
                val late = records.map { it.copy(recordId = it.recordId + "-late", acceptedAtMs = lockAt + 1) }
                RepPools.tournament(records + late, window, lockAt) shouldBe locked
            }
        }
    })
