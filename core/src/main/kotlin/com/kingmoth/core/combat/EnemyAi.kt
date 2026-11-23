package com.kingmoth.core.combat

import com.kingmoth.core.config.AiWeights
import com.kingmoth.core.config.CombatTable
import com.kingmoth.core.config.EnemyDef

/** Chooses and performs enemy actions. Every random choice draws from the Stage's [SplitMix64]. */
internal class EnemyAi(
    private val table: CombatTable,
) {
    /** Advances every enemy one tick: decide, move, attack and resolve hits on the player. */
    fun act(
        state: StageState,
        defs: Map<String, EnemyDef>,
        bounds: IntRange,
        events: MutableList<StageEvent>,
    ): StageState {
        var rng = state.rng
        var player = state.player
        val enemies =
            state.enemies.map { enemy ->
                val def = defs.getValue(enemy.defId)
                val (decided, nextRng) = decide(enemy, def, player.x, rng)
                rng = nextRng
                val moved = move(decided, def, player.x).let { it.copy(x = it.x.coerceIn(bounds)) }
                val (attacked, damage) = attack(moved, def, player)
                if (damage != null) {
                    events += StageEvent.PlayerHit(damage, player.blocking)
                    player = player.copy(health = (player.health - damage).coerceAtLeast(0))
                }
                attacked
            }
        return state.copy(enemies = enemies, player = player, rng = rng)
    }

    private fun decide(
        enemy: EnemyState,
        def: EnemyDef,
        playerX: Int,
        rng: SplitMix64,
    ): Pair<EnemyState, SplitMix64> {
        val facing = if (playerX >= enemy.x) Dir.RIGHT else Dir.LEFT
        if (enemy.intentTicksLeft > 0 || enemy.attackElapsed != null) {
            return enemy.copy(facing = facing, intentTicksLeft = (enemy.intentTicksLeft - 1).coerceAtLeast(0)) to rng
        }
        val (roll, next) = rng.nextInt(def.weights.total)
        val inReach = kotlin.math.abs(playerX - enemy.x) <= def.attack.reach
        val picked = pick(def.weights, roll)
        // An enemy out of reach walks in instead of swinging at the air.
        val intent = if (picked == EnemyIntent.ATTACK && !inReach) EnemyIntent.APPROACH else picked
        val ticks = if (intent == EnemyIntent.BLOCK) def.blockTicks else def.decisionIntervalTicks
        return enemy.copy(facing = facing, intent = intent, intentTicksLeft = ticks) to next
    }

    private fun pick(
        weights: AiWeights,
        roll: Int,
    ): EnemyIntent {
        val ordered =
            listOf(
                EnemyIntent.APPROACH to weights.approach,
                EnemyIntent.ATTACK to weights.attack,
                EnemyIntent.BLOCK to weights.block,
                EnemyIntent.RETREAT to weights.retreat,
                EnemyIntent.IDLE to weights.idle,
            )
        var remaining = roll
        ordered.forEach { (intent, weight) ->
            if (remaining < weight) return intent
            remaining -= weight
        }
        return EnemyIntent.IDLE
    }

    private fun move(
        enemy: EnemyState,
        def: EnemyDef,
        playerX: Int,
    ): EnemyState {
        val toward = if (playerX >= enemy.x) 1 else -1
        val step =
            when (enemy.intent) {
                EnemyIntent.APPROACH -> if (kotlin.math.abs(playerX - enemy.x) > table.fighterWidth) toward else 0
                EnemyIntent.RETREAT -> -toward
                EnemyIntent.ATTACK, EnemyIntent.BLOCK, EnemyIntent.IDLE -> 0
            }
        return if (enemy.attackElapsed == null) enemy.copy(x = enemy.x + step * def.moveSpeedPerTick) else enemy
    }

    /** Starts or advances an attack. Returns the enemy and the damage it dealt to the player this tick. */
    private fun attack(
        enemy: EnemyState,
        def: EnemyDef,
        player: FighterState,
    ): Pair<EnemyState, Int?> {
        val a = def.attack
        val elapsed = enemy.attackElapsed ?: if (enemy.intent == EnemyIntent.ATTACK) 0 else return enemy to null
        val active = elapsed >= a.startupTicks && elapsed < a.startupTicks + a.activeTicks
        val inReach = kotlin.math.abs(player.x - enemy.x) <= a.reach
        val damage =
            if (active && inReach && !enemy.attackConnected) {
                Damage.dealt(a.damage, player.armor, player.blocking, table.blockReductionPct)
            } else {
                null
            }
        val next = elapsed + 1
        val done = next >= a.startupTicks + a.activeTicks + a.recoveryTicks
        val updated =
            if (done) {
                enemy.copy(
                    attackElapsed = null,
                    attackConnected = false,
                    intent = EnemyIntent.IDLE,
                    intentTicksLeft = 0,
                )
            } else {
                enemy.copy(attackElapsed = next, attackConnected = enemy.attackConnected || damage != null)
            }
        return updated to damage
    }
}
