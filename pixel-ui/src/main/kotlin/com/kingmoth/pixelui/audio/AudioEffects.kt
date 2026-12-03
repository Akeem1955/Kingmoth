package com.kingmoth.pixelui.audio

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect

/** Plays [music] while this composable is shown, then hands the music back to the screen underneath. */
@Composable
fun MusicWhileShown(music: Music) {
    val audio = LocalGameAudio.current
    DisposableEffect(audio, music) {
        val claim = audio.claim(music)
        onDispose { claim.release() }
    }
}

/** [action] that first plays [sfx], for buttons and taps. */
@Composable
fun withSound(
    sfx: Sfx,
    action: () -> Unit,
): () -> Unit {
    val audio = LocalGameAudio.current
    return {
        audio.play(sfx)
        action()
    }
}
