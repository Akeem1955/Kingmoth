package com.kingmoth.feature.fitness

import com.kingmoth.core.activity.NutrientMath
import com.kingmoth.data.WaterUnit

/** The dashboard's greeting for [hour] of the day. */
internal fun greeting(hour: Int): String =
    when (hour) {
        in MORNING_STARTS until AFTERNOON_STARTS -> "Good morning"
        in AFTERNOON_STARTS until EVENING_STARTS -> "Good afternoon"
        else -> "Good evening"
    }

internal fun name(enumName: String) = enumName.lowercase().replace('_', ' ')

internal fun water(
    ml: Int,
    unit: WaterUnit,
): String =
    when (unit) {
        WaterUnit.FL_OZ -> "%.0f fl oz".format(NutrientMath.mlToFlOz(ml))
        WaterUnit.ML -> "$ml ml"
    }

private const val MORNING_STARTS = 5
private const val AFTERNOON_STARTS = 12
private const val EVENING_STARTS = 18
