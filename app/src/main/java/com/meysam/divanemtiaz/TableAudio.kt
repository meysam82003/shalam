package com.meysam.divanemtiaz

import android.content.Context
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import java.io.File

data class SoundChoice(val path:String,val label:String) { val isSet get()=path.isNotBlank() }
class TableAudio(private val context:Context) {
    private var cue: MediaPlayer? = null
    private var music: MediaPlayer? = null

    var volume: Float = 1f
    var musicVolume: Float = 0.35f

    val soundsDir: File get() = File(context.filesDir, "table_sounds").apply { mkdirs() }

    private fun create(choice: SoundChoice): MediaPlayer? = runCatching {
                val file = File(choice.path)
                if (!file.exists()) null else MediaPlayer.create(context, Uri.fromFile(file))
    }.getOrNull()

    /** Plays one cue (stopping the previous one). Returns false when nothing could be played. */
    fun play(choice: SoundChoice?, onDone: (() -> Unit)? = null): Boolean {
        stopCue()
        if (choice == null || !choice.isSet) return false
        val player = create(choice) ?: return false
        cue = player
        music?.setVolume(musicVolume * 0.12f, musicVolume * 0.12f)
        player.setVolume(volume, volume)
        player.setOnCompletionListener {
            if (cue === it) { cue = null; restoreMusic() }
            it.release()
            onDone?.invoke()
        }
        player.setOnErrorListener { _, _, _ -> stopCue(); onDone?.invoke(); true }
        runCatching { player.start() }.onFailure { player.release(); cue = null; restoreMusic(); return false }
        return true
    }

    fun stopCue() {
        cue?.let { runCatching { it.stop() }; it.release() }
        cue = null
        restoreMusic()
    }

    private fun restoreMusic() { runCatching { music?.setVolume(musicVolume, musicVolume) } }

    val isPlaying: Boolean get() = runCatching { cue?.isPlaying == true }.getOrDefault(false)

    /** Looping background music for the night; [choice] NONE stops it. */
    fun startMusic(choice: SoundChoice?) {
        stopMusic()
        if (choice == null || !choice.isSet) return
        val player = create(choice) ?: return
        player.isLooping = true
        val level = if (cue != null) musicVolume * 0.12f else musicVolume
        player.setVolume(level, level)
        runCatching { player.start() }.onFailure { player.release(); return }
        music = player
    }

    fun stopMusic() {
        music?.let { runCatching { it.stop() }; it.release() }
        music = null
    }

    val musicPlaying: Boolean get() = music != null

    /** Copies a picked audio file into the app so it keeps working after the original moves. */
    fun importFile(uri: Uri, key: String): File? = runCatching {
        val name = "file_${key}_${System.currentTimeMillis()}"
        val target = File(soundsDir, name)
        context.contentResolver.openInputStream(uri)!!.use { input -> target.outputStream().use { input.copyTo(it) } }
        if (target.length() == 0L) { target.delete(); null } else target
    }.getOrNull()

    fun release() {
        stopCue()
        stopMusic()
    }

    companion object {
        const val STREAM = AudioManager.STREAM_MUSIC
    }
}
