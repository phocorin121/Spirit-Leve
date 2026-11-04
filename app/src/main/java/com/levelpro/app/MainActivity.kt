package com.levelpro.app

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.*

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
private data class Paints(val bg: Color, val panel: Color, val text: Color, val dim: Color, val glow: Color)
private fun paints(t: String) = when (t) {
    "light" -> Paints(Color(0xFFF5F7F8), Color(0xFFE0E7E9), Color(0xFF19292D), Color(0xFF61747B), Color(0xFF278052))
    "blue" -> Paints(Color(0xFF0B2341), Color(0xFF1D4166), Color.White, Color(0xFFB1CDE5), Color(0xFF65D9FF))
    else -> Paints(Color(0xFF11191D), Color(0xFF29363D), Color(0xFFF6F8F9), Color(0xFFAABBC2), Color(0xFFB9F16A))
}
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { LevelScreen() }
    }
}
@Composable
private fun SmallChoice(value: String, selected: Boolean, paint: Paints, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.height(38.dp),
        contentPadding = PaddingValues(horizontal = 9.dp, vertical = 1.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (selected) paint.glow else paint.bg)) {
        Text(value, color = if (selected) paint.bg else paint.text, fontSize = 12.sp)
    }
}
@Composable
private fun LevelScreen() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("levelpro_settings", Context.MODE_PRIVATE) }
    val source = remember { GravitySource(context) }
    DisposableEffect(source) { source.start(); onDispose { source.stop() } }
    val ja = remember { Locale.getDefault().language == "ja" }
    fun tr(jp: String, en: String) = if (ja) jp else en
    var theme by remember { mutableStateOf(prefs.getString("theme", "dark") ?: "dark") }
    var font by remember { mutableIntStateOf(prefs.getInt("font", 1).coerceIn(0, 2)) }
    var hidden by remember { mutableStateOf(prefs.getBoolean("hidden", false)) }
    var mode by remember { mutableIntStateOf(0) }
    var settings by remember { mutableStateOf(false) }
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
    val raw = angles(source.gravity)
    val corrected = Angles(raw.x - biasX, raw.y - biasY, raw.plane)
    val measured = if (holding) frozen else corrected
    val x = measured.x - if (zeroing) zeroX else 0.0
    val y = measured.y - if (zeroing) zeroY else 0.0
    val angle = when (mode) {
        0 -> y
        1 -> hypot(x, y)
        else -> measured.plane - if (zeroing) zeroPlane else 0.0
    }
    val p = paints(theme)
    MaterialTheme(colorScheme = if (theme == "light") lightColorScheme(primary = p.glow) else darkColorScheme(primary = p.glow)) {
        Column(Modifier.fillMaxSize().background(p.bg).padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("LEVEL PRO", color = p.text, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Box {
                    OutlinedButton(onClick = { settings = !settings }, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 3.dp)) {
                        Text("⚙", fontSize = 22.sp, color = p.text)
                    }
                    DropdownMenu(expanded = settings, onDismissRequest = { settings = false },
                        modifier = Modifier.width(265.dp).background(p.panel)) {
                        Text(tr("クイック設定", "Quick settings"), Modifier.padding(14.dp), color = p.text, fontWeight = FontWeight.Bold)
                        Text(tr("文字サイズ", "Text size"), Modifier.padding(start = 14.dp), color = p.text, fontSize = 12.sp)
                        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf("S", "M", "L").forEachIndexed { i, name ->
                                SmallChoice(name, font == i, p) { font = i; prefs.edit().putInt("font", i).apply() }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(tr("カラー", "Color"), Modifier.padding(start = 14.dp), color = p.text, fontSize = 12.sp)
                        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf(Triple("dark", "黒", "Black"), Triple("light", "白", "White"), Triple("blue", "青", "Blue")).forEach { (key, jp, en) ->
                                SmallChoice(tr(jp, en), theme == key, p) { theme = key; prefs.edit().putString("theme", key).apply() }
                            }
                        }
                        DropdownMenuItem(
                            text = { Text(tr("操作ボタンをすべて非表示", "Hide all controls"), fontSize = 13.sp) },
                            trailingIcon = { Checkbox(checked = hidden, onCheckedChange = null) },
                            onClick = { hidden = !hidden; prefs.edit().putBoolean("hidden", hidden).apply() })
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text(tr("精度補正", "Calibrate")) },
                            onClick = { settings = false; calibration = 0 })
                    }
                }
            }
            if (!hidden) {
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(tr("水準器", "Bubble"), tr("丸型水平器", "Bullseye"), tr("角度計", "Angle")).forEachIndexed { i, title ->
                        Box(Modifier.weight(1f)) {
                            Button(onClick = { mode = i }, modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(horizontal = 2.dp, vertical = 10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = if (mode == i) p.panel else p.bg)) {
                                Text(title, color = if (mode == i) p.glow else p.dim, fontSize = 11.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Graphic(mode, x, y, angle, p, Modifier.fillMaxWidth().height(230.dp))
            Spacer(Modifier.height(25.dp))
            Text(if (source.available) String.format(Locale.US, "%.1f°", angle) else "--.-°",
                color = p.glow, fontSize = listOf(52, 76, 96)[font].sp, fontWeight = FontWeight.Bold,
                maxLines = 1, textAlign = TextAlign.Center)
            Text(when {
                !source.available -> tr("センサーが利用できません", "Sensor unavailable")
                holding -> "HOLD"
                zeroing -> "ZERO"
                else -> tr("測定中", "Measuring")
            }, color = p.dim, fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            if (!hidden) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf("ZERO", "HOLD", "CAL", "RESET").forEachIndexed { i, name ->
                        OutlinedButton(onClick = {
                            when (i) {
                                0 -> { zeroX = measured.x; zeroY = measured.y; zeroPlane = measured.plane; zeroing = true }
                                1 -> { if (!holding) frozen = corrected; holding = !holding }
                                2 -> calibration = 0
                                3 -> { holding = false; zeroing = false }
                            }
                        }, modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 10.dp)) {
                            Text(name, fontSize = 11.sp, color = p.text)
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        if (calibration >= 0) {
            AlertDialog(onDismissRequest = { calibration = -1 },
                title = { Text(tr("キャリブレーション", "Calibration")) },
                text = { Text(if (calibration == 0)
                    tr("スマホの画面を上にして、水平に近い安定した面に置いてください。静止後に測定します。",
                        "Place the phone face-up on a stable, approximately level surface. Measure once still.")
                    else tr("同じ面を接触させたまま、スマホをその場で180°回転させます。静止後に測定します。",
                        "Rotate the phone 180° in place, keeping the same face against the surface. Measure once still.")) },
                confirmButton = { TextButton(onClick = {
                    if (calibration == 0) {
                        sampleX = raw.x; sampleY = raw.y; calibration = 1
                    } else {
                        biasX = (sampleX + raw.x) / 2
                        biasY = (sampleY + raw.y) / 2
                        prefs.edit().putFloat("biasX", biasX.toFloat()).putFloat("biasY", biasY.toFloat()).apply()
                        zeroing = false; holding = false; calibration = -1
                    }
                }) { Text(tr("測定", "Measure")) } },
                dismissButton = { TextButton(onClick = { calibration = -1 }) { Text(tr("中止", "Cancel")) } })
        }
    }
}
@Composable
private fun Graphic(mode: Int, x: Double, y: Double, angle: Double, p: Paints, modifier: Modifier) {
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = min(size.width * .38f, size.height * .44f)
        when (mode) {
            0 -> {
                val h = r * .52f
                drawRoundRect(p.panel, Offset(cx - r, cy - h / 2), Size(2*r, h), CornerRadius(h/2))
                drawRoundRect(p.glow, Offset(cx - r, cy - h / 2), Size(2*r, h), CornerRadius(h/2), style = Stroke(3.dp.toPx()))
                drawLine(p.dim, Offset(cx - r*.20f, cy-h/2), Offset(cx-r*.20f,cy+h/2), 2.dp.toPx())
                drawLine(p.dim, Offset(cx + r*.20f, cy-h/2), Offset(cx+r*.20f,cy+h/2), 2.dp.toPx())
                val pos = (cx + (y*r/8).toFloat()).coerceIn(cx-r+h/2,cx+r-h/2)
                drawCircle(p.glow, h*.37f, Offset(pos,cy))
            }
            1 -> {
                drawCircle(p.panel,r)
                drawCircle(p.glow,r,style=Stroke(2.dp.toPx()))
                drawCircle(p.dim,r*.65f,style=Stroke(1.dp.toPx()))
                drawCircle(p.dim,r*.32f,style=Stroke(1.dp.toPx()))
                drawLine(p.dim,Offset(cx-r,cy),Offset(cx+r,cy),1.dp.toPx())
                drawLine(p.dim,Offset(cx,cy-r),Offset(cx,cy+r),1.dp.toPx())
                drawCircle(p.glow,r*.19f,Offset(cx+(x*r/9).toFloat().coerceIn(-r*.7f,r*.7f),
                    cy+(y*r/9).toFloat().coerceIn(-r*.7f,r*.7f)))
            }
            else -> {
                val bottom = cy+r*.5f
                drawArc(p.glow,180f,180f,false,Offset(cx-r,bottom-r),Size(2*r,2*r),
                    style=Stroke(3.dp.toPx(),cap=StrokeCap.Round))
                drawLine(p.dim,Offset(cx-r,bottom),Offset(cx+r,bottom),2.dp.toPx())
                for(i in 0..18) {
                    val a=Math.toRadians((180-i*10).toDouble())
                    val outer=Offset(cx+r*cos(a).toFloat(),bottom-r*sin(a).toFloat())
                    val ri=if(i%3==0) r*.85f else r*.94f
                    val inner=Offset(cx+ri*cos(a).toFloat(),bottom-ri*sin(a).toFloat())
                    drawLine(p.dim,inner,outer,1.5.dp.toPx())
                }
                val a=Math.toRadians(180-angle.coerceIn(0.0,180.0))
                drawLine(p.glow,Offset(cx,bottom),Offset(cx+r*.83f*cos(a).toFloat(),bottom-r*.83f*sin(a).toFloat()),
                    4.dp.toPx(),cap=StrokeCap.Round)
                drawCircle(p.glow,5.dp.toPx(),Offset(cx,bottom))
            }
        }
    }
}
