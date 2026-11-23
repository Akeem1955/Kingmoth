package com.kingmoth.core.config

import kotlinx.serialization.Serializable

/** One enemy placed in an Enemy_Wave, offset from the wave trigger position. */
@Serializable
public data class WaveEnemy(
    val enemyId: String,
    val offsetX: Int,
)

/** An Enemy_Wave that spawns when the player reaches [triggerX]. */
@Serializable
public data class EnemyWave(
    val triggerX: Int,
    val enemies: List<WaveEnemy>,
)

/** One Campaign Stage. Positions are in internal pixels along the Stage floor. */
@Serializable
public data class StageDef(
    val id: String,
    val name: String,
    val width: Int,
    val endX: Int,
    val backgroundId: String,
    val waves: List<EnemyWave>,
)

/** What a Calendar_Day's activity must reach to unlock the next Stage. */
@Serializable
public data class StageUnlockRule(
    val minCameraVerifiedReps: Int,
    val minVerifiedRunMeters: Long,
)

/** The Campaign configuration (`campaign.json`). */
@Serializable
public data class CampaignConfig(
    val version: Int,
    val viewWidth: Int,
    val scrollRegionLeft: Int,
    val scrollRegionRight: Int,
    val maxSimultaneousEnemies: Int,
    val unlock: StageUnlockRule,
    val stages: List<StageDef>,
) {
    /** Returns every rule this file breaks, checking enemy ids against [enemies]. */
    public fun problems(enemies: EnemiesConfig?): List<FieldProblem> {
        val p = Problems()
        p.positive(viewWidth.toLong(), "viewWidth")
        p.check(scrollRegionLeft in 0 until scrollRegionRight && scrollRegionRight <= viewWidth, "scrollRegion") {
            "must satisfy 0 <= left < right <= viewWidth"
        }
        p.positive(maxSimultaneousEnemies.toLong(), "maxSimultaneousEnemies")
        p.nonNegative(unlock.minCameraVerifiedReps.toLong(), "unlock.minCameraVerifiedReps")
        p.nonNegative(unlock.minVerifiedRunMeters, "unlock.minVerifiedRunMeters")
        p.check(stages.isNotEmpty(), "stages") { "must contain at least one Stage" }
        p.check(stages.map { it.id }.toSet().size == stages.size, "stages") { "Stage ids must be unique" }
        val enemyIds = enemies?.enemies?.map { it.id }?.toSet()
        stages.forEachIndexed { i, stage ->
            val field = "stages[$i]"
            p.check(stage.width >= viewWidth, "$field.width") { "must be at least viewWidth" }
            p.check(stage.endX in 0..stage.width, "$field.endX") { "must be inside the Stage" }
            p.check(stage.backgroundId.isNotBlank(), "$field.backgroundId") { "must name a background asset" }
            p.check(stage.waves.isNotEmpty(), "$field.waves") { "must contain at least one Enemy_Wave" }
            p.check(stage.waves.zipWithNext().all { (a, b) -> a.triggerX < b.triggerX }, "$field.waves") {
                "trigger positions must increase"
            }
            stage.waves.forEachIndexed { j, wave ->
                p.check(wave.triggerX in 0 until stage.endX, "$field.waves[$j].triggerX") { "must be before endX" }
                p.check(wave.enemies.isNotEmpty(), "$field.waves[$j].enemies") { "must not be empty" }
                wave.enemies.forEach { enemy ->
                    p.check(enemyIds == null || enemy.enemyId in enemyIds, "$field.waves[$j]") {
                        "enemy '${enemy.enemyId}' is not defined in enemies.json"
                    }
                }
            }
        }
        return p.all
    }
}

/** Relative weights the enemy AI uses to choose its next action. */
@Serializable
public data class AiWeights(
    val approach: Int,
    val attack: Int,
    val block: Int,
    val retreat: Int,
    val idle: Int,
) {
    /** The sum of all weights. */
    public val total: Int get() = approach + attack + block + retreat + idle
}

/** A computer-controlled enemy. */
@Serializable
public data class EnemyDef(
    val id: String,
    val spriteId: String,
    val health: Int,
    val armor: Int,
    val width: Int,
    val moveSpeedPerTick: Int,
    val attack: ActionDef,
    val decisionIntervalTicks: Int,
    val blockTicks: Int,
    val weights: AiWeights,
)

/** The enemy definitions (`enemies.json`). */
@Serializable
public data class EnemiesConfig(
    val version: Int,
    val enemies: List<EnemyDef>,
) {
    /** Returns every rule this file breaks. */
    public fun problems(): List<FieldProblem> {
        val p = Problems()
        p.check(enemies.isNotEmpty(), "enemies") { "must contain at least one enemy" }
        p.check(enemies.map { it.id }.toSet().size == enemies.size, "enemies") { "ids must be unique" }
        enemies.forEachIndexed { i, enemy ->
            val field = "enemies[$i]"
            p.check(enemy.spriteId.isNotBlank(), "$field.spriteId") { "must name a sprite asset" }
            p.positive(enemy.health.toLong(), "$field.health")
            p.nonNegative(enemy.armor.toLong(), "$field.armor")
            p.positive(enemy.width.toLong(), "$field.width")
            p.positive(enemy.moveSpeedPerTick.toLong(), "$field.moveSpeedPerTick")
            p.positive(enemy.attack.damage.toLong(), "$field.attack.damage")
            p.positive(enemy.attack.activeTicks.toLong(), "$field.attack.activeTicks")
            p.positive(enemy.decisionIntervalTicks.toLong(), "$field.decisionIntervalTicks")
            p.positive(enemy.blockTicks.toLong(), "$field.blockTicks")
            val w = enemy.weights
            p.check(listOf(w.approach, w.attack, w.block, w.retreat, w.idle).all { it >= 0 }, "$field.weights") {
                "must not be negative"
            }
            p.positive(w.total.toLong(), "$field.weights")
        }
        return p.all
    }
}
