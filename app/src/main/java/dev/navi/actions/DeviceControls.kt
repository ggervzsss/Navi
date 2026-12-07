package dev.navi.actions

import android.content.Context
import android.media.AudioManager
import android.provider.Settings
import kotlin.math.roundToInt

data class Level(val value: Int, val min: Int, val max: Int, val fixed: Boolean = false) {
    val percent get() = (100f * (value - min) / (max - min).coerceAtLeast(1)).roundToInt()
}

/** A level a slider can show and set directly. [set] returns a message when Android refuses. */
interface LevelControl {
    fun read(): Level?
    fun set(value: Int): String?
}

class MediaVolume(context: Context) : LevelControl {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val stream = AudioManager.STREAM_MUSIC
    override fun set(value: Int): String? {
        val current = read() ?: return "Media volume is unavailable."
        return if (current.value == value) null else change(value - current.value)
    }
    override fun read(): Level? = try {
        Level(audio.getStreamVolume(stream), audio.getStreamMinVolume(stream), audio.getStreamMaxVolume(stream), audio.isVolumeFixed)
    } catch (_: RuntimeException) { null }

    fun change(delta: Int): String? {
        val level = read() ?: return "Media volume is unavailable."
        if (level.fixed || level.max <= level.min) return "This device has fixed media volume."
        val target = (level.value + delta).coerceIn(level.min, level.max)
        return try {
            audio.setStreamVolume(stream, target, 0)
            if (read()?.value == target) null else "Android limited the media volume."
        } catch (_: RuntimeException) { "Android could not change media volume." }
    }
}

sealed interface BrightnessState {
    data class Manual(val level: Level) : BrightnessState
    data object Adaptive : BrightnessState
    data object NeedsAccess : BrightnessState
    data object Unavailable : BrightnessState
}

class DisplayBrightness(private val context: Context) {
    private val resolver = context.contentResolver
    /** Direct control exists only in manual mode with the settings grant. */
    val level = object : LevelControl {
        override fun read() = (this@DisplayBrightness.read() as? BrightnessState.Manual)?.level
        override fun set(value: Int): String? {
            val current = read() ?: return change(0)
            return if (current.value == value) null else change(value - current.value)
        }
    }
    fun read(): BrightnessState = try {
        val mode = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE)
        when {
            mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC -> BrightnessState.Adaptive
            mode != Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL -> BrightnessState.Unavailable
            !Settings.System.canWrite(context) -> BrightnessState.NeedsAccess
            else -> {
                val value = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS)
                if (value in 0..255) BrightnessState.Manual(Level(value, 1, 255)) else BrightnessState.Unavailable
            }
        }
    } catch (_: Settings.SettingNotFoundException) { BrightnessState.Unavailable }
      catch (_: SecurityException) { BrightnessState.Unavailable }

    fun change(delta: Int): String? {
        val current = read() as? BrightnessState.Manual ?: return "Direct brightness is unavailable. Open Display settings."
        val next = (current.level.value + delta).coerceIn(1, 255)
        return try {
            if (Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, next)) null else "Android declined the brightness change."
        } catch (_: SecurityException) { "Settings access changed. Open Display settings." }
    }
}
