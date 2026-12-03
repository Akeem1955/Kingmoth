package com.kingmoth.core.config

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** What a special move does beyond its hit. */
@Serializable
public sealed interface SpecialEffect {
    /** Incoming damage is cut to [damageTakenPct] percent while the special runs. */
    @Serializable
    @SerialName("armor")
    public data class Armor(
        val damageTakenPct: Int,
    ) : SpecialEffect

    /** The Fighter dashes [pxPerTick] toward the opponent during the startup. */
    @Serializable
    @SerialName("dash")
    public data class Dash(
        val pxPerTick: Int,
    ) : SpecialEffect

    /** Hits taken during the startup are absorbed: they deal no damage. */
    @Serializable
    @SerialName("counter")
    public data object Counter : SpecialEffect

    /** When the special becomes active, the Fighter regains [health], up to its health at the round start. */
    @Serializable
    @SerialName("heal")
    public data class Heal(
        val health: Int,
    ) : SpecialEffect

    /**
     * A projectile launched on the special's first active tick. It flies [pxPerTick] along the floor, hits the
     * opponent when it reaches them (unless their stance dodges its hit level), and vanishes on the hit or after the
     * special's reach.
     */
    @Serializable
    @SerialName("projectile")
    public data class Projectile(
        val pxPerTick: Int,
    ) : SpecialEffect
}

/** A Fighter's unique special move. It replaces the combo for that Fighter in a Match. */
@Serializable
public data class SpecialDef(
    val name: String,
    val action: ActionDef,
    val hitLevel: HitLevel,
    val effect: SpecialEffect,
)

/** One selectable Fighter. Its stats still come from the player's workouts; only the special is its own. */
@Serializable
public data class FighterDef(
    val id: String,
    val name: String,
    val special: SpecialDef,
)

/** The Fighter roster (`fighters.json`). */
@Serializable
public data class FightersConfig(
    val version: Int,
    val fighters: List<FighterDef>,
) {
    /** Fighters by id. */
    public val byId: Map<String, FighterDef> get() = fighters.associateBy { it.id }

    /** Returns every rule this file breaks. */
    public fun problems(): List<FieldProblem> {
        val p = Problems()
        p.check(fighters.isNotEmpty(), "fighters") { "must list at least one Fighter" }
        p.check(fighters.map { it.id }.toSet().size == fighters.size, "fighters") { "ids must be unique" }
        fighters.forEach { f ->
            val field = "fighters.${f.id}.special"
            p.check(f.id.matches(ID), "fighters.${f.id}.id") { "must be lowercase letters, digits and underscores" }
            p.check(f.name.isNotBlank(), "fighters.${f.id}.name") { "must not be blank" }
            p.check(f.special.name.isNotBlank(), "$field.name") { "must not be blank" }
            val a = f.special.action
            p.positive(a.energyCost.toLong(), "$field.action.energyCost")
            p.positive(a.damage.toLong(), "$field.action.damage")
            p.positive(a.reach.toLong(), "$field.action.reach")
            p.nonNegative(a.startupTicks.toLong(), "$field.action.startupTicks")
            p.positive(a.activeTicks.toLong(), "$field.action.activeTicks")
            p.nonNegative(a.recoveryTicks.toLong(), "$field.action.recoveryTicks")
            when (val e = f.special.effect) {
                is SpecialEffect.Armor ->
                    p.check(e.damageTakenPct in 0..MAX_SPECIAL_PCT, "$field.effect.damageTakenPct") {
                        "must be between 0 and 100"
                    }
                is SpecialEffect.Dash -> p.positive(e.pxPerTick.toLong(), "$field.effect.pxPerTick")
                is SpecialEffect.Heal -> p.positive(e.health.toLong(), "$field.effect.health")
                SpecialEffect.Counter -> p.positive(a.startupTicks.toLong(), "$field.action.startupTicks")
                is SpecialEffect.Projectile -> p.positive(e.pxPerTick.toLong(), "$field.effect.pxPerTick")
            }
        }
        return p.all
    }
}

private const val MAX_SPECIAL_PCT = 100
private val ID = Regex("[a-z0-9_]+")
