package com.redif.levelpro

import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.*

// ---------- sensor ----------
private data class Gravity(val x: Float = 0f, val y: Float = 0f, val z: Float = 9.81f)

private class GravitySource(context: Context) : SensorEventListener {
    private val manager = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val sensor: Sensor? = try {
        manager?.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: manager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    } catch (e: Exception) { null }
    var gravity by mutableStateOf(Gravity()); private set
    var available by mutableStateOf(sensor != null); private set
    /** The OS says the readings cannot be trusted right now. */
    var unreliable by mutableStateOf(false); private set
    /** The phone is being shaken or moved (only detectable when we fall back to the raw accelerometer). */
    var shaky by mutableStateOf(false); private set
    var startedMs by mutableLongStateOf(0L); private set
    var lastEventMs by mutableLongStateOf(0L); private set
    private var first = true
    private var deviation = 0f

    fun start() {
        startedMs = SystemClock.elapsedRealtime()
        available = try {
            sensor != null && manager != null && manager.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
        } catch (e: Exception) { false }
    }
    fun stop() { try { manager?.unregisterListener(this) } catch (e: Exception) { }; first = true }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) { unreliable = accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE }
    override fun onSensorChanged(event: SensorEvent) {
        val v = event.values
        if (v.size < 3 || v[0].isNaN() || v[1].isNaN() || v[2].isNaN()) return
        val mag = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
        if (mag < 1f) return // free fall or a broken reading: keep the last good value
        deviation = deviation * 0.8f + abs(mag - 9.81f) * 0.2f
        shaky = deviation > 1.0f
        val alpha = if (first) 1f else 0.18f
        gravity = Gravity(gravity.x + alpha * (v[0] - gravity.x),
            gravity.y + alpha * (v[1] - gravity.y), gravity.z + alpha * (v[2] - gravity.z))
        first = false
        lastEventMs = SystemClock.elapsedRealtime()
    }
}

private data class Angles(val x: Double, val y: Double, val plane: Double, val roll: Double, val tilt: Double, val dir: Double)

private fun angles(g: Gravity): Angles = Angles(
    Math.toDegrees(atan2(g.x.toDouble(), hypot(g.y.toDouble(), g.z.toDouble()))),
    Math.toDegrees(atan2(g.y.toDouble(), hypot(g.x.toDouble(), g.z.toDouble()))),
    edgeAngle(g),
    Math.toDegrees(atan2(g.y.toDouble(), g.x.toDouble())) - 90.0,
    // lying flat: how far the back of the phone is tilted from the horizontal (0..90, either face up or down)
    Math.toDegrees(atan2(hypot(g.x.toDouble(), g.y.toDouble()), abs(g.z.toDouble()))),
    // direction of the low side as seen on the screen (canvas degrees, clockwise from +x)
    Math.toDegrees(atan2(g.y.toDouble(), -g.x.toDouble()))
)

/** Acute angle (0..90) between the phone's long edge and the horizon. NaN when the phone lies flat. */
private fun edgeAngle(g: Gravity): Double {
    if (hypot(g.x.toDouble(), g.y.toDouble()) < 2.5) return Double.NaN
    val axis = 180.0 - Math.toDegrees(atan2(g.y.toDouble(), g.x.toDouble())) // long-edge direction, CCW from +x
    val m = ((axis % 180.0) + 180.0) % 180.0
    return if (m > 90.0) 180.0 - m else m
}

// ---------- look ----------
private data class Palette(
    val bg: Color, val panel: Color, val ink: Color, val dim: Color,
    val line: Color, val accent: Color, val ok: Color, val onAccent: Color, val lightBars: Boolean
)

private fun palette(theme: String) = when (theme) {
    "light" -> Palette(Color(0xFFF3F1EA), Color(0xFFE5E2D8), Color(0xFF1D1C19), Color(0xFF66635A),
        Color(0xFFC8C4B7), Color(0xFF8FB82E), Color(0xFF1FB06A), Color.White, true)
    "blue", "night" -> Palette(Color(0xFF0C0505), Color(0xFF1B0B0A), Color(0xFFE2574B), Color(0xFF8A3A34),
        Color(0xFF3B1714), Color(0xFFE2574B), Color(0xFFFF9A8A), Color(0xFF0C0505), false)
    else -> Palette(Color(0xFF171715), Color(0xFF252523), Color(0xFFECE9E1), Color(0xFF8E8B81),
        Color(0xFF3B3A36), Color(0xFFB4DB3C), Color(0xFF3DE08C), Color(0xFF171715), false)
}

private val tabular = TextStyle(fontFeatureSettings = "tnum")

// ---------- activity ----------
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        Ads.start(this)
        setContent { LevelScreen() }
    }
}

// ---------- small pieces ----------
@Composable
private fun Segmented(items: List<String>, selected: Int, p: Palette, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    Row(modifier.clip(RoundedCornerShape(10.dp)).background(p.panel).padding(3.dp)) {
        items.forEachIndexed { i, t ->
            val on = i == selected
            Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                .background(if (on) p.bg else Color.Transparent)
                .drawBehind { if (on) drawRoundRect(p.accent.copy(alpha = 0.55f), cornerRadius = CornerRadius(8.dp.toPx()), style = Stroke(1.dp.toPx())) }
                .clickable { onSelect(i) }.padding(vertical = 10.dp),
                contentAlignment = Alignment.Center) {
                Text(t, color = if (on) p.ink else p.dim, fontSize = 13.sp,
                    fontWeight = if (on) FontWeight.Medium else FontWeight.Normal, maxLines = 1)
            }
        }
    }
}

@Composable
private fun TopIcon(kind: Int, p: Palette, description: String, onClick: () -> Unit) {
    Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = description) { onClick() },
        contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(22.dp)) {
            val s = 1.8.dp.toPx()
            if (kind == 0) { // records: list
                for (i in 0..2) {
                    val y = size.height * (0.2f + i * 0.3f)
                    drawCircle(p.ink, 1.6.dp.toPx(), Offset(size.width * 0.1f, y))
                    drawLine(p.ink, Offset(size.width * 0.3f, y), Offset(size.width * 0.95f, y), s, StrokeCap.Round)
                }
            } else { // settings: sliders
                val ys = listOf(0.22f, 0.5f, 0.78f)
                val ks = listOf(0.65f, 0.3f, 0.55f)
                ys.forEachIndexed { i, fy ->
                    val y = size.height * fy
                    drawLine(p.ink, Offset(0f, y), Offset(size.width, y), s, StrokeCap.Round)
                    drawCircle(p.bg, 3.6.dp.toPx(), Offset(size.width * ks[i], y))
                    drawCircle(p.ink, 3.6.dp.toPx(), Offset(size.width * ks[i], y), style = Stroke(s))
                }
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, p: Palette, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = p.ink, fontSize = 15.sp)
        Switch(checked = checked, onCheckedChange = null, colors = SwitchDefaults.colors(
            checkedThumbColor = p.onAccent, checkedTrackColor = p.accent,
            uncheckedThumbColor = p.dim, uncheckedTrackColor = p.panel, uncheckedBorderColor = p.line))
    }
}

@Composable
private fun SectionLabel(text: String, p: Palette) =
    Text(text, color = p.dim, fontSize = 12.sp, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp))

// ---------- main screen ----------
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LevelScreen() {
    val context = LocalContext.current
    val view = LocalView.current
    val prefs = remember { context.getSharedPreferences("levelpro_settings", Context.MODE_PRIVATE) }
    val source = remember { GravitySource(context) }
    // run the sensor only while the screen is visible (saves battery, avoids stale data after returning)
    DisposableEffect(source) {
        val owner = context as? androidx.lifecycle.LifecycleOwner
        val observer = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) source.start()
            else if (e == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) source.stop()
        }
        if (owner == null) source.start() else owner.lifecycle.addObserver(observer)
        onDispose { owner?.lifecycle?.removeObserver(observer); source.stop() }
    }
    var nowMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(500); nowMs = SystemClock.elapsedRealtime() } }
    val stale = source.available && nowMs - maxOf(source.lastEventMs, source.startedMs) > 2500
    val tone = remember { try { ToneGenerator(AudioManager.STREAM_MUSIC, 70) } catch (e: RuntimeException) { null } }
    DisposableEffect(tone) { onDispose { tone?.release() } }

    val ja = remember { Locale.getDefault().language == "ja" }
    fun tr(jp: String, en: String) = if (ja) jp else en

    var theme by remember { mutableStateOf(prefs.getString("theme", "dark") ?: "dark") }
    var font by remember { mutableIntStateOf(prefs.getInt("font", 1).coerceIn(0, 2)) }
    var hidden by remember { mutableStateOf(prefs.getBoolean("hidden", false)) }
    var mode by remember { mutableIntStateOf(prefs.getInt("mode4", 1).coerceIn(0, 3)) }
    var angleSub by remember { mutableIntStateOf(prefs.getInt("angleSub", 0).coerceIn(0, 1)) }
    var unit by remember { mutableIntStateOf(prefs.getInt("unit", 0).coerceIn(0, 2)) }
    var vibrate by remember { mutableStateOf(prefs.getBoolean("vibrate", true)) }
    var beep by remember { mutableStateOf(prefs.getBoolean("beep", false)) }
    var sens by remember { mutableIntStateOf(prefs.getInt("sens", 1).coerceIn(0, 2)) }
    var records by remember {
        mutableStateOf((prefs.getString("records", "") ?: "").split("\n").filter { it.isNotBlank() })
    }
    var sheet by remember { mutableIntStateOf(0) } // 0 none, 1 settings, 2 records
    var holding by remember { mutableStateOf(false) }
    var frozen by remember { mutableStateOf(Angles(0.0, 0.0, 0.0, 0.0, 0.0, 0.0)) }
    var zeroing by remember { mutableStateOf(false) }
    var zeroX by remember { mutableDoubleStateOf(0.0) }
    var zeroY by remember { mutableDoubleStateOf(0.0) }
    var zeroPlane by remember { mutableDoubleStateOf(0.0) }
    var biasX by remember { mutableDoubleStateOf(prefs.getFloat("biasX", 0f).toDouble()) }
    var biasY by remember { mutableDoubleStateOf(prefs.getFloat("biasY", 0f).toDouble()) }
    var calibration by remember { mutableIntStateOf(-1) }
    var sampleX by remember { mutableDoubleStateOf(0.0) }
    var sampleY by remember { mutableDoubleStateOf(0.0) }

    val p = palette(theme)
    SideEffect {
        val window = (view.context as? android.app.Activity)?.window
        if (window != null) WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = p.lightBars
            isAppearanceLightNavigationBars = p.lightBars
        }
    }

    val raw = angles(source.gravity)
    val corrected = Angles(raw.x - biasX, raw.y - biasY, raw.plane, raw.roll, raw.tilt, raw.dir)
    val measured = if (holding) frozen else corrected
    val x = measured.x - if (zeroing) zeroX else 0.0
    val y = measured.y - if (zeroing) zeroY else 0.0
    val angle = when (mode) {
        0 -> x            // horizontal bar: left/right tilt
        1 -> y            // vertical bar: forward/back tilt
        2 -> hypot(x, y)
        else -> (if (angleSub == 0) measured.plane else measured.tilt) - if (zeroing) zeroPlane else 0.0
    }
    val sensorOk = source.available && !stale && !source.unreliable
    val valid = sensorOk && !angle.isNaN()
    val isLevel = valid && !source.shaky && mode < 3 && abs(angle) < 0.25
    val vialRange = listOf(14.0, 8.0, 4.0)[sens]
    LaunchedEffect(isLevel) {
        if (isLevel) {
            if (vibrate) {
                @Suppress("DEPRECATION")
                val vib = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                vib?.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
            }
            if (beep) tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 90)
        }
    }

    val shownUnit = unit
    val shown = when (shownUnit) {
        1 -> tan(Math.toRadians(angle)) * 100.0
        2 -> tan(Math.toRadians(angle)) * 1000.0
        else -> angle
    }.let { if (abs(it) < 0.05) 0.0 else it.coerceIn(-9999.0, 9999.0) }
    val unitText = listOf("°", "%", " mm/m")[shownUnit]
    val numberText = if (sensorOk && !angle.isNaN()) String.format(Locale.US, "%.1f", shown) else if (source.available) "--" else "--.-"
    val modeNames = listOf(tr("横型", "Horizontal"), tr("縦型", "Vertical"), tr("丸型", "Bullseye"), tr("角度", "Angle"))

    MaterialTheme(colorScheme = (if (theme == "light") lightColorScheme() else darkColorScheme())
        .copy(primary = p.accent, surface = p.panel, onSurface = p.ink)) {
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(mix(p.bg, Color.White, if (p.lightBars) 0f else 0.045f), p.bg, mix(p.bg, Color.Black, 0.25f)))).systemBarsPadding().padding(horizontal = 20.dp)) {
            // top bar
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("水平器・角度計", "Level"), color = p.dim, fontSize = 15.sp, modifier = Modifier.weight(1f).padding(start = 4.dp))
                TopIcon(0, p, tr("記録", "Records")) { sheet = 2 }
                TopIcon(1, p, tr("設定", "Settings")) { sheet = 1 }
            }
            if (!hidden) {
                Spacer(Modifier.height(8.dp))
                Segmented(modeNames, mode, p, Modifier.fillMaxWidth()) { mode = it; prefs.edit().putInt("mode4", it).apply() }
                if (mode == 3) {
                    Spacer(Modifier.height(8.dp))
                    Segmented(listOf(tr("立てて測る（長い辺を当てる）", "Upright (edge)"), tr("置いて測る（背面を当てる）", "Flat (back)")), angleSub, p,
                        Modifier.fillMaxWidth()) { angleSub = it; zeroing = false; prefs.edit().putInt("angleSub", it).apply() }
                }
            }
            Spacer(Modifier.weight(1f))
            Graphic(mode, x, y, angle, isLevel, sens, p, Modifier.alpha(if (sensorOk) 1f else 0.35f).fillMaxWidth().height(if (mode == 1 || mode == 3) 330.dp else 250.dp), measuredRoll = measured.roll, sub = angleSub, dirDeg = measured.dir)
            Spacer(Modifier.weight(0.6f))
            // reading
            Row(Modifier.fillMaxWidth().clickable(enabled = true) {
                unit = (unit + 1) % 3; prefs.edit().putInt("unit", unit).apply()
            }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Top) {
                Text(numberText, color = if (isLevel) p.ok else p.ink, style = tabular,
                    fontSize = listOf(64, 88, 112)[font].sp, fontWeight = FontWeight.Light, maxLines = 1)
                if (source.available) Text(unitText, color = p.dim, fontSize = listOf(24, 30, 36)[font].sp,
                    modifier = Modifier.padding(top = (listOf(14, 20, 26)[font]).dp, start = 4.dp))
            }
            Text(when {
                !source.available -> tr("この端末には傾きセンサーがないため、測定できません", "This device has no tilt sensor, so it cannot measure")
                stale -> tr("センサーの値が届きません。アプリを開き直してください", "No sensor data. Please reopen the app")
                source.unreliable -> tr("センサーが不安定です。平らな所に数秒置いてください", "Sensor unreliable. Rest the phone on a flat surface for a few seconds")
                source.shaky && !holding -> tr("揺れています。動かさないでください", "Moving. Hold the phone still")
                holding -> tr("固定中", "Held")
                isLevel -> tr("水平", "Level")
                zeroing -> tr("ゼロ点を基準に測定中", "Relative to zero point")
                mode < 3 && abs(angle) > vialRange -> tr("傾きが大きいです（泡は端で止まります）", "Tilt is large (the bubble stops at the end)")
                mode == 0 -> tr("左右の傾きを測定・タップで単位切替", "Left/right tilt · tap to change unit")
                mode == 1 -> tr("前後の傾きを測定・タップで単位切替", "Forward/back tilt · tap to change unit")
                mode == 2 -> tr("タップで単位を切り替え", "Tap to change unit")
                angleSub == 1 -> tr("背面を面に当てる・矢印は低い側・タップで単位切替", "Lay the back on the surface · arrow = low side · tap for units")
                angle.isNaN() -> tr("スマホを立ててください（寝かせると測れません）", "Hold the phone upright (it can't measure lying flat)")
                else -> tr("長い辺を測りたい面に当てて・タップで単位切替", "Press the long edge to the surface · tap to change unit")
            }, color = if (isLevel) p.ok else p.dim, fontSize = 14.sp,
                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            Spacer(Modifier.weight(1f))
            if (!hidden) {
                HorizontalDivider(color = p.line)
                Row(Modifier.fillMaxWidth().height(60.dp), verticalAlignment = Alignment.CenterVertically) {
                    val actions = listOf(
                        (if (zeroing) tr("ゼロ解除", "Clear zero") else tr("ゼロ点", "Zero")) to false,
                        (if (holding) tr("固定解除", "Release") else tr("固定", "Hold")) to holding,
                        tr("記録", "Save") to false
                    )
                    actions.forEachIndexed { i, (label, active) ->
                        Box(Modifier.weight(1f).fillMaxHeight().clickable {
                            when (i) {
                                0 -> if (zeroing) zeroing = false
                                     else { zeroX = measured.x; zeroY = measured.y; zeroPlane = ((if (angleSub == 0) measured.plane else measured.tilt).takeUnless { it.isNaN() } ?: 0.0); zeroing = true }
                                1 -> { if (!holding) frozen = corrected; holding = !holding }
                                2 -> if (!valid) {
                                    Toast.makeText(context, tr("いまは測定できません", "Cannot measure right now"), Toast.LENGTH_SHORT).show()
                                } else {
                                    val stamp = SimpleDateFormat("M/d HH:mm", Locale.getDefault()).format(Date())
                                    val line = "$stamp|${modeNames[mode]}|$numberText${unitText.trim()}"
                                    records = (listOf(line) + records).take(100)
                                    prefs.edit().putString("records", records.joinToString("\n")).apply()
                                    Toast.makeText(context, tr("記録しました", "Saved"), Toast.LENGTH_SHORT).show()
                                    (context as? android.app.Activity)?.let { Ads.onRecordSaved(it) }
                                }
                            }
                        }, contentAlignment = Alignment.Center) {
                            Text(label, color = if (active) p.accent else p.ink, fontSize = 15.sp,
                                fontWeight = if (active || i == 2) FontWeight.Medium else FontWeight.Normal)
                        }
                        if (i < actions.lastIndex) Box(Modifier.width(1.dp).height(24.dp).background(p.line))
                    }
                }
            }
            BannerAd()
        }

        // settings
        if (sheet == 1) {
            ModalBottomSheet(onDismissRequest = { sheet = 0 }, containerColor = p.bg, contentColor = p.ink,
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
                    Text(tr("設定", "Settings"), color = p.ink, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                    SectionLabel(tr("テーマ", "Theme"), p)
                    val themeKeys = listOf("dark", "light", "night")
                    Segmented(listOf(tr("暗", "Dark"), tr("明", "Light"), tr("夜間", "Night")),
                        themeKeys.indexOf(if (theme == "blue") "night" else theme).coerceAtLeast(0), p, Modifier.fillMaxWidth()) {
                        theme = themeKeys[it]; prefs.edit().putString("theme", theme).apply()
                    }
                    SectionLabel(tr("文字サイズ", "Text size"), p)
                    Segmented(listOf(tr("小", "S"), tr("中", "M"), tr("大", "L")), font, p, Modifier.fillMaxWidth()) {
                        font = it; prefs.edit().putInt("font", it).apply()
                    }
                    SectionLabel(tr("気泡の感度", "Bubble sensitivity"), p)
                    Segmented(listOf(tr("ゆるい", "Low"), tr("標準", "Normal"), tr("細かい", "High")), sens, p, Modifier.fillMaxWidth()) {
                        sens = it; prefs.edit().putInt("sens", it).apply()
                    }
                    SectionLabel(tr("水平になったとき", "When level"), p)
                    SwitchRow(tr("振動", "Vibrate"), vibrate, p) { vibrate = it; prefs.edit().putBoolean("vibrate", it).apply() }
                    SwitchRow(tr("音", "Beep"), beep, p) { beep = it; prefs.edit().putBoolean("beep", it).apply() }
                    SectionLabel(tr("表示", "Display"), p)
                    SwitchRow(tr("操作ボタンを隠す", "Hide controls"), hidden, p) { hidden = it; prefs.edit().putBoolean("hidden", it).apply() }
                    if (Ads.privacyOptionsRequired(context)) {
                        SectionLabel(tr("広告", "Ads"), p)
                        Row(Modifier.fillMaxWidth().clickable {
                            (context as? android.app.Activity)?.let { Ads.showPrivacyOptions(it) }
                        }.padding(vertical = 10.dp)) {
                            Text(tr("広告のプライバシー設定", "Ad privacy settings"), color = p.ink, fontSize = 15.sp)
                        }
                    }
                    SectionLabel(tr("精度", "Accuracy"), p)
                    Row(Modifier.fillMaxWidth().clickable { sheet = 0; calibration = 0 }.padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(tr("2点補正（180°回転）", "Two-point calibration"), color = p.ink, fontSize = 15.sp)
                        Text(if (biasX != 0.0 || biasY != 0.0) tr("補正済み", "Calibrated") else tr("未補正", "None"),
                            color = p.dim, fontSize = 14.sp)
                    }
                    SectionLabel(tr("測定のコツ", "Tips"), p)
                    Text(tr("・平らな面で「ゼロ点」を押すと、その面を基準にできます。\n・ケースやカメラの出っ張りで、置いて測る角度がずれます。ゼロ点か2点補正で直せます。\n・スマホを動かしている間は、値が安定しません。止めてから読み取ってください。\n・磁石や金属は、このセンサーに影響しません。",
                        "· Press Zero on a flat surface to use it as the reference.\n· Cases and camera bumps shift flat readings; fix with Zero or two-point calibration.\n· Readings settle only when the phone is still.\n· Magnets and metal do not affect this sensor."),
                        color = p.dim, fontSize = 13.sp, lineHeight = 19.sp)
                    Text(tr("0.1°は表示の細かさで、精度の保証ではありません。ケースやカメラの出っ張りで誤差が出ます。安全に関わる測定には使わないでください。",
                        "0.1° is display resolution, not guaranteed accuracy. Cases and camera bumps add error. Not for safety-critical use."),
                        color = p.dim, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 14.dp))
                }
            }
        }

        // records
        if (sheet == 2) {
            ModalBottomSheet(onDismissRequest = { sheet = 0 }, containerColor = p.bg, contentColor = p.ink,
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("記録", "Records"), color = p.ink, fontSize = 20.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f))
                        if (records.isNotEmpty()) {
                            TextButton(onClick = {
                                val body = records.joinToString("\n") { it.split("|").joinToString("  ") }
                                context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"; putExtra(Intent.EXTRA_TEXT, body)
                                }, null))
                            }) { Text(tr("共有", "Share"), color = p.accent) }
                            TextButton(onClick = {
                                records = emptyList(); prefs.edit().remove("records").apply()
                            }) { Text(tr("全消去", "Clear"), color = p.dim) }
                        }
                    }
                    if (records.isEmpty()) {
                        Text(tr("まだ記録がありません。画面下の「記録」を押すと、いまの値を保存します。",
                            "Nothing saved yet. Tap Save to keep the current reading."),
                            color = p.dim, fontSize = 14.sp, modifier = Modifier.padding(vertical = 24.dp))
                    } else {
                        LazyColumn(Modifier.heightIn(max = 420.dp)) {
                            items(records) { line ->
                                val parts = line.split("|")
                                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(parts.getOrElse(0) { "" }, color = p.dim, fontSize = 13.sp, style = tabular,
                                        modifier = Modifier.width(96.dp))
                                    Text(parts.getOrElse(1) { "" }, color = p.dim, fontSize = 13.sp, modifier = Modifier.weight(1f))
                                    Text(parts.getOrElse(2) { "" }, color = p.ink, fontSize = 18.sp, style = tabular)
                                }
                                HorizontalDivider(color = p.line)
                            }
                        }
                    }
                }
            }
        }

        if (calibration >= 0) {
            AlertDialog(onDismissRequest = { calibration = -1 },
                containerColor = p.panel, titleContentColor = p.ink, textContentColor = p.ink,
                title = { Text(tr("2点補正 ${calibration + 1}/2", "Calibration ${calibration + 1}/2")) },
                text = { Text(if (calibration == 0)
                    tr("画面を上にして、水平に近い安定した面に置き、静止させてから「測定」を押してください。",
                        "Place the phone face-up on a stable, nearly level surface, keep still, then tap Measure.")
                    else tr("同じ面に置いたまま、スマホをその場で180°回して静止させ、もう一度「測定」を押してください。",
                        "Rotate the phone 180° in place on the same surface, keep still, then tap Measure again.")) },
                confirmButton = { TextButton(onClick = {
                    if (calibration == 0) {
                        sampleX = raw.x; sampleY = raw.y; calibration = 1
                    } else {
                        biasX = (sampleX + raw.x) / 2
                        biasY = (sampleY + raw.y) / 2
                        prefs.edit().putFloat("biasX", biasX.toFloat()).putFloat("biasY", biasY.toFloat()).apply()
                        zeroing = false; holding = false; calibration = -1
                    }
                }) { Text(tr("測定", "Measure"), color = p.accent) } },
                dismissButton = { TextButton(onClick = { calibration = -1 }) { Text(tr("中止", "Cancel"), color = p.dim) } })
        }
    }
}

// ---------- drawing ----------
private fun mix(a: Color, b: Color, t: Float) = androidx.compose.ui.graphics.lerp(a, b, t)

/** Brushed-metal housing of the level. */
private fun DrawScope.metalBody(tl: Offset, sz: Size, r: Float, base: Color) {
    drawRoundRect(
        Brush.verticalGradient(
            0f to mix(base, Color.White, 0.20f), 0.45f to base, 1f to mix(base, Color.Black, 0.40f),
            startY = tl.y, endY = tl.y + sz.height),
        tl, sz, CornerRadius(r))
    drawRoundRect(mix(base, Color.White, 0.30f).copy(alpha = 0.55f), tl, sz, CornerRadius(r), style = Stroke(1.2.dp.toPx()))
}

/** Liquid colour as seen through a cylindrical glass tube: dark rim, bright core. */
private fun tubeBrush(fluid: Color, top: Float, bottom: Float) = Brush.verticalGradient(
    0f to mix(fluid, Color.Black, 0.55f), 0.22f to mix(fluid, Color.Black, 0.12f), 0.48f to mix(fluid, Color.White, 0.28f),
    0.72f to fluid, 1f to mix(fluid, Color.Black, 0.60f), startY = top, endY = bottom)

/** The air bubble: a clear lens inside the liquid with a dark rim and a bright reflection. */
private fun DrawScope.airBubble(c: Offset, rx: Float, ry: Float, fluid: Color) {
    val tl = Offset(c.x - rx, c.y - ry)
    drawOval(mix(fluid, Color.Black, 0.5f).copy(alpha = 0.28f), Offset(tl.x + 1.5.dp.toPx(), tl.y + 3.dp.toPx()), Size(rx * 2, ry * 2)) // soft shadow
    drawOval(Brush.radialGradient(
        listOf(mix(fluid, Color.White, 0.85f).copy(alpha = 0.92f), mix(fluid, Color.White, 0.45f).copy(alpha = 0.70f),
            mix(fluid, Color.White, 0.10f).copy(alpha = 0.50f)),
        center = Offset(c.x - rx * 0.25f, c.y - ry * 0.35f), radius = rx * 1.15f), tl, Size(rx * 2, ry * 2))
    drawOval(mix(fluid, Color.Black, 0.65f).copy(alpha = 0.55f), tl, Size(rx * 2, ry * 2), style = Stroke(1.4.dp.toPx()))
    drawOval(Color.White.copy(alpha = 0.75f), Offset(c.x - rx * 0.58f, c.y - ry * 0.68f), Size(rx * 0.62f, ry * 0.30f))
}

@Composable
private fun Graphic(mode: Int, x: Double, y: Double, angle: Double, level: Boolean, sens: Int, p: Palette, modifier: Modifier, measuredRoll: Double = 0.0, sub: Int = 0, dirDeg: Double = 0.0) {
    val tm = rememberTextMeasurer()
    val fluid by animateColorAsState(if (level) p.ok else p.accent, label = "fluid")
    val range = listOf(14.0, 8.0, 4.0)[sens]
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        when (mode) {
            0, 1 -> rotate(if (mode == 1) -90f else 0f, Offset(cx, cy)) { // vial (mode 1 is turned upright)
                val v = if (mode == 1) y else x
                val vw = if (mode == 1) size.height else size.width
                val vh = 118.dp.toPx()
                val left = cx - vw / 2
                val top = cy - vh / 2
                // housing (with a soft drop shadow)
                drawRoundRect(Color.Black.copy(alpha = 0.22f), Offset(left + 2.dp.toPx(), top + 10.dp.toPx()), Size(vw, vh), CornerRadius(22.dp.toPx()))
                drawRoundRect(Color.Black.copy(alpha = 0.18f), Offset(left, top + 5.dp.toPx()), Size(vw, vh), CornerRadius(22.dp.toPx()))
                metalBody(Offset(left, top), Size(vw, vh), 22.dp.toPx(), p.panel)
                drawLine(Color.White.copy(alpha = 0.22f), Offset(left + 22.dp.toPx(), top + 1.6.dp.toPx()), Offset(left + vw - 22.dp.toPx(), top + 1.6.dp.toPx()), 1.dp.toPx())
                // glass tube
                val inset = 14.dp.toPx()
                val tl = Offset(left + inset + 4.dp.toPx(), top + inset)
                val ts = Size(vw - 2 * (inset + 4.dp.toPx()), vh - 2 * inset)
                val tr = CornerRadius(ts.height / 2)
                drawRoundRect(Color.Black.copy(alpha = 0.55f), Offset(tl.x - 2.dp.toPx(), tl.y - 2.dp.toPx()),
                    Size(ts.width + 4.dp.toPx(), ts.height + 4.dp.toPx()), CornerRadius(ts.height / 2 + 2.dp.toPx())) // recess
                if (level) for ((w, a) in listOf(14f to 0.07f, 9f to 0.12f, 5f to 0.20f))
                    drawRoundRect(p.ok.copy(alpha = a), Offset(tl.x - w.dp.toPx() / 2, tl.y - w.dp.toPx() / 2),
                        Size(ts.width + w.dp.toPx(), ts.height + w.dp.toPx()), CornerRadius(ts.height / 2 + w.dp.toPx() / 2), style = Stroke(w.dp.toPx()))
                drawRoundRect(tubeBrush(fluid, tl.y, tl.y + ts.height), tl, ts, tr)
                drawRoundRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.38f), Color.Transparent), startY = tl.y, endY = tl.y + ts.height * 0.38f), tl, ts, tr)
                // cylindrical shading toward both ends
                drawRoundRect(Brush.horizontalGradient(
                    0f to Color.Black.copy(alpha = 0.40f), 0.14f to Color.Transparent,
                    0.86f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.40f),
                    startX = tl.x, endX = tl.x + ts.width), tl, ts, tr)
                // engraved scale on the metal: one tick per degree of tilt, longer every 5
                run {
                    val bwTmp = ts.height * 1.05f
                    val travelTmp = ts.width / 2 - bwTmp / 2 - 8.dp.toPx()
                    val perDeg = (travelTmp / range).toFloat()
                    var d = -(range.toInt())
                    while (d <= range.toInt()) {
                        val tx = cx + d * perDeg
                        val len = if (d % 5 == 0) 8.dp.toPx() else 4.dp.toPx()
                        val ink = Color.Black.copy(alpha = if (d == 0) 0.85f else 0.6f)
                        val hi = Color.White.copy(alpha = 0.16f)
                        drawLine(ink, Offset(tx, top + 3.dp.toPx()), Offset(tx, top + 3.dp.toPx() + len), 1.2.dp.toPx())
                        drawLine(hi, Offset(tx + 1.dp.toPx(), top + 3.dp.toPx()), Offset(tx + 1.dp.toPx(), top + 3.dp.toPx() + len), 0.8.dp.toPx())
                        drawLine(ink, Offset(tx, top + vh - 3.dp.toPx()), Offset(tx, top + vh - 3.dp.toPx() - len), 1.2.dp.toPx())
                        drawLine(hi, Offset(tx + 1.dp.toPx(), top + vh - 3.dp.toPx()), Offset(tx + 1.dp.toPx(), top + vh - 3.dp.toPx() - len), 0.8.dp.toPx())
                        d += 1
                    }
                }
                // bubble
                val bw = ts.height * 1.05f
                val bh = ts.height * 0.56f
                val gap = bw / 2 + 5.dp.toPx()
                val travel = ts.width / 2 - bw / 2 - 8.dp.toPx()
                val pos = (cx + (v / range * travel).toFloat()).coerceIn(cx - travel, cx + travel)
                if (level) drawCircle(Brush.radialGradient(listOf(p.ok.copy(alpha = 0.55f), Color.Transparent), center = Offset(pos, cy), radius = bw * 0.8f), bw * 0.8f, Offset(pos, cy))
                airBubble(Offset(pos, cy), bw / 2, bh / 2, fluid)
                // the two printed lines on the glass
                for (sx in listOf(-gap, gap)) {
                    drawLine(Color.Black.copy(alpha = 0.78f), Offset(cx + sx, tl.y + 3.dp.toPx()), Offset(cx + sx, tl.y + ts.height - 3.dp.toPx()), 2.6.dp.toPx())
                    drawLine(Color.White.copy(alpha = 0.22f), Offset(cx + sx + 2.dp.toPx(), tl.y + 5.dp.toPx()), Offset(cx + sx + 2.dp.toPx(), tl.y + ts.height - 5.dp.toPx()), 1.dp.toPx())
                }
                // glass reflections
                drawRoundRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.02f)),
                    startY = tl.y, endY = tl.y + ts.height * 0.4f),
                    Offset(tl.x + ts.height * 0.35f, tl.y + 4.dp.toPx()), Size(ts.width - ts.height * 0.7f, ts.height * 0.30f), CornerRadius(ts.height * 0.15f))
                drawRoundRect(Color.White.copy(alpha = 0.10f),
                    Offset(tl.x + ts.height * 0.5f, tl.y + ts.height - 9.dp.toPx()), Size(ts.width - ts.height, 3.dp.toPx()), CornerRadius(2.dp.toPx()))
                drawRoundRect(if (level) Brush.verticalGradient(listOf(p.ok, p.ok), tl.y, tl.y + ts.height)
                    else Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.White.copy(alpha = 0.18f)), tl.y, tl.y + ts.height),
                    tl, ts, tr, style = Stroke(if (level) 2.5.dp.toPx() else 2.dp.toPx()))
                // screws
                for (sx in listOf(left + 9.dp.toPx(), left + vw - 9.dp.toPx())) {
                    drawCircle(Color.Black.copy(alpha = 0.45f), 4.dp.toPx(), Offset(sx, cy))
                    drawCircle(mix(p.panel, Color.White, 0.35f), 3.dp.toPx(), Offset(sx, cy - 0.5.dp.toPx()))
                    drawLine(Color.Black.copy(alpha = 0.5f), Offset(sx - 2.dp.toPx(), cy + 1.dp.toPx()), Offset(sx + 2.dp.toPx(), cy - 1.dp.toPx()), 1.dp.toPx())
                }
            }
            2 -> { // bullseye
                val R = min(size.width * 0.44f, size.height * 0.48f)
                val c = Offset(cx, cy)
                drawCircle(Color.Black.copy(alpha = 0.22f), R, Offset(cx + 2.dp.toPx(), cy + 10.dp.toPx()))
                drawCircle(Color.Black.copy(alpha = 0.18f), R, Offset(cx, cy + 5.dp.toPx()))
                metalBody(Offset(cx - R, cy - R), Size(2 * R, 2 * R), R, p.panel)
                val gr = R - 14.dp.toPx()
                // engraved bezel ticks every 15 degrees
                for (i in 0 until 24) {
                    val a = Math.toRadians(i * 15.0)
                    val len = if (i % 6 == 0) 7.dp.toPx() else 4.dp.toPx()
                    val o = Offset(cx + (R - 3.dp.toPx()) * cos(a).toFloat(), cy - (R - 3.dp.toPx()) * sin(a).toFloat())
                    val n = Offset(cx + (R - 3.dp.toPx() - len) * cos(a).toFloat(), cy - (R - 3.dp.toPx() - len) * sin(a).toFloat())
                    drawLine(Color.Black.copy(alpha = 0.6f), n, o, 1.3.dp.toPx())
                    drawLine(Color.White.copy(alpha = 0.14f), Offset(n.x + 1.dp.toPx(), n.y + 1.dp.toPx()), Offset(o.x + 1.dp.toPx(), o.y + 1.dp.toPx()), 0.8.dp.toPx())
                }
                if (level) for ((w, a) in listOf(16f to 0.06f, 10f to 0.11f, 5f to 0.20f))
                    drawCircle(p.ok.copy(alpha = a), gr + w.dp.toPx() / 2, c, style = Stroke(w.dp.toPx()))
                drawCircle(Color.Black.copy(alpha = 0.55f), gr + 2.dp.toPx(), c) // recess
                drawCircle(Brush.radialGradient(
                    0f to mix(fluid, Color.White, 0.28f), 0.55f to fluid, 1f to mix(fluid, Color.Black, 0.62f),
                    center = Offset(cx - gr * 0.12f, cy - gr * 0.16f), radius = gr * 1.1f), gr, c)
                val br = gr * 0.20f
                val ring = br + 6.dp.toPx()
                drawCircle(Color.Black.copy(alpha = 0.7f), ring, c, style = Stroke(2.6.dp.toPx()))
                drawCircle(Color.White.copy(alpha = 0.20f), ring + 2.dp.toPx(), c, style = Stroke(1.dp.toPx()))
                drawCircle(Color.Black.copy(alpha = 0.28f), gr * 0.62f, c, style = Stroke(1.dp.toPx()))
                drawLine(Color.Black.copy(alpha = 0.22f), Offset(cx - gr, cy), Offset(cx + gr, cy), 1.dp.toPx())
                drawLine(Color.Black.copy(alpha = 0.22f), Offset(cx, cy - gr), Offset(cx, cy + gr), 1.dp.toPx())
                val lim = gr - br - 6.dp.toPx()
                val px = (x / range * lim * 0.9).toFloat()
                val py = (-y / range * lim * 0.9).toFloat() // bubble rises to the high side
                val len = hypot(px, py)
                val k = if (len > lim) lim / len else 1f
                airBubble(Offset(cx + px * k, cy + py * k), br, br, fluid)
                if (level) drawCircle(Brush.radialGradient(listOf(p.ok.copy(alpha = 0.5f), Color.Transparent), center = c, radius = br * 3f), br * 3f, c)
                drawCircle(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.30f), Color.Transparent), cy - gr, cy), gr, c)
                // dome glass: soft shade toward the edge and a reflection
                drawCircle(Brush.radialGradient(0.72f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.38f), center = c, radius = gr), gr, c)
                drawArc(Color.White.copy(alpha = 0.34f), 200f, 62f, false, Offset(cx - gr * 0.86f, cy - gr * 0.86f), Size(gr * 1.72f, gr * 1.72f), style = Stroke(6.dp.toPx(), cap = StrokeCap.Round))
                drawArc(Color.White.copy(alpha = 0.12f), 20f, 50f, false, Offset(cx - gr * 0.88f, cy - gr * 0.88f), Size(gr * 1.76f, gr * 1.76f), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                drawCircle(if (level) Brush.verticalGradient(listOf(p.ok, p.ok), cy - gr, cy + gr)
                    else Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.White.copy(alpha = 0.18f)), cy - gr, cy + gr),
                    gr, c, style = Stroke(if (level) 2.5.dp.toPx() else 2.dp.toPx()))
            }
            else -> if (sub == 1) { // angle, phone lying on a surface: side view of a ramp + arrow to the low side
                val a = angle.coerceIn(0.0, 90.0).toFloat()
                val L = min(size.width * 0.78f, size.height * 0.70f)
                val x0 = cx - L * 0.50f
                val y0 = cy + L * 0.50f
                val pivot = Offset(x0, y0)
                // ground with a shadow line
                drawLine(p.dim.copy(alpha = 0.8f), Offset(x0 - 18.dp.toPx(), y0), Offset(x0 + L + 18.dp.toPx(), y0), 3.dp.toPx(), StrokeCap.Round)
                for (i in 0..14) {
                    val hx = x0 - 10.dp.toPx() + i * (L + 20.dp.toPx()) / 14f
                    drawLine(p.line, Offset(hx, y0 + 2.dp.toPx()), Offset(hx - 8.dp.toPx(), y0 + 12.dp.toPx()), 1.2.dp.toPx())
                }
                // level reference + angle wedge
                drawLine(p.ink.copy(alpha = 0.35f), pivot, Offset(x0 + L, y0), 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 7.dp.toPx())))
                val wr = L * 0.40f
                drawArc(fluid.copy(alpha = 0.30f), 0f, -a, true, Offset(x0 - wr, y0 - wr), Size(2 * wr, 2 * wr))
                drawArc(fluid, 0f, -a, false, Offset(x0 - wr, y0 - wr), Size(2 * wr, 2 * wr), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                // the board and the phone resting on it
                rotate(-a, pivot) {
                    val th = 16.dp.toPx()
                    drawRoundRect(Color.Black.copy(alpha = 0.30f), Offset(x0 + 2.dp.toPx(), y0 - th + 6.dp.toPx()), Size(L, th), CornerRadius(4.dp.toPx()))
                    metalBody(Offset(x0, y0 - th), Size(L, th), 4.dp.toPx(), mix(p.panel, Color.White, 0.06f))
                    val pl = L * 0.46f
                    val pt = 11.dp.toPx()
                    val px0 = x0 + L * 0.27f
                    metalBody(Offset(px0, y0 - th - pt), Size(pl, pt), 4.dp.toPx(), mix(p.panel, Color.White, 0.14f))
                    drawRoundRect(fluid.copy(alpha = 0.85f), Offset(px0 + pl * 0.25f, y0 - th - pt + 2.dp.toPx()), Size(pl * 0.5f, 2.dp.toPx()), CornerRadius(1.dp.toPx()))
                }
                // downhill compass (as seen on the phone's screen)
                val cr = 36.dp.toPx()
                val cc = Offset(size.width - cr - 6.dp.toPx(), cr + 6.dp.toPx())
                metalBody(Offset(cc.x - cr, cc.y - cr), Size(2 * cr, 2 * cr), cr, p.panel)
                drawCircle(Brush.radialGradient(listOf(mix(p.bg, Color.White, 0.07f), mix(p.bg, Color.Black, 0.35f)), center = cc, radius = cr), cr - 6.dp.toPx(), cc)
                if (angle > 1.5) {
                    rotate(dirDeg.toFloat(), cc) {
                        val ar = cr - 12.dp.toPx()
                        val head = androidx.compose.ui.graphics.Path().apply {
                            moveTo(cc.x + ar, cc.y); lineTo(cc.x + ar * 0.35f, cc.y - ar * 0.42f); lineTo(cc.x + ar * 0.35f, cc.y + ar * 0.42f); close()
                        }
                        drawLine(fluid, Offset(cc.x - ar * 0.7f, cc.y), Offset(cc.x + ar * 0.5f, cc.y), 4.dp.toPx(), StrokeCap.Round)
                        drawPath(head, fluid)
                    }
                } else drawCircle(fluid, 4.dp.toPx(), cc)
            } else { // angle: a dial with a phone that mirrors how the real phone is held
                val R = min(size.width * 0.42f, size.height * 0.40f)
                val c = Offset(cx, cy)
                drawCircle(Color.Black.copy(alpha = 0.22f), R + 14.dp.toPx(), Offset(cx + 2.dp.toPx(), cy + 10.dp.toPx()))
                metalBody(Offset(cx - R - 14.dp.toPx(), cy - R - 14.dp.toPx()), Size(2 * (R + 14.dp.toPx()), 2 * (R + 14.dp.toPx())), R + 14.dp.toPx(), p.panel)
                drawCircle(Brush.radialGradient(listOf(mix(p.bg, Color.White, 0.07f), mix(p.bg, Color.Black, 0.35f)), center = c, radius = R), R, c)
                drawCircle(Color.Black.copy(alpha = 0.6f), R, c, style = Stroke(2.dp.toPx()))
                // ticks every 5 degrees, labels every 15 (folded to 0..90 on both sides)
                for (i in 0 until 72) {
                    val deg = i * 5
                    val a = Math.toRadians(deg.toDouble())
                    val major = deg % 15 == 0
                    val len = if (deg % 45 == 0) 0.15f else if (major) 0.11f else 0.06f
                    val o = Offset(cx + R * 0.97f * cos(a).toFloat(), cy - R * 0.97f * sin(a).toFloat())
                    val n = Offset(cx + R * (0.97f - len) * cos(a).toFloat(), cy - R * (0.97f - len) * sin(a).toFloat())
                    drawLine(if (major) p.ink.copy(alpha = 0.85f) else p.dim.copy(alpha = 0.7f), n, o, if (major) 2.dp.toPx() else 1.dp.toPx())
                    if (major) {
                        val folded = ((deg % 180).let { if (it > 90) 180 - it else it })
                        label(tm, "$folded", Offset(cx + R * 0.74f * cos(a).toFloat(), cy - R * 0.74f * sin(a).toFloat()), p.dim)
                    }
                }
                // horizon reference
                drawLine(p.ink.copy(alpha = 0.35f), Offset(cx - R * 0.97f, cy), Offset(cx + R * 0.97f, cy), 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 7.dp.toPx())))
                run {
                    val roll = if (angle.isNaN()) 0.0 else measuredRoll
                    // arc between the horizon and the phone's long edge
                    val axis = 180.0 - (roll + 90.0) // long-edge direction, CCW from +x
                    val m = (((axis % 180.0) + 180.0) % 180.0).toFloat()
                    val ar = R * 0.50f
                    val topLeft = Offset(cx - ar, cy - ar)
                    if (angle.isNaN()) Unit
                    else if (m <= 90f) drawArc(p.accent.copy(alpha = 0.35f), 0f, -m, true, topLeft, Size(2 * ar, 2 * ar))
                    else drawArc(p.accent.copy(alpha = 0.35f), 180f, 180f - m, true, topLeft, Size(2 * ar, 2 * ar))
                    // the phone itself
                    val pw = R * 0.62f
                    val ph = R * 1.24f
                    rotate(roll.toFloat(), c) {
                        val tl = Offset(cx - pw / 2, cy - ph / 2)
                        drawRoundRect(Color.Black.copy(alpha = 0.35f), Offset(tl.x + 3.dp.toPx(), tl.y + 6.dp.toPx()), Size(pw, ph), CornerRadius(pw * 0.2f))
                        metalBody(tl, Size(pw, ph), pw * 0.2f, mix(p.panel, Color.White, 0.10f))
                        val sc = 4.dp.toPx()
                        drawRoundRect(Color(0xFF0B0B0A), Offset(tl.x + sc, tl.y + sc * 1.6f), Size(pw - 2 * sc, ph - sc * 3.2f), CornerRadius(pw * 0.14f))
                        drawRoundRect(Brush.linearGradient(listOf(fluid.copy(alpha = 0.30f), Color.Transparent), Offset(tl.x, tl.y), Offset(tl.x + pw, tl.y + ph * 0.6f)),
                            Offset(tl.x + sc, tl.y + sc * 1.6f), Size(pw - 2 * sc, ph - sc * 3.2f), CornerRadius(pw * 0.14f))
                        drawCircle(Color(0xFF2A2A28), 2.2.dp.toPx(), Offset(cx, tl.y + sc * 1.6f + 8.dp.toPx())) // camera: the top of the phone
                        drawRoundRect(fluid, Offset(cx - pw * 0.18f, tl.y + ph - sc * 1.6f - 6.dp.toPx()), Size(pw * 0.36f, 2.dp.toPx()), CornerRadius(1.dp.toPx()))
                        // long edge highlighted: this is the edge that goes against the surface
                        drawLine(fluid, Offset(tl.x + 0.5.dp.toPx(), tl.y + ph * 0.12f), Offset(tl.x + 0.5.dp.toPx(), tl.y + ph * 0.88f), 3.dp.toPx(), StrokeCap.Round)
                    }
                }
                drawCircle(p.bg, 3.dp.toPx(), c)
            }
        }
    }
}

private fun DrawScope.label(tm: TextMeasurer, text: String, center: Offset, color: Color) {
    val style = TextStyle(color = color, fontSize = 11.sp, fontFeatureSettings = "tnum")
    val m = tm.measure(text, style)
    drawText(m, topLeft = Offset(center.x - m.size.width / 2f, center.y - m.size.height / 2f))
}

// ---------- ads ----------
/** Bottom banner. Its space is reserved up front so it never overlaps the controls or shifts the layout. */
@Composable
private fun BannerAd() {
    val context = LocalContext.current
    val widthDp = LocalConfiguration.current.screenWidthDp - 40 // screen minus the 20dp side padding
    val size = remember(widthDp) { AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, widthDp) }
    val adView = remember(size) {
        AdView(context).apply {
            setAdSize(size)
            adUnitId = BuildConfig.BANNER_ID
        }
    }
    DisposableEffect(adView) { onDispose { adView.destroy() } }
    LaunchedEffect(adView, Ads.ready) { if (Ads.ready) adView.loadAd(AdRequest.Builder().build()) }
    Box(Modifier.fillMaxWidth().height(size.height.dp), contentAlignment = Alignment.Center) {
        if (Ads.ready) AndroidView(factory = { adView })
    }
}
