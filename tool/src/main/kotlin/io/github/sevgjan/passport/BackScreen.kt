package io.github.sevgjan.passport

import android.Manifest
import android.graphics.BitmapFactory
import android.view.KeyEvent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import com.thelightphone.sdk.LightMedia
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.audio.DefaultLightAudio
import com.thelightphone.sdk.audio.LightAudioPlayer
import com.thelightphone.sdk.audio.LightAudioRecorder
import com.thelightphone.sdk.checkPermission
import com.thelightphone.sdk.rememberPermissionRequestLauncher
import com.thelightphone.sdk.shared.LightServiceMethod
import com.thelightphone.sdk.shared.asKotlinResult
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightBottomBar
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightScrollView
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTheme
import com.thelightphone.sdk.ui.LightThemeController
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.lightClickable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
private fun Page(title: String, sub: String?, onBack: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val themeColors by LightThemeController.colors.collectAsState()
    LightTheme(colors = themeColors) {
        Column(Modifier.fillMaxSize().background(LightThemeTokens.colors.background)) {
            LightTopBar(
                leftButton = LightBarButton.LightIcon(icon = LightIcons.BACK, onClick = onBack),
                center = if (sub != null) LightTopBarCenter.TwoLineDetail(title, sub) else LightTopBarCenter.Text(title),
            )
            content()
        }
    }
}

/** The back of a stamp: one photo, one handwritten line, ten seconds of sound, a tab each. */
class BackScreen(sealed: SealedLightActivity, private val activity: SealedLightActivity, private val store: VisitStore, private val id: Long) : SimpleLightScreen<Unit>(sealed) {
    private enum class Tab(val label: String) { Photo("PHOTO"), Note("NOTE"), Memo("MEMO") }

    private val scope = kotlinx.coroutines.MainScope()
    private val dir get() = File(lightContext.filesDir, "visits/$id").also { it.mkdirs() }
    private val audio by lazy { DefaultLightAudio(activity) }
    private val volume by lazy { VolumeKeys(audio) }
    private var player by mutableStateOf<LightAudioPlayer?>(null)
    private var recorder: LightAudioRecorder? = null
    private var recording by mutableIntStateOf(-1)
    private var shown by mutableIntStateOf(0)
    private var tab by mutableStateOf(Tab.Photo)

    override fun willShow() { shown++ }
    override fun onScreenDestroy() { player?.release(); recorder?.cancel(); recorder?.release(); volume.release(); scope.cancel() }
    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = volume.onKeyDown(keyCode)
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean = volume.isVolume(keyCode)

    @Composable
    override fun Content() {
        val visits by store.visits.collectAsState(initial = emptyList())
        val v = visits.firstOrNull { it.id == id } ?: return
        val photo = remember(v.photo, shown) { if (v.photo) runCatching { BitmapFactory.decodeFile(File(dir, "photo.png").path)?.asImageBitmap() }.getOrNull() else null }
        val mic = rememberPermissionRequestLauncher(Manifest.permission.RECORD_AUDIO)
        val playing = player?.isPlaying?.collectAsState()?.value ?: false

        fun record() {
            if (recording >= 0) return
            scope.launch {
                val ok = checkPermission(Manifest.permission.RECORD_AUDIO).asKotlinResult.map { it.permissionResult == LightServiceMethod.GetPermission.Result.Granted }.getOrDefault(false)
                if (!ok) { mic?.launch(); return@launch }
                player?.pause()
                val r = recorder ?: audio.newRecorder().also { recorder = it }
                runCatching { r.start(File(dir, "sound.m4a")) }.onFailure { return@launch }
                for (s in 10 downTo 1) { recording = s; delay(1000); if (recording < 0) break }
                r.stop(); recording = -1
                store.replace(v.copy(sound = true))
            }
        }
        fun play() {
            val p = player ?: audio.newPlayer().also { player = it }
            if (p.isPlaying.value) p.pause() else { p.setSource(File(dir, "sound.m4a")); p.play() }
        }

        Page(v.city, java.time.Instant.ofEpochMilli(v.at).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.ENGLISH)), { goBack(Unit) }) {
            VolumeBar(volume)
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 1f.gridUnitsAsDp(), vertical = 0.5f.gridUnitsAsDp()), contentAlignment = Alignment.Center) {
                when (tab) {
                    Tab.Photo -> Box(
                        Modifier.fillMaxSize().lightClickable { navigateTo(screenFactory = { PhotoScreen(it, dir) { scope.launch { store.replace(v.copy(photo = true)) } } }) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (photo != null) Image(photo, contentDescription = "photo", contentScale = ContentScale.Fit, filterQuality = FilterQuality.None, modifier = Modifier.fillMaxSize())
                        else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            LightText(text = "ADD A PHOTO", variant = LightTextVariant.Button)
                            LightText(text = "one picture from ${v.city}", variant = LightTextVariant.Fine, lighten = true)
                        }
                    }
                    Tab.Note -> Box(
                        Modifier.fillMaxWidth().aspectRatio(3f).border(1.dp, Color(0xFF333333))
                            .lightClickable { navigateTo(screenFactory = { InkScreen(it, v.line) { line -> scope.launch { store.replace(v.copy(line = line)) } } }) },
                        contentAlignment = Alignment.Center,
                    ) {
                        val line = v.line
                        if (line != null) Canvas(Modifier.fillMaxSize()) { drawInk(line, 3f) }
                        else LightText(text = "WRITE A LINE", variant = LightTextVariant.Button, lighten = true)
                    }
                    Tab.Memo -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(1f.gridUnitsAsDp())) {
                        when {
                            recording >= 0 -> {
                                LightText(text = "$recording", variant = LightTextVariant.Heading)
                                LightText(text = "recording", variant = LightTextVariant.Copy, lighten = true)
                            }
                            v.sound -> {
                                LightText(text = if (playing) "PAUSE" else "PLAY", variant = LightTextVariant.Heading, modifier = Modifier.lightClickable(onClick = ::play))
                                LightText(text = "ten seconds from ${v.city}", variant = LightTextVariant.Copy, lighten = true)
                                LightText(text = "RECORD AGAIN", variant = LightTextVariant.Button, lighten = true, modifier = Modifier.padding(top = 1f.gridUnitsAsDp()).lightClickable(onClick = ::record))
                            }
                            else -> {
                                LightText(text = "RECORD", variant = LightTextVariant.Heading, modifier = Modifier.lightClickable(onClick = ::record))
                                LightText(text = "ten seconds of ${v.city}", variant = LightTextVariant.Copy, lighten = true)
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 1f.gridUnitsAsDp(), vertical = 0.6f.gridUnitsAsDp())) {
                Tab.entries.forEach { t ->
                    Column(Modifier.weight(1f).lightClickable { tab = t }, horizontalAlignment = Alignment.CenterHorizontally) {
                        LightText(text = t.label, variant = LightTextVariant.Button, lighten = t != tab)
                        Box(Modifier.padding(top = 6.dp).width(3f.gridUnitsAsDp()).height(3.dp).background(if (t == tab) Color.White else Color.Transparent))
                    }
                }
            }
        }
    }
}

/** Strokes are stored as flat x,y lists in a box [aspect] wide and 1 tall, both 0..1. */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.drawInk(line: List<List<Float>>, aspect: Float) {
    for (s in line) {
        if (s.size < 2) continue
        val p = Path()
        for (k in s.indices step 2) {
            val x = s[k] * size.width; val y = s[k + 1] * size.height
            if (k == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        if (s.size == 2) drawCircle(Color.White, size.height * 0.02f, Offset(s[0] * size.width, s[1] * size.height))
        else drawPath(p, Color.White, style = Stroke(size.height * 0.035f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    @Suppress("UNUSED_EXPRESSION") aspect
}

/** One line in your own hand. */
class InkScreen(sealed: SealedLightActivity, start: List<List<Float>>?, private val done: (List<List<Float>>?) -> Unit) : SimpleLightScreen<Unit>(sealed) {
    private val strokes = mutableStateListOf<List<Float>>().also { l -> start?.let { l.addAll(it) } }

    @Composable
    override fun Content() {
        var current by remember { mutableStateOf<List<Float>>(emptyList()) }
        Page("Write a line", null, { goBack(Unit) }) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(1f.gridUnitsAsDp()), contentAlignment = Alignment.Center) {
                Canvas(
                    Modifier.fillMaxWidth().aspectRatio(3f).border(1.dp, Color(0xFF444444)).pointerInput(Unit) {
                        awaitEachGesture {
                            val d = awaitFirstDown()
                            var pts = listOf(d.position.x / size.width, d.position.y / size.height)
                            current = pts
                            while (true) {
                                val ev = awaitPointerEvent()
                                val ch = ev.changes.firstOrNull { it.id == d.id } ?: break
                                pts = pts + listOf((ch.position.x / size.width).coerceIn(0f, 1f), (ch.position.y / size.height).coerceIn(0f, 1f))
                                current = pts; ch.consume()
                                if (!ch.pressed) break
                            }
                            strokes.add(pts); current = emptyList()
                        }
                    },
                ) { drawInk(strokes + listOf(current), 3f) }
            }
            LightBottomBar(
                listOf(
                    LightBarButton.Text(text = "UNDO", onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) }),
                    LightBarButton.Text(text = "CLEAR", onClick = { strokes.clear() }),
                    LightBarButton.Text(text = "DONE", onClick = { done(strokes.toList().ifEmpty { null }); goBack(Unit) }),
                ),
            )
        }
    }
}

/** Pick one photo from the phone; it's kept as a small one-bit copy, never the original. */
class PhotoScreen(sealed: SealedLightActivity, private val dir: File, private val saved: () -> Unit) : SimpleLightScreen<Unit>(sealed) {
    private val scope = kotlinx.coroutines.MainScope()
    private var shown by mutableIntStateOf(0)
    private val thumbs = mutableStateListOf<Pair<LightMedia.Item.Image, ImageBitmap>>()
    private var status by mutableStateOf("loading photos…")
    override fun willShow() { shown++ }
    override fun onScreenDestroy() { scope.cancel() }

    @Composable
    override fun Content() {
        val launcher = rememberPermissionRequestLauncher(Manifest.permission.READ_MEDIA_IMAGES)
        LaunchedEffect(shown) {
            val ok = checkPermission(Manifest.permission.READ_MEDIA_IMAGES).asKotlinResult.map { it.permissionResult == LightServiceMethod.GetPermission.Result.Granted }.getOrDefault(false)
            if (!ok) { launcher?.launch(); status = "allow photos to choose one"; return@LaunchedEffect }
            if (thumbs.isNotEmpty()) return@LaunchedEffect
            val items = withContext(Dispatchers.IO) { lightContext.media.loadImages(24).items }
            status = if (items.isEmpty()) "no photos on this phone yet" else ""
            for (it in items) lightContext.media.decodeImage(it)?.let { b -> thumbs.add(it to b) }
        }
        Page("Choose a photo", null, { goBack(Unit) }) {
            if (status.isNotEmpty()) LightText(text = status, variant = LightTextVariant.Copy, lighten = true, modifier = Modifier.padding(1f.gridUnitsAsDp()))
            LightScrollView(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 1f.gridUnitsAsDp())) {
                thumbs.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 0.3f.gridUnitsAsDp()), horizontalArrangement = Arrangement.spacedBy(0.3f.gridUnitsAsDp())) {
                        row.forEach { (item, bmp) ->
                            Image(bmp, contentDescription = item.name, contentScale = ContentScale.Crop, modifier = Modifier.weight(1f).aspectRatio(1f).lightClickable { pick(bmp) })
                        }
                        repeat(3 - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }

    private fun pick(bmp: ImageBitmap) {
        status = "developing…"
        scope.launch {
            withContext(Dispatchers.Default) {
                val src = bmp.asAndroidBitmap()
                val w = 300; val h = 200
                // Centre-crop to 3:2, then scale down.
                val cropW = minOf(src.width, src.height * 3 / 2); val cropH = cropW * 2 / 3
                val cropped = android.graphics.Bitmap.createBitmap(src, (src.width - cropW) / 2, (src.height - cropH) / 2, cropW, cropH)
                val small = android.graphics.Bitmap.createScaledBitmap(cropped, w, h, true)
                val px = IntArray(w * h).also { small.getPixels(it, 0, w, 0, 0, w, h) }
                val gray = FloatArray(w * h) { i -> val c = px[i]; (0.299f * ((c shr 16) and 255) + 0.587f * ((c shr 8) and 255) + 0.114f * (c and 255)) / 255f }
                val bits = Dither.atkinson(Dither.levels(gray), w, h)
                val out = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                out.setPixels(IntArray(w * h) { if (bits[it]) -1 else -0x1000000 }, 0, w, 0, 0, w, h)
                File(dir, "photo.png").outputStream().use { out.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
            }
            saved()
            goBack(Unit)
        }
    }
}
