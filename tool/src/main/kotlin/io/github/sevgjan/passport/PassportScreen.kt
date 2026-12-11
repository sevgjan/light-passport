package io.github.sevgjan.passport

import android.Manifest
import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as GCanvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.viewModelScope
import com.thelightphone.sdk.InitialScreen
import com.thelightphone.sdk.LightFileShare
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightVibrationUsage
import com.thelightphone.sdk.LightVibrationWaveform
import com.thelightphone.sdk.LightVibrator
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.checkPermission
import com.thelightphone.sdk.rememberPermissionRequestLauncher
import com.thelightphone.sdk.shared.LightServiceMethod
import com.thelightphone.sdk.shared.asKotlinResult
import com.thelightphone.sdk.vibrationAmplitudesOf
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightBottomBar
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTheme
import com.thelightphone.sdk.ui.LightThemeController
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.time.Duration.Companion.milliseconds

class VisitStore(private val ds: DataStore<Preferences>) {
    private val ser = ListSerializer(Visit.serializer())
    val visits = ds.data.map { p -> p[KEY]?.let { runCatching { Json.decodeFromString(ser, it) }.getOrNull() } ?: emptyList() }
    suspend fun add(v: Visit) = update { it + v }
    suspend fun replace(v: Visit) = update { l -> l.map { if (it.id == v.id) v else it } }
    private suspend fun update(f: (List<Visit>) -> List<Visit>) = ds.edit { p ->
        val cur = p[KEY]?.let { runCatching { Json.decodeFromString(ser, it) }.getOrNull() } ?: emptyList()
        p[KEY] = Json.encodeToString(ser, f(cur))
    }
    private companion object { val KEY = stringPreferencesKey("visits") }
}

private val THUMP = LightVibrationWaveform(listOf(40, 30, 90).map { it.milliseconds }, vibrationAmplitudesOf(255, 0, 140))

class PassportViewModel(val store: VisitStore, private val loadCities: () -> Cities, private val vibrator: LightVibrator, private val share: LightFileShare) : LightViewModel<Unit>() {
    val visits: StateFlow<List<Visit>> = store.visits.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val page = MutableStateFlow(0)
    val here = MutableStateFlow<City?>(null)
    val message = MutableStateFlow<String?>("finding where you are…")
    val fresh = MutableStateFlow<Long?>(null)
    private var cities: Cities? = null
    private var pageSet = false

    init {
        viewModelScope.launch { cities = withContext(Dispatchers.IO) { loadCities() } }
        viewModelScope.launch { visits.collect { if (!pageSet && it.isNotEmpty()) { page.value = (it.size - 1) / Layout.PER_PAGE; pageSet = true } } }
    }

    val pages: Int get() = maxOf(1, (visits.value.size + Layout.PER_PAGE - 1) / Layout.PER_PAGE)

    private var locating: kotlinx.coroutines.Job? = null
    private var stampWhenFound = false

    fun locate() {
        if (locating?.isActive == true) return
        message.value = "finding where you are…"
        locating = viewModelScope.launch {
            // Only the phone's own fix stamps: fresh, or LightOS's cached one from the last hour. The
            // dashboard's default location isn't where you are, so it never earns a stamp.
            val fix = Where.once(20_000)?.takeIf { System.currentTimeMillis() - (it.time ?: 0L) < 3_600_000L }
            while (cities == null) delay(100)
            val c = fix?.let { cities!!.nearest(it.lat, it.lon) }
            here.value = c
            message.value = when {
                fix == null -> "can’t find you yet, try again outside"
                c == null -> "no town nearby to stamp"
                alreadyStamped(c) -> "stamped in ${c.name} already"
                else -> "you’re in ${c.name}"
            }
            if (stampWhenFound) { stampWhenFound = false; if (c != null) stamp() }
        }
    }

    private fun alreadyStamped(c: City) = visits.value.lastOrNull { it.city == c.name }?.let { System.currentTimeMillis() - it.at < 12 * 3_600_000L } == true

    fun stamp() {
        val c = here.value ?: return run { stampWhenFound = true; locate() }
        if (alreadyStamped(c)) { message.value = "stamped in ${c.name} already"; return }
        val v = Visit(System.currentTimeMillis(), c.name, c.country, c.lat, c.lon, System.currentTimeMillis())
        val index = visits.value.size
        viewModelScope.launch {
            store.add(v)
            page.value = index / Layout.PER_PAGE
            fresh.value = v.id
            vibrator.vibrate(THUMP, LightVibrationUsage.Touch)
            message.value = "${c.name}, ${StampArt.date(v.at).lowercase()}"
        }
    }

    fun turn(d: Int) { page.value = (page.value + d).coerceIn(0, pages - 1) }

    fun export(render: (Int, List<Visit>) -> ByteArray) {
        val p = page.value
        viewModelScope.launch {
            val ok = runCatching { withContext(Dispatchers.Default) { share.writeBytes("passport/page-${p + 1}.png", render(p, visits.value)) } }.isSuccess
            message.value = if (ok) "page ${p + 1} saved for the Tool Manager" else "couldn’t save the page"
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val t = WheelKeys.turn(keyCode)
        when { t != 0 -> turn(t); WheelKeys.isPress(keyCode) -> if (event.repeatCount == 0) stamp(); else -> return false }
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean = WheelKeys.isWheel(keyCode)
}

@InitialScreen
class PassportScreen(private val sealed: SealedLightActivity) : LightScreen<Unit, PassportViewModel>(sealed) {
    private var shown by mutableIntStateOf(0)
    override fun willShow() { shown++ }
    override val viewModelClass: Class<PassportViewModel> get() = PassportViewModel::class.java
    override fun createViewModel() = PassportViewModel(
        VisitStore(lightContext.dataStore),
        { Cities.parse(String(lightContext.readAsset("cities.txt"))) },
        sealed.vibrator,
        lightContext.fileShare,
    )

    @Composable
    override fun Content() {
        val themeColors by LightThemeController.colors.collectAsState()
        val visits by viewModel.visits.collectAsState()
        val page by viewModel.page.collectAsState()
        val message by viewModel.message.collectAsState()
        val fresh by viewModel.fresh.collectAsState()
        val launcher = rememberPermissionRequestLauncher(Manifest.permission.ACCESS_FINE_LOCATION)
        val land = remember { Animatable(1f) }

        LaunchedEffect(shown) {
            val granted = checkPermission(Manifest.permission.ACCESS_FINE_LOCATION).asKotlinResult
                .map { it.permissionResult == LightServiceMethod.GetPermission.Result.Granted }.getOrDefault(false)
            if (granted) { viewModel.locate(); return@LaunchedEffect }
            launcher?.launch()
            // The prompt doesn't bring this screen back through willShow, so wait for the answer here.
            repeat(120) {
                delay(1000)
                val now = checkPermission(Manifest.permission.ACCESS_FINE_LOCATION).asKotlinResult
                    .map { it.permissionResult == LightServiceMethod.GetPermission.Result.Granted }.getOrDefault(false)
                if (now) { viewModel.locate(); return@LaunchedEffect }
            }
        }
        LaunchedEffect(fresh) { if (fresh != null) { land.snapTo(1.7f); land.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 900f)) } }

        val onPage = visits.withIndex().filter { (i, _) -> i / Layout.PER_PAGE == page }
        LightTheme(colors = themeColors) {
            Column(Modifier.fillMaxSize().background(LightThemeTokens.colors.background)) {
                LightTopBar(center = LightTopBarCenter.TwoLineDetail("Passport", "page ${page + 1} of ${viewModel.pages} · ${visits.size} stamps"))
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    Canvas(
                        Modifier.fillMaxSize().pointerInput(page, visits) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                var dx = 0f; var moved = 0f
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                                    dx += ch.positionChange().x; moved += abs(ch.positionChange().x) + abs(ch.positionChange().y)
                                    if (!ch.pressed) break
                                }
                                if (abs(dx) > size.width * 0.18f) { viewModel.turn(if (dx < 0) 1 else -1); return@awaitEachGesture }
                                if (moved > viewConfiguration.touchSlop) return@awaitEachGesture
                                val s = StampArt.stampSize(size.width.toFloat(), size.height.toFloat())
                                val hit = onPage.minByOrNull { (i, v) -> val pl = Layout.place(i, v.city); hypot(pl.x * size.width - down.position.x, pl.y * size.height - down.position.y) }
                                if (hit != null) {
                                    val pl = Layout.place(hit.index, hit.value.city)
                                    if (hypot(pl.x * size.width - down.position.x, pl.y * size.height - down.position.y) < s * 0.65f) openBack(hit.value)
                                }
                            }
                        },
                    ) {
                        with(StampArt) {
                            page(page)
                            val s = stampSize(size.width, size.height)
                            for ((i, v) in onPage) {
                                val pl = Layout.place(i, v.city)
                                stamp(v, Offset(pl.x * size.width, pl.y * size.height), s, pl.angle, pl.shape, scale = if (v.id == fresh) land.value else 1f)
                            }
                        }
                    }
                    if (visits.isEmpty()) {
                        LightText(text = "Stamp the town you’re in. Your first page starts here.", variant = LightTextVariant.Copy, lighten = true, align = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(2f.gridUnitsAsDp()))
                    }
                }
                // Under the page, not on the stamps.
                LightText(text = message ?: " ", variant = LightTextVariant.Superfine, lighten = true, align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 0.2f.gridUnitsAsDp()))
                LightBottomBar(
                    listOf(
                        LightBarButton.Text(text = "STAMP", onClick = viewModel::stamp),
                        LightBarButton.Text(text = "EXPORT", onClick = { viewModel.export(::renderPage) }),
                    ),
                )
            }
        }
    }

    private fun openBack(v: Visit) = navigateTo(screenFactory = { BackScreen(it, sealed, viewModel.store, v.id) })

    /** The page as a 1080 x 1240 PNG, drawn with the same code as the screen. */
    private fun renderPage(page: Int, visits: List<Visit>): ByteArray {
        val w = 1080; val h = 1240
        val bitmap = ImageBitmap(w, h)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, GCanvas(bitmap), Size(w.toFloat(), h.toFloat())) {
            with(StampArt) {
                page(page)
                val s = stampSize(size.width, size.height)
                visits.withIndex().filter { it.index / Layout.PER_PAGE == page }.forEach { (i, v) ->
                    val pl = Layout.place(i, v.city)
                    stamp(v, Offset(pl.x * size.width, pl.y * size.height), s, pl.angle, pl.shape)
                }
            }
        }
        return ByteArrayOutputStream().also { bitmap.asAndroidBitmap().compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
    }
}
