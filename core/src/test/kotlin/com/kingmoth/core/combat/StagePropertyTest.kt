package com.kingmoth.core.combat

import com.kingmoth.core.campaign.CampaignProgress
import com.kingmoth.core.campaign.CampaignRules
import com.kingmoth.core.campaign.DayActivity
import com.kingmoth.core.campaign.StageOutcome
import com.kingmoth.core.campaign.StageStatus
import com.kingmoth.core.campaign.SyncVerdict
import com.kingmoth.core.config.BundledConfig
import com.kingmoth.core.config.ConfigLoadResult
import com.kingmoth.core.config.GameConfig
import com.kingmoth.core.stats.FighterStats
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.choice
import io.kotest.property.arbitrary.constant
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.map
import io.kotest.property.arbitrary.set
import io.kotest.property.checkAll
import java.time.LocalDate

private val game: GameConfig by lazy { (BundledConfig.load() as ConfigLoadResult.Loaded).config }
private val config = PropTestConfig(iterations = 100)

private fun engineFor(stageIndex: Int) =
    StageEngine(game.combat, game.campaign, game.enemies, game.campaign.stages[stageIndex])

/** Mostly walks right and attacks, so runs reach waves and both win and lose. */
private val stageInput: Arb<List<Action>> =
    Arb.choice(
        Arb.constant(listOf(Action.Move(Dir.RIGHT))),
        Arb.constant(listOf(Action.Move(Dir.RIGHT))),
        Arb.constant(listOf<Action>(Action.Attack(AttackKind.PUNCH))),
        Arb.enum<AttackKind>().map { listOf(Action.Attack(it)) },
        Arb.enum<Dir>().map { listOf(Action.Move(it)) },
        Arb.constant(listOf(Action.BlockStart)),
        Arb.constant(listOf(Action.BlockEnd)),
        Arb.constant(emptyList()),
    )

private val playerArb: Arb<FighterInit> =
    arbitrary {
        val stats = FighterStats(Arb.int(1..200).bind(), Arb.int(0..20).bind(), Arb.int(0..50).bind(), 0)
        FighterInit.fresh(stats, Arb.int(0..900).bind(), null)
    }

private fun play(
    engine: StageEngine,
    start: StageState,
    inputs: List<List<Action>>,
): List<StageState> = inputs.runningFold(start) { s, input -> engine.step(s, input) }

class StagePropertyTest :
    FunSpec({
        // Feature: kingmoth, Property 58: Stage determinism
        test("Property 58: the same seed and inputs replay to identical states at every tick") {
            checkAll(
                config,
                Arb.int(0..2),
                playerArb,
                Arb.long(),
                Arb.list(stageInput, 1..800),
            ) { stage, player, seed, inputs ->
                val engine = engineFor(stage)
                play(engine, engine.newStage(player, seed), inputs) shouldBe
                    play(engine, engine.newStage(player, seed), inputs)
            }
        }

        // Feature: kingmoth, Property 59: Stage energy and waves
        test("Property 59: energy never rises, waves lock the scroll, enemies stay capped, the player stays in view") {
            checkAll(
                config,
                Arb.int(0..2),
                playerArb,
                Arb.long(),
                Arb.list(stageInput, 1..800),
            ) { stage, player, seed, inputs ->
                val engine = engineFor(stage)
                val def = game.campaign.stages[stage]
                val states = play(engine, engine.newStage(player, seed), inputs)
                states.zipWithNext().forEach { (before, after) ->
                    (after.player.energy <= before.player.energy) shouldBe true
                    if (before.waveActive && after.waveActive) after.cameraX shouldBe before.cameraX
                }
                states.forEach { s ->
                    (s.enemies.size <= game.campaign.maxSimultaneousEnemies) shouldBe true
                    (s.player.x in 0..def.width) shouldBe true
                    (s.player.x in s.cameraX..(s.cameraX + game.campaign.viewWidth)) shouldBe true
                    (s.cameraX in 0..(def.width - game.campaign.viewWidth)) shouldBe true
                }
            }
        }

        // Feature: kingmoth, Property 60: Stage outcomes and daily energy
        test("Property 60: final phases match their conditions, pause changes nothing, daily energy subtracts") {
            checkAll(
                config,
                Arb.int(0..2),
                playerArb,
                Arb.long(),
                Arb.list(stageInput, 1..800),
            ) { stage, player, seed, inputs ->
                val engine = engineFor(stage)
                val def = game.campaign.stages[stage]
                val states = play(engine, engine.newStage(player, seed), inputs)
                states.forEach { s ->
                    when (s.phase) {
                        StagePhase.FAILED -> s.player.health shouldBe 0
                        StagePhase.COMPLETED -> (s.nextWave == def.waves.size && s.player.x >= def.endX) shouldBe true
                        StagePhase.ENERGY_EXHAUSTED -> (s.player.energy == 0 && s.waveActive) shouldBe true
                        StagePhase.RUNNING, StagePhase.PAUSED -> Unit
                    }
                }
                val last = states.last()
                val paused = engine.pause(last)
                engine.step(paused, listOf(Action.Move(Dir.RIGHT))).copy(events = emptyList()) shouldBe
                    paused.copy(events = emptyList())
                CampaignRules.remainingEnergy(player.energy, listOf(last.energySpent)) shouldBe last.player.energy
            }
            checkAll(config, Arb.int(0..2_000), Arb.list(Arb.int(0..500), 0..6)) { pool, spent ->
                CampaignRules.remainingEnergy(pool, spent) shouldBe maxOf(0, pool - spent.sum())
            }
        }

        // Feature: kingmoth, Property 57: Stage unlock
        test("Property 57: at most one unlock per day, only after completing the frontier, always a prefix") {
            val order = game.campaign.stages.map { it.id }
            val rule = game.campaign.unlock
            val dayArb =
                arbitrary {
                    Triple(
                        Arb.int(0..5).bind(),
                        DayActivity(Arb.long(0L..80L).bind(), Arb.long(0L..3_000L).bind()),
                        Arb.boolean().bind(),
                    )
                }
            checkAll(config, Arb.list(dayArb, 1..30)) { days ->
                var progress = CampaignProgress.start(order)
                var date = LocalDate.of(2026, 1, 1)
                days.forEach { (gap, activity, completeFrontier) ->
                    date = date.plusDays(gap.toLong())
                    if (completeFrontier) {
                        val frontier = progress.statuses.last { it.second != StageStatus.LOCKED }.first
                        progress = CampaignRules.record(progress, frontier, StageOutcome.COMPLETED)
                    }
                    val before = progress
                    progress = CampaignRules.unlockFor(progress, date, activity, rule)
                    val unlockedBefore = before.statuses.count { it.second != StageStatus.LOCKED }
                    val unlockedAfter = progress.statuses.count { it.second != StageStatus.LOCKED }
                    (unlockedAfter - unlockedBefore in 0..1) shouldBe true
                    if (unlockedAfter > unlockedBefore) {
                        CampaignRules.qualifies(activity, rule) shouldBe true
                        before.lastUnlockDay shouldBe (before.lastUnlockDay?.takeIf { it != date })
                    }
                    // A second attempt on the same day never unlocks another Stage.
                    CampaignRules.unlockFor(progress, date, activity, rule).let { again ->
                        if (unlockedAfter > unlockedBefore) again shouldBe progress
                    }
                    val locked = progress.statuses.map { it.second == StageStatus.LOCKED }
                    locked shouldBe locked.sorted()
                }
            }
        }

        // Feature: kingmoth, Property 61: Campaign sync revocation
        test("Property 61: a completion stands only when its records were accepted and the replay agrees") {
            val ids = (1..10).map { "r$it" }
            checkAll(
                config,
                Arb.set(Arb.element(ids), 0..10),
                Arb.set(Arb.element(ids), 0..10),
                Arb.enum<StageOutcome>(),
                Arb.enum<StageOutcome>(),
            ) { rejected, used, claimed, replayed ->
                val verdict = CampaignRules.verdict(rejected, used, claimed, replayed)
                val shouldStand = used.none { it in rejected } && claimed == replayed
                if (shouldStand) {
                    verdict shouldBe SyncVerdict.Accepted
                } else {
                    verdict.shouldBeInstanceOf<SyncVerdict.Revoked>().reason.isNotBlank() shouldBe true
                }
            }
        }
    })
