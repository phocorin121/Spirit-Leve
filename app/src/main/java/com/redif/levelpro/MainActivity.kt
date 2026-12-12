package com.redif.levelpro

import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.media.ToneGenerator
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
import androidx.compose.ui.graphics.Brush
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
    private val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor = manager.getDefaultSensor(Sensor.TYPE_GRAVITY)
        ?: manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    var gravity by mutableStateOf(Gravity()); private set
    var available by mutableStateOf(sensor != null); private set
    private var first = true
    fun start() { available = sensor != null && manager.registerListener(this, sensor!!, SensorManager.SENSOR_DELAY_GAME) }
    fun stop() { manager.unregisterListener(this); first = true }
    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    override fun onSensorChanged(event: SensorEvent) {
        val alpha = if (first) 1f else 0.18f
        val v = event.values
        gravity = Gravity(gravity.x + alpha * (v[0] - gravity.x),
            gravity.y + alpha * (v[1] - gravity.y), gravity.z + alpha * (v[2] - gravity.z))
        first = false
    }
}

private data class Angles(val x: Double, val y: Double, val plane: Double)

private fun angles(g: Gravity): Angles = Angles(
    Math.toDegrees(atan2(g.x.toDouble(), hypot(g.y.toDouble(), g.z.toDouble()))),
    Math.toDegrees(atan2(g.y.toDouble(), hypot(g.x.toDouble(), g.z.toDouble()))),
    Math.toDegrees(atan2(hypot(g.x.toDouble(), g.y.toDouble()), g.z.toDouble()))
)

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
    DisposableEffect(source) { source.start(); onDispose { source.stop() } }
    val tone = remember { ToneGenerator(AudioManager.STREAM_MUSIC, 70) }
    DisposableEffect(tone) { onDispose { tone.release() } }

    val ja = remember { Locale.getDefault().language == "ja" }
    fun tr(jp: String, en: String) = if (ja) jp else en

    var theme by remember { mutableStateOf(prefs.getString("theme", "dark") ?: "dark") }
    var font by remember { mutableIntStateOf(prefs.getInt("font", 1).coerceIn(0, 2)) }
    var hidden by remember { mutableStateOf(prefs.getBoolean("hidden", false)) }
    var mode by remember { mutableIntStateOf(prefs.getInt("mode4", 0).coerceIn(0, 3)) }
    var unit by remember { mutableIntStateOf(prefs.getInt("unit", 0).coerceIn(0, 2)) }
    var vibrate by remember { mutableStateOf(prefs.getBoolean("vibrate", true)) }
    var beep by remember { mutableStateOf(prefs.getBoolean("beep", false)) }
    var sens by remember { mutableIntStateOf(prefs.getInt("sens", 1).coerceIn(0, 2)) }
    var records by remember {
        mutableStateOf((prefs.getString("records", "") ?: "").split("\n").filter { it.isNotBlank() })
    }
    var sheet by remember { mutableIntStateOf(0) } // 0 none, 1 settings, 2 records
    var holding by remember { mutableStateOf(false) }
    var frozen by remember { mutableStateOf(Angles(0.0, 0.0, 0.0)) }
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
    val corrected = Angles(raw.x - biasX, raw.y - biasY, raw.plane)
    val measured = if (holding) frozen else corrected
    val x = measured.x - if (zeroing) zeroX else 0.0
    val y = measured.y - if (zeroing) zeroY else 0.0
    val angle = when (mode) {
        0 -> x            // horizontal bar: left/right tilt
        1 -> y            // vertical bar: forward/back tilt
        2 -> hypot(x, y)
        else -> measured.plane - if (zeroing) zeroPlane else 0.0
    }
    val isLevel = source.available && mode < 3 && abs(angle) < 0.25
    LaunchedEffect(isLevel) {
        if (isLevel) {
            if (vibrate) {
                @Suppress("DEPRECATION")
                val vib = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                vib?.vibrate(VibrationEffect.createOneShot(40, VibrationEffect.DEFAULT_AMPLITUDE))
            }
            if (beep) tone.startTone(ToneGenerator.TONE_PROP_BEEP, 90)
        }
    }

    val shownUnit = if (mode == 3) 0 else unit
    val shown = when (shownUnit) {
        1 -> tan(Math.toRadians(angle)) * 100.0
        2 -> tan(Math.toRadians(angle)) * 1000.0
        else -> angle
    }.let { if (abs(it) < 0.05) 0.0 else it }
    val unitText = listOf("°", "%", " mm/m")[shownUnit]
    val numberText = if (source.available) String.format(Locale.US, "%.1f", shown) else "--.-"
    val modeNames = listOf(tr("横型", "Horizontal"), tr("縦型", "Vertical"), tr("丸型", "Bullseye"), tr("角度", "Angle"))

    MaterialTheme(colorScheme = (if (theme == "light") lightColorScheme() else darkColorScheme())
        .copy(primary = p.accent, surface = p.panel, onSurface = p.ink)) {
        Column(Modifier.fillMaxSize().background(p.bg).systemBarsPadding().padding(horizontal = 20.dp)) {
            // top bar
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("水平器・角度計", "Level"), color = p.dim, fontSize = 15.sp, modifier = Modifier.weight(1f).padding(start = 4.dp))
                TopIcon(0, p, tr("記録", "Records")) { sheet = 2 }
                TopIcon(1, p, tr("設定", "Settings")) { sheet = 1 }
            }
            if (!hidden) {
                Spacer(Modifier.height(8.dp))
                Segmented(modeNames, mode, p, Modifier.fillMaxWidth()) { mode = it; prefs.edit().putInt("mode4", it).apply() }
            }
            Spacer(Modifier.weight(1f))
            Graphic(mode, x, y, angle, isLevel, sens, p, Modifier.fillMaxWidth().height(if (mode == 1) 330.dp else 250.dp))
            Spacer(Modifier.weight(0.6f))
            // reading
            Row(Modifier.fillMaxWidth().clickable(enabled = mode < 3) {
                unit = (unit + 1) % 3; prefs.edit().putInt("unit", unit).apply()
            }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Top) {
                Text(numberText, color = if (isLevel) p.ok else p.ink, style = tabular,
                    fontSize = listOf(64, 88, 112)[font].sp, fontWeight = FontWeight.Light, maxLines = 1)
                if (source.available) Text(unitText, color = p.dim, fontSize = listOf(24, 30, 36)[font].sp,
                    modifier = Modifier.padding(top = (listOf(14, 20, 26)[font]).dp, start = 4.dp))
            }
            Text(when {
                !source.available -> tr("センサーが利用できません", "Sensor unavailable")
                holding -> tr("固定中", "Held")
                isLevel -> tr("水平", "Level")
                zeroing -> tr("ゼロ点を基準に測定中", "Relative to zero point")
                mode == 0 -> tr("左右の傾きを測定・タップで単位切替", "Left/right tilt · tap to change unit")
                mode == 1 -> tr("前後の傾きを測定・タップで単位切替", "Forward/back tilt · tap to change unit")
                mode == 2 -> tr("タップで単位を切り替え", "Tap to change unit")
                else -> tr("測定中", "Measuring")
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
                                     else { zeroX = measured.x; zeroY = measured.y; zeroPlane = measured.plane; zeroing = true }
                                1 -> { if (!holding) frozen = corrected; holding = !holding }
                                2 -> if (source.available) {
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
private fun Graphic(mode: Int, x: Double, y: Double, angle: Double, level: Boolean, sens: Int, p: Palette, modifier: Modifier) {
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
                // housing
                metalBody(Offset(left, top), Size(vw, vh), 22.dp.toPx(), p.panel)
                // glass tube
                val inset = 14.dp.toPx()
                val tl = Offset(left + inset + 4.dp.toPx(), top + inset)
                val ts = Size(vw - 2 * (inset + 4.dp.toPx()), vh - 2 * inset)
                val tr = CornerRadius(ts.height / 2)
                drawRoundRect(Color.Black.copy(alpha = 0.55f), Offset(tl.x - 2.dp.toPx(), tl.y - 2.dp.toPx()),
                    Size(ts.width + 4.dp.toPx(), ts.height + 4.dp.toPx()), CornerRadius(ts.height / 2 + 2.dp.toPx())) // recess
                drawRoundRect(tubeBrush(fluid, tl.y, tl.y + ts.height), tl, ts, tr)
                // cylindrical shading toward both ends
                drawRoundRect(Brush.horizontalGradient(
                    0f to Color.Black.copy(alpha = 0.40f), 0.14f to Color.Transparent,
                    0.86f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.40f),
                    startX = tl.x, endX = tl.x + ts.width), tl, ts, tr)
                // bubble
                val bw = ts.height * 1.05f
                val bh = ts.height * 0.56f
                val gap = bw / 2 + 5.dp.toPx()
                val travel = ts.width / 2 - bw / 2 - 8.dp.toPx()
                val pos = (cx + (v / range * travel).toFloat()).coerceIn(cx - travel, cx + travel)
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
                drawRoundRect(if (level) p.ok.copy(alpha = 0.9f) else Color.Black.copy(alpha = 0.5f), tl, ts, tr, style = Stroke(if (level) 2.5.dp.toPx() else 1.5.dp.toPx()))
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
                metalBody(Offset(cx - R, cy - R), Size(2 * R, 2 * R), R, p.panel)
                val gr = R - 14.dp.toPx()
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
                // dome glass: soft shade toward the edge and a reflection
                drawCircle(Brush.radialGradient(0.72f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.38f), center = c, radius = gr), gr, c)
                drawArc(Color.White.copy(alpha = 0.34f), 200f, 62f, false, Offset(cx - gr * 0.86f, cy - gr * 0.86f), Size(gr * 1.72f, gr * 1.72f), style = Stroke(6.dp.toPx(), cap = StrokeCap.Round))
                drawCircle(if (level) p.ok.copy(alpha = 0.9f) else Color.Black.copy(alpha = 0.5f), gr, c, style = Stroke(if (level) 2.5.dp.toPx() else 1.5.dp.toPx()))
            }
            else -> { // protractor
                val r = min(size.width * 0.46f, size.height * 0.62f)
                val base = cy + r * 0.5f
                drawArc(p.line, 180f, 180f, false, Offset(cx - r, base - r), Size(2 * r, 2 * r), style = Stroke(2.dp.toPx()))
                drawLine(p.line, Offset(cx - r, base), Offset(cx + r, base), 2.dp.toPx())
                for (i in 0..36) {
                    val deg = i * 5
                    val a = Math.toRadians((180 - deg).toDouble())
                    val len = when { deg % 30 == 0 -> 0.14f; deg % 10 == 0 -> 0.09f; else -> 0.05f }
                    val outer = Offset(cx + r * cos(a).toFloat(), base - r * sin(a).toFloat())
                    val inner = Offset(cx + r * (1 - len) * cos(a).toFloat(), base - r * (1 - len) * sin(a).toFloat())
                    drawLine(if (deg % 30 == 0) p.dim else p.line, inner, outer, if (deg % 30 == 0) 2.dp.toPx() else 1.dp.toPx())
                    if (deg % 30 == 0) {
                        val lift = if (deg == 0 || deg == 180) -12.dp.toPx() else 0f
                        label(tm, "$deg", Offset(cx + r * 0.68f * cos(a).toFloat(), base - r * 0.68f * sin(a).toFloat() - lift), p.dim)
                    }
                }
                val a = Math.toRadians(180 - angle.coerceIn(0.0, 180.0))
                val tip = Offset(cx + r * 0.86f * cos(a).toFloat(), base - r * 0.86f * sin(a).toFloat())
                drawLine(p.accent, Offset(cx, base), tip, 3.dp.toPx(), StrokeCap.Round)
                drawCircle(p.accent, 7.dp.toPx(), Offset(cx, base))
                drawCircle(p.bg, 2.5.dp.toPx(), Offset(cx, base))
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
