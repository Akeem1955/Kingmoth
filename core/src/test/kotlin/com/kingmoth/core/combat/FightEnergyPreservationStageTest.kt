package com.kingmoth.core.combat

import com.kingmoth.core.campaign.CampaignRules
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeInRange
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.choice
import io.kotest.property.arbitrary.constant
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll

private fun stageEngine(index: Int) =
    StageEngine(preservedTable, preservedGame.campaign, preservedGame.enemies, preservedGame.campaign.stages[index])

private val stageIndexArb: Arb<Int> by lazy { Arb.int(0 until preservedGame.campaign.stages.size) }

/** Stage players, with low pools common so the pool runs out. A Stage ignores the roster Fighter. */
private val stagePlayerArb: Arb<FighterInit> by lazy {
    preservedFighterArb(Arb.choice(Arb.int(0..30), Arb.int(0..900)), Arb.int(1..200))
}

/** Mostly walks right and attacks so waves spawn, mixed with every Match action, jump and crouch included. */
private val stageLogArb: Arb<List<List<Action>>> =
    Arb.list(
        Arb.choice(
            Arb.constant(listOf(Action.Move(Dir.RIGHT))),
            Arb.constant(listOf(Action.Move(Dir.RIGHT))),
            Arb.constant(listOf(Action.Attack(AttackKind.PUNCH))),
            Arb.list(matchActionArb, 0..2),
        ),
        1..800,
    )

private val jumpAndCrouch: Set<Action> = setOf(Action.Jump, Action.CrouchStart, Action.CrouchEnd)

private fun StageEngine.playStage(
    start: StageState,
    log: List<List<Action>>,
): List<StageState> = log.runningFold(start) { s, input -> step(s, input) }

/**
 * Preservation properties for the fight-energy-actions-fix spec (Property 2) on Campaign Stages, which keep one
 * Energy_Pool for the whole Stage and have no jump or crouch. Written before the fix and kept valid after it: the
 * fix gives `StageEngine` no energy split.
 *
 * Observed on the unfixed engine with the bundled Stages: the player starts with the whole pool, energy only goes
 * down, `CampaignRules.remainingEnergy` of the pool and the energy spent always equals the player's energy, and a
 * log with every jump and crouch removed replays to exactly the same states.
 */
class FightEnergyPreservationStageTest :
    FunSpec({
        test("Property 2 (Stage energy): a Stage uses one pool, and the remaining energy matches the player") {
            checkAll(
                preservedConfig,
                stageIndexArb,
                stagePlayerArb,
                Arb.long(),
                stageLogArb,
            ) { stage, player, seed, log ->
                val engine = stageEngine(stage)
                val start = engine.newStage(player, seed)
                start.player.energy shouldBe player.energy
                val states = engine.playStage(start, log)
                states.forEach { s ->
                    s.player.startEnergy shouldBe player.energy
                    s.player.energy shouldBeInRange 0..player.energy
                    CampaignRules.remainingEnergy(player.energy, listOf(s.energySpent)) shouldBe s.player.energy
                }
                states.zipWithNext().forEach { (before, after) ->
                    after.player.energy shouldBeLessThanOrEqual before.player.energy
                }
            }
        }

        test("Property 2 (Stage controls): jump and crouch inputs change nothing in a Stage") {
            checkAll(
                preservedConfig,
                stageIndexArb,
                stagePlayerArb,
                Arb.long(),
                stageLogArb,
            ) { stage, player, seed, log ->
                val engine = stageEngine(stage)
                val withJumps = engine.playStage(engine.newStage(player, seed), log)
                val without = engine.playStage(engine.newStage(player, seed), log.map { it - jumpAndCrouch })
                withJumps shouldBe without
                withJumps.all { it.player.airTick == null && !it.player.crouching } shouldBe true
            }
        }
    })
