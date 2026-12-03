package com.kingmoth.pixelui

import com.kingmoth.core.config.SpecialEffect

/** One line on what a special does, from its configured effect, for selection screens. */
fun specialDescription(effect: SpecialEffect): String =
    when (effect) {
        is SpecialEffect.Armor -> "Armors up: takes only ${effect.damageTakenPct}% damage while it lands."
        is SpecialEffect.Dash -> "Dashes in at the opponent as it strikes."
        SpecialEffect.Counter -> "Absorbs every hit while it winds up."
        is SpecialEffect.Heal -> "Heals ${effect.health} health as it strikes."
        is SpecialEffect.Projectile -> "Fires a long-range shot across the Arena."
    }
