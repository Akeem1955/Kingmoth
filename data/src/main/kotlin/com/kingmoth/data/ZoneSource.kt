package com.kingmoth.data

import java.time.ZoneId

/** The player's time zone, which defines every Calendar_Day. */
fun interface ZoneSource {
    /** The current zone. */
    fun zone(): ZoneId
}
