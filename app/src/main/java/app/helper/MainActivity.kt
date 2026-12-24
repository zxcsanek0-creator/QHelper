package app.helper

import android.Manifest
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.launch
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import androidx.compose.animation.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.scale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextGeometricTransform
import kotlinx.coroutines.delay

val Accent = Color(0xFF8B5CF6)
val OnAccent = Color(0xFF341A70)
val Wide = TextStyle(fontWeight = FontWeight.Black, textGeometricTransform = TextGeometricTransform(scaleX = 1.12f))

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(darkColorScheme(primary = Accent, onPrimary = OnAccent, secondaryContainer = Color(0xFF503490), surface = Color(0xFF0D0916), background = Color(0xFF0D0916))) { Surface(Modifier.fillMaxSize()) { Box(Modifier.safeDrawingPadding()) { MainScreen() } } } }
    }
}

@Composable
fun MainScreen() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { SettingsRepository(ctx.applicationContext) }
    val cfg by repo.flow.collectAsState(Cfg())
    val running by OverlayService.running.collectAsState()
    var key by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var models by remember { mutableStateOf(listOf<String>()) }
    var menu by remember { mutableStateOf(false) }
    var overlay by remember { mutableStateOf(false) }
    var notify by remember { mutableStateOf(false) }
    fun refresh() {
        overlay = Settings.canDrawOverlays(ctx)
        notify = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
    }
    LifecycleResumeEffect(Unit) { refresh(); onPauseOrDispose { } }
    val askNotify = rememberLauncherForActivityResult(RequestPermission()) { refresh() }
    val askCapture = rememberLauncherForActivityResult(StartActivityForResult()) { r ->
        val data = r.data
        if (r.resultCode == android.app.Activity.RESULT_OK && data != null) ctx.startForegroundService(
            Intent(ctx, OverlayService::class.java).setAction("start").putExtra("code", r.resultCode).putExtra("data", data))
        else message = "Демонстрация экрана отменена."
    }
    fun save(f: (Cfg) -> Cfg) { scope.launch { repo.update(f) } }

    var tab by remember { mutableStateOf(0) }
    var more by remember { mutableStateOf(false) }
    val clip = LocalClipboardManager.current
    fun open(url: String) {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }.onFailure { message = url }
    }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0D0916), Color(0xFF281C48), Color(0xFF09070F))))) {
        Scaffold(containerColor = Color.Transparent, bottomBar = {
            NavigationBar(containerColor = Color(0xFF170E2B)) {
                listOf(R.drawable.ic_home to "Главная", R.drawable.ic_history to "История", R.drawable.ic_tune to "Опции").forEachIndexed { i, t ->
                    val zoom by animateFloatAsState(if (tab == i) 1.2f else 1f, spring(dampingRatio = .4f), label = "nav")
                    NavigationBarItem(tab == i, { tab = i }, { Icon(painterResource(t.first), t.second, Modifier.scale(zoom)) }, label = { Text(t.second, style = Wide, fontSize = 11.sp) })
                }
            }
        }) { pad ->
            AnimatedContent(tab, transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally(spring(dampingRatio = .8f, stiffness = 300f)) { dir * it / 3 } + fadeIn()) togetherWith
                    (slideOutHorizontally { -dir * it / 3 } + fadeOut(tween(120)))
            }, label = "tabs") { page ->
                Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(20.dp).animateContentSize(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Image(painterResource(R.drawable.logo), null, Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)))
                        Text(listOf("QHELPER", "ИСТОРИЯ", "ОПЦИИ")[page], style = Wide, fontSize = 26.sp)
                    }
                    if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.primary)
                    if (page == 0) {
                        Appear(0) { Panel(cfg.glass, true) {
                            Status(running)
                            Text(if (running) "Помощник активен" else "Начать тренировку", style = Wide, fontSize = 24.sp)
                            Button({
                                if (running) ctx.stopService(Intent(ctx, OverlayService::class.java))
                                else if (!Settings.canDrawOverlays(ctx)) message = "Разрешите показ поверх приложений в настройках."
                                else if (cfg.model.isEmpty()) message = "Добавьте ключ и модель в настройках."
                                else askCapture.launch(ctx.getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
                            }, Modifier.fillMaxWidth().height(60.dp)) { Text(if (running) "Остановить" else "Запустить", style = Wide, fontSize = 17.sp) }
                        } }
                        Text("РЕЖИМ ОТВЕТОВ", style = Wide, color = Accent)
                        Panel(cfg.glass) {
                            listOf("✦ Быстрый" to "Снимок меньше, отправка быстрее", "✔ Сбалансированный" to "Обычное качество",
                                "★ Максимальный" to "Чёткий снимок и перепроверка").forEachIndexed { i, m ->
                                Row(Modifier.fillMaxWidth().clickable { save { it.copy(mode = i) } }, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) { Text(m.first); Text(m.second, color = Color.Gray) }
                                    RadioButton(cfg.mode == i, { save { it.copy(mode = i) } })
                                }
                            }
                        }
                        if (cfg.last.isNotEmpty()) { Text("Последний ответ"); Panel(cfg.glass) { Text(cfg.last) } }
                    } else if (page == 1) {
                        val h = JSONArray(cfg.history)
                        if (h.length() == 0) Text("Пока пусто")
                        for (i in 0 until h.length()) Panel(cfg.glass) {
                            Text(h.getString(i))
                            TextButton({ clip.setText(AnnotatedString(h.getString(i))) }) { Text("Копировать") }
                        }
                        if (h.length() > 0) TextButton({ save { it.copy(history = "[]", last = "") } }) { Text("Очистить историю") }
                    } else {
                        Text("ПОДКЛЮЧЕНИЕ", style = Wide, color = Accent)
                        Panel(cfg.glass) {
                            OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth(), singleLine = true,
                                label = { Text(if (cfg.key.isEmpty()) "Gemini API Key" else "Ключ сохранён (новый для замены)") },
                                visualTransformation = PasswordVisualTransformation())
                            Button({
                                scope.launch {
                                    message = "Проверяю…"
                                    try {
                                        val k = key.trim().ifEmpty { Crypto.decrypt(cfg.key) }
                                        models = GeminiApiClient.models(k)
                                        message = "Подбираю модель…"
                                        val auto = GeminiApiClient.best(k, models)
                                        repo.update { it.copy(key = Crypto.encrypt(k), model = auto) }
                                        key = ""; message = "Готово! Модель выбрана: $auto"
                                    } catch (e: Exception) { message = e.message ?: "Ошибка проверки" }
                                }
                            }) { Text("Подключить") }
                            Box {
                                OutlinedButton({ menu = true }, enabled = models.isNotEmpty()) { Text(cfg.model.ifEmpty { "Модель не выбрана" }) }
                                DropdownMenu(menu, { menu = false }) {
                                    models.forEach { m -> DropdownMenuItem({ Text(m) }, { menu = false; save { it.copy(model = m) } }) }
                                }
                            }
                            TextButton({ open("https://aistudio.google.com/apikey") }) { Text("Как получить ключ ›") }
                        }
                        Text("РАЗРЕШЕНИЯ", style = Wide, color = Accent)
                        Panel(cfg.glass) {
                            TextButton({ ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))) }) {
                                Text((if (overlay) "✓" else "✗") + " Поверх других приложений")
                            }
                            TextButton({ if (Build.VERSION.SDK_INT >= 33) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                                Text((if (notify) "✓" else "✗") + " Уведомления")
                            }
                            Text("Захват экрана Android спрашивает при каждом запуске.", color = Color.Gray)
                        }
                        Text("ВИД И ОТВЕТ", style = Wide, color = Accent)
                        Panel(cfg.glass) {
                            Toggle("Жидкое стекло", cfg.glass) { v -> save { it.copy(glass = v) } }
                            Toggle("Снег", cfg.snow) { v -> save { it.copy(snow = v) } }
                            Text("Вывод ответа")
                            Choice(listOf("Карточка", "В кнопке"), if (cfg.card) 0 else 1) { i -> save { it.copy(card = i == 0) } }
                            Text("Длина и язык")
                            Choice(listOf("Кратко", "Средне", "Подробно"), cfg.length) { i -> save { it.copy(length = i) } }
                            Choice(listOf("Авто", "Укр", "Рус", "Eng"), cfg.lang) { i -> save { it.copy(lang = i) } }
                            Setting("Размер текста", cfg.text.toFloat(), 12f..24f) { v -> save { it.copy(text = v.toInt()) } }
                            Setting("Непрозрачность окна", cfg.winAlpha, .4f..1f) { v -> save { it.copy(winAlpha = v) } }
                        }
                        Text("ПОВЕДЕНИЕ", style = Wide, color = Accent)
                        Panel(cfg.glass) {
                            Toggle("Пояснение к вариантам", cfg.explain) { v -> save { it.copy(explain = v) } }
                            Toggle("Вибрация после ответа", cfg.vibrate) { v -> save { it.copy(vibrate = v) } }
                            Toggle("Долгое нажатие копирует ответ", cfg.copyLong) { v -> save { it.copy(copyLong = v) } }
                            Toggle("Сохранять ответы и историю", cfg.keepLast) { v -> save { it.copy(keepLast = v, last = if (v) it.last else "", history = if (v) it.history else "[]") } }
                        }
                        Panel(cfg.glass) {
                            TextButton({ more = !more }) { Text(if (more) "Кнопка на экране ▲" else "Кнопка на экране ▼") }
                            if (more) {
                                Setting("Размер: ${cfg.size} dp", cfg.size.toFloat(), 40f..96f) { v -> save { it.copy(size = v.toInt()) } }
                                Setting("Непрозрачность: ${(cfg.alpha * 100).toInt()}%", cfg.alpha, .2f..1f) { v -> save { it.copy(alpha = v) } }
                                TextButton({ save { it.copy(x = 0, y = 400) } }) { Text("Вернуть на место") }
                            }
                        }
                        Panel(cfg.glass) {
                            Text("QHelper ${ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName}")
                            TextButton({ open("https://t.me/cujay") }) { Text("Обратная связь: Telegram @cujay") }
                            TextButton({ save { Cfg(key = it.key, model = it.model, history = it.history, last = it.last) } }) { Text("Сбросить настройки") }
                        }
                    }
                }
            }
        }
        if (cfg.snow) Snow()
    }
}

@Composable
fun Panel(glass: Boolean, active: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(30.dp),
        colors = CardDefaults.cardColors(containerColor = if (active) Color(0x66503A96) else if (glass) Color(0x14A78BFA) else Color(0xFF170F2A), contentColor = Color.White),
        border = BorderStroke(if (active) 2.5.dp else 1.dp, if (active) Accent else Color(0xFF38275F))) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

/** Плавное появление блока с задержкой. */
@Composable
fun Appear(index: Int, content: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(index * 90L); shown = true }
    val p by animateFloatAsState(if (shown) 1f else 0f, spring(dampingRatio = .65f, stiffness = 250f), label = "appear")
    Box(Modifier.graphicsLayer { alpha = p.coerceIn(0f, 1f); translationY = (1f - p) * 80f }) { content() }
}

@Composable
fun Status(running: Boolean) {
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(0f, 1f, infiniteRepeatable(tween(1400)), label = "p")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Canvas(Modifier.size(18.dp)) {
            if (running) drawCircle(Accent.copy(alpha = 1f - pulse), size.width / 2 * (.4f + pulse * .9f))
            drawCircle(if (running) Accent else Color.Gray, size.width / 4)
        }
        Text(if (running) "РАБОТАЕТ" else "ВЫКЛЮЧЕН", style = Wide, color = Accent)
    }
}

@Composable
fun Toggle(name: String, value: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f)); Switch(value, set)
    }
}

@Composable
fun Snow() {
    val t by rememberInfiniteTransition(label = "snow").animateFloat(0f, 1f,
        infiniteRepeatable(tween(18000, easing = LinearEasing)), label = "fall")
    Canvas(Modifier.fillMaxSize()) {
        repeat(45) { i ->
            val y = ((i * .137f + t * (1 + i % 3)) % 1f) * size.height
            val sway = kotlin.math.sin((t * (2 + i % 3) + i * .1f) * 6.2832f) * 24f
            drawCircle(Color.White.copy(alpha = .15f + (i % 4) * .1f), 3f + i % 5, Offset((i * .618f % 1f) * size.width + sway, y))
        }
    }
}

@Composable
fun Setting(name: String, value: Float, range: ClosedFloatingPointRange<Float>, set: (Float) -> Unit) {
    Column { Text(name); Slider(value, set, valueRange = range) }
}

@Composable
fun Choice(items: List<String>, selected: Int, set: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { i, s -> FilterChip(i == selected, { set(i) }, { Text(s) }) }
    }
}
