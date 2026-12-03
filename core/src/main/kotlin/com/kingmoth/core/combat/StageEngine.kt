package com.kingmoth.core.combat

import com.kingmoth.core.config.CampaignConfig
import com.kingmoth.core.config.CombatTable
import com.kingmoth.core.config.EnemiesConfig
import com.kingmoth.core.config.EnemyDef
import com.kingmoth.core.config.StageDef

/** What an enemy is currently trying to do. */
public enum class EnemyIntent {
    APPROACH,
    ATTACK,
    BLOCK,
    RETREAT,
    IDLE,
}

/** One computer-controlled enemy in a Stage. */
public data class EnemyState(
    val id: Int,
    val defId: String,
    val x: Int,
    val health: Int,
    val facing: Dir,
    val intent: EnemyIntent,
    val intentTicksLeft: Int,
    val attackElapsed: Int?,
    val attackConnected: Boolean,
)

/** The phase of a Stage. Every phase except [RUNNING] and [PAUSED] is final. */
public enum class StagePhase {
    RUNNING,
    PAUSED,
    COMPLETED,
    FAILED,
    ENERGY_EXHAUSTED,
}

/** Stage-only events, alongside the shared [CombatEvent]s. */
public sealed interface StageEvent {
    /** An Enemy_Wave spawned and the scroll is locked until it is cleared. */
    public data class WaveStarted(
        val index: Int,
    ) : StageEvent

    /** An Enemy_Wave was cleared and the scroll is unlocked. */
    public data class WaveCleared(
        val index: Int,
    ) : StageEvent

    /** An enemy was defeated. */
    public data class EnemyDefeated(
        val defId: String,
    ) : StageEvent

    /** An enemy hit the player. */
    public data class PlayerHit(
        val damage: Int,
        val blocked: Boolean,
    ) : StageEvent

    /** A combat event from the player's own actions. */
    public data class Combat(
        val event: CombatEvent,
    ) : StageEvent
}

/** The full Stage state. Advanced only by [StageEngine.step]. */
public data class StageState(
    val tick: Long,
    val cameraX: Int,
    val player: FighterState,
    val enemies: List<EnemyState>,
    val pendingSpawns: List<EnemyState>,
    val nextWave: Int,
    val waveActive: Boolean,
    val nextEnemyId: Int,
    val enemiesDefeated: Int,
    val rng: SplitMix64,
    val phase: StagePhase,
    val events: List<StageEvent>,
) {
    /** Energy spent so far: the starting Energy_Pool minus what is left. */
    public val energySpent: Int get() = player.startEnergy - player.energy
}

/**
 * A pure, deterministic side-scrolling Stage. All randomness comes from the seed passed to [newStage], so a Stage
 * replays identically from its seed and input log.
 */
public class StageEngine(
    private val table: CombatTable,
    private val campaign: CampaignConfig,
    enemies: EnemiesConfig,
    private val stage: StageDef,
) {
    private val enemyDefs: Map<String, EnemyDef> = enemies.enemies.associateBy { it.id }
    private val rules = FighterRules(table)
    private val ai = EnemyAi(table)
    private val maxCameraX = stage.width - campaign.viewWidth

    /** A new Stage with the player at the left edge. */
    public fun newStage(
        player: FighterInit,
        seed: Long,
    ): StageState {
        require(player.health > 0) { "a Fighter with no health cannot enter a Stage" }
        val fighter =
            FighterState(
                x = table.fighterWidth,
                facing = Dir.RIGHT,
                health = player.health,
                maxHealth = maxOf(player.stats.health, player.health),
                armor = player.stats.armor,
                attack = player.stats.attack,
                energy = player.energy,
                startEnergy = player.energy,
                action = null,
                blocking = false,
                indicatorTicks = 0,
            )
        return StageState(
            0,
            0,
            fighter,
            emptyList(),
            emptyList(),
            0,
            false,
            0,
            0,
            SplitMix64(seed),
            StagePhase.RUNNING,
            emptyList(),
        )
    }

    /** Pauses a running Stage. Nothing changes while paused. */
    public fun pause(state: StageState): StageState =
        if (state.phase ==
            StagePhase.RUNNING
        ) {
            state.copy(phase = StagePhase.PAUSED)
        } else {
            state
        }

    /** Resumes a paused Stage. */
    public fun resume(state: StageState): StageState =
        if (state.phase ==
            StagePhase.PAUSED
        ) {
            state.copy(phase = StagePhase.RUNNING)
        } else {
            state
        }

    /** Advances one tick. Paused and finished Stages are returned unchanged apart from cleared events. */
    public fun step(
        state: StageState,
        inputs: List<Action>,
    ): StageState {
        if (state.phase != StagePhase.RUNNING) return state.copy(events = emptyList())
        val events = mutableListOf<StageEvent>()
        val combat = mutableListOf<CombatEvent>()
        var s = state.copy(tick = state.tick + 1, events = emptyList())
        // Stages have no dash, jump or crouch: enemy attacks ignore height, so these inputs are Match-only.
        val stageInputs =
            inputs.filterNot {
                it is Action.Dash || it == Action.Jump || it == Action.CrouchStart || it == Action.CrouchEnd
            }
        s = s.copy(player = rules.applyInputs(s.player, stageInputs, Side.A, combat))
        s = movePlayer(s, inputs)
        s = spawnWave(s, events)
        s = ai.act(s, enemyDefs, s.cameraX..(s.cameraX + campaign.viewWidth), events)
        s = playerAttacks(s, combat, events)
        s = clearWave(s, events)
        s = s.copy(player = rules.advanceAction(s.player))
        events += combat.map { StageEvent.Combat(it) }
        return finish(s).copy(events = events)
    }

    private fun movePlayer(
        state: StageState,
        inputs: List<Action>,
    ): StageState {
        val dir = inputs.filterIsInstance<Action.Move>().lastOrNull()?.dir
        val p = state.player
        if (dir == null || p.action != null || p.blocking) return state
        val view = state.cameraX..(state.cameraX + campaign.viewWidth)
        val x = (p.x + dir.sign * table.moveSpeedPerTick).coerceIn(0, stage.width).coerceIn(view)
        val moved = state.copy(player = p.copy(x = x, facing = dir))
        return if (moved.waveActive) moved else moved.copy(cameraX = follow(moved.cameraX, x))
    }

    /** Keeps the player inside the central scroll region by moving the camera. */
    private fun follow(
        cameraX: Int,
        playerX: Int,
    ): Int {
        val screenX = playerX - cameraX
        val wanted =
            when {
                screenX > campaign.scrollRegionRight -> playerX - campaign.scrollRegionRight
                screenX < campaign.scrollRegionLeft -> playerX - campaign.scrollRegionLeft
                else -> cameraX
            }
        return wanted.coerceIn(0, maxCameraX)
    }

    private fun spawnWave(
        state: StageState,
        events: MutableList<StageEvent>,
    ): StageState {
        val wave = stage.waves.getOrNull(state.nextWave)
        val pending =
            if (!state.waveActive && wave != null && state.player.x >= wave.triggerX) {
                events += StageEvent.WaveStarted(state.nextWave)
                wave.enemies.mapIndexed { i, placed ->
                    val def = enemyDefs.getValue(placed.enemyId)
                    val x = (wave.triggerX + placed.offsetX).coerceIn(state.cameraX, state.cameraX + campaign.viewWidth)
                    EnemyState(state.nextEnemyId + i, def.id, x, def.health, Dir.LEFT, EnemyIntent.IDLE, 0, null, false)
                }
            } else {
                emptyList()
            }
        val started = pending.isNotEmpty()
        val queue = state.pendingSpawns + pending
        val room = (campaign.maxSimultaneousEnemies - state.enemies.size).coerceAtLeast(0)
        return state.copy(
            enemies = state.enemies + queue.take(room),
            pendingSpawns = queue.drop(room),
            waveActive = state.waveActive || started,
            nextEnemyId = state.nextEnemyId + pending.size,
        )
    }

    private fun playerAttacks(
        state: StageState,
        combat: MutableList<CombatEvent>,
        events: MutableList<StageEvent>,
    ): StageState {
        val p = state.player
        val target =
            state.enemies.filter { rules.hitThisTick(p, it.x) != null }.minByOrNull {
                kotlin.math.abs(
                    it.x - p.x,
                )
            }
        val base = target?.let { rules.hitThisTick(p, it.x) } ?: return state
        val def = enemyDefs.getValue(target.defId)
        val blocking = target.intent == EnemyIntent.BLOCK
        val damage = Damage.dealt(base, def.armor, blocking, table.blockReduction(p))
        combat += CombatEvent.Hit(Side.A, damage, blocking)
        val hurt = target.copy(health = (target.health - damage).coerceAtLeast(0))
        val alive = state.enemies.map { if (it.id == target.id) hurt else it }.filter { it.health > 0 }
        if (hurt.health == 0) events += StageEvent.EnemyDefeated(hurt.defId)
        return state.copy(
            player = p.copy(action = p.action?.copy(connected = true)),
            enemies = alive,
            enemiesDefeated = state.enemiesDefeated + if (hurt.health == 0) 1 else 0,
        )
    }

    private fun clearWave(
        state: StageState,
        events: MutableList<StageEvent>,
    ): StageState {
        val cleared = state.waveActive && state.enemies.isEmpty() && state.pendingSpawns.isEmpty()
        if (!cleared) return state
        events += StageEvent.WaveCleared(state.nextWave)
        return state.copy(waveActive = false, nextWave = state.nextWave + 1)
    }

    private fun finish(state: StageState): StageState {
        val allWavesDone = state.nextWave >= stage.waves.size && !state.waveActive
        val phase =
            when {
                state.player.health == 0 -> StagePhase.FAILED
                allWavesDone && state.player.x >= stage.endX -> StagePhase.COMPLETED
                state.player.energy == 0 && state.waveActive -> StagePhase.ENERGY_EXHAUSTED
                else -> StagePhase.RUNNING
            }
        return state.copy(phase = phase)
    }
}
