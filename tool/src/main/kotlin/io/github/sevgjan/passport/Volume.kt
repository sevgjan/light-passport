package io.github.sevgjan.passport

import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.thelightphone.sdk.audio.LightAudio
import com.thelightphone.sdk.audio.LightAudioPlayer
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.gridUnitsAsDp
import kotlinx.coroutines.delay

/**
 * The volume keys set the phone's media volume, which is what this tool plays at. Without this,
 * LightOS takes the keys and changes the ringer instead, unless a media player is running.
 */
class VolumeKeys(private val audio: LightAudio) {
    private var player: LightAudioPlayer? = null
    var level by mutableFloatStateOf(0f)
        private set
    var changedAt by mutableLongStateOf(0L)
        private set

    fun isVolume(keyCode: Int) = keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN

    fun onKeyDown(keyCode: Int): Boolean {
        val dir = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> 1
            KeyEvent.KEYCODE_VOLUME_DOWN -> -1
            else -> return false
        }
        val p = player ?: runCatching { audio.newPlayer() }.getOrNull()?.also { player = it } ?: return true
        runCatching {
            val start = p.deviceVolume.value
            var target = start
            // One step of the phone's volume, whatever its range: nudge until the step changes.
            for (i in 0 until 20) {
                target = (target + dir * 0.02f).coerceIn(0f, 1f)
                p.setDeviceVolume(target)
                if (p.deviceVolume.value != start || target == 0f || target == 1f) break
            }
            level = p.deviceVolume.value
            changedAt = SystemClock.uptimeMillis()
        }
        return true
    }

    fun release() {
        runCatching { player?.release() }
        player = null
    }
}

/** A thin volume bar that shows for a moment after the volume keys are pressed. */
@Composable
fun VolumeBar(keys: VolumeKeys, modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf(false) }
    val at = keys.changedAt
    LaunchedEffect(at) {
        if (at == 0L) return@LaunchedEffect
        visible = true
        delay(1400)
        visible = false
    }
    // Takes no room: it hangs over whatever is below, so nothing moves when it shows.
    Box(modifier.fillMaxWidth().height(0.dp).zIndex(10f).wrapContentHeight(Alignment.Top, unbounded = true)) {
        if (visible) Column(Modifier.fillMaxWidth().background(Color.Black).padding(horizontal = 2f.gridUnitsAsDp(), vertical = 0.4f.gridUnitsAsDp()), horizontalAlignment = Alignment.CenterHorizontally) {
            LightText(text = "volume ${(keys.level * 100).toInt()}%", variant = LightTextVariant.Fine)
            Box(Modifier.fillMaxWidth().padding(top = 4.dp).height(6.dp).background(Color(0xFF333333))) {
                Box(Modifier.fillMaxWidth(keys.level.coerceIn(0f, 1f)).fillMaxHeight().background(Color.White))
            }
        }
    }
}
