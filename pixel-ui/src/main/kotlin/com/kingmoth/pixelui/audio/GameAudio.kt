package com.kingmoth.pixelui.audio

import android.content.res.AssetManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import androidx.compose.runtime.staticCompositionLocalOf

/** A short sound effect, shipped as `assets/sounds/sfx/<file>.wav`. */
enum class Sfx(
    val file: String,
) {
    PUNCH_HIT("punch_hit"),
    KICK_HIT("kick_hit"),
    SPECIAL_HIT("special_hit"),
    WHIFF("whiff"),
    BLOCK("block"),
    DASH("dash"),
    JUMP("jump"),
    LAND("land"),
    SPECIAL_CHARGE("special_charge"),
    NO_ENERGY("no_energy"),
    KO("ko"),
    ROUND_BELL("round_bell"),
    ROUND_START("round_start"),
    WIN("win"),
    LOSE("lose"),
    DRAW("draw"),
    UI_TAP("ui_tap"),
    UI_CONFIRM("ui_confirm"),
    UI_BACK("ui_back"),
    UI_SELECT("ui_select"),
    FIGHT_BUTTON("fight_button"),
    REP_COUNTED("rep_counted"),
    LEVEL_UP("level_up"),
}

/** A looping music track, shipped as `assets/sounds/music/<file>.mp3`. */
enum class Music(
    val file: String,
) {
    MENU("music_menu"),
    FIGHT("music_fight"),
    WORKOUT("music_workout"),
}

/** A screen's request for a music track. Releasing it hands the music back to the screen underneath. */
fun interface MusicClaim {
    /** Gives the music back. */
    fun release()
}

/**
 * The app's sound: effects through a [SoundPool], decoded once at startup, and one looping music track at a time.
 * Screens claim the track they want; the most recent claim plays, so closing a fight returns to the menu music.
 * Everything runs on the main thread.
 */
class GameAudio(
    private val assets: AssetManager,
) {
    private val attributes =
        AudioAttributes
            .Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
    private val pool = SoundPool.Builder().setMaxStreams(MAX_STREAMS).setAudioAttributes(attributes).build()
    private val effects: Map<Sfx, Int> =
        Sfx.entries.associateWith { sfx -> assets.openFd("$SFX_DIR/${sfx.file}.wav").use { pool.load(it, 1) } }
    private val claims = mutableListOf<Pair<Any, Music>>()
    private var player: MediaPlayer? = null
    private var current: Music? = null
    private var inForeground = true

    /** Plays [sfx] once. */
    fun play(sfx: Sfx) {
        pool.play(effects.getValue(sfx), 1f, 1f, 1, 0, 1f)
    }

    /** Asks for [music] until the returned claim is released. */
    fun claim(music: Music): MusicClaim {
        val token = Any()
        claims += token to music
        refresh()
        return MusicClaim {
            claims.removeAll { it.first === token }
            refresh()
        }
    }

    /** The app went to the background: the music stops until [resume]. */
    fun pause() {
        inForeground = false
        player?.pause()
    }

    /** The app is back in the foreground. */
    fun resume() {
        inForeground = true
        player?.start()
    }

    private fun refresh() {
        val wanted = claims.lastOrNull()?.second
        if (wanted == current) return
        player?.release()
        player = null
        current = wanted
        if (wanted == null) return
        val next = MediaPlayer()
        assets.openFd("$MUSIC_DIR/${wanted.file}.mp3").use { next.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
        next.setAudioAttributes(
            AudioAttributes
                .Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build(),
        )
        next.isLooping = true
        next.setVolume(MUSIC_VOLUME, MUSIC_VOLUME)
        next.setOnPreparedListener { if (player === it && inForeground) it.start() }
        next.prepareAsync()
        player = next
    }

    private companion object {
        const val SFX_DIR = "sounds/sfx"
        const val MUSIC_DIR = "sounds/music"
        const val MAX_STREAMS = 8

        // Music sits under the effects so hits and the announcer bell stay clear.
        const val MUSIC_VOLUME = 0.45f
    }
}

/** The app's [GameAudio]. The activity provides it around the whole UI. */
val LocalGameAudio = staticCompositionLocalOf<GameAudio> { error("GameAudio is only available inside the app UI") }
