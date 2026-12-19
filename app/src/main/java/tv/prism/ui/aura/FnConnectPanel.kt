package tv.prism.ui.aura

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import tv.prism.fn.*
import tv.prism.ui.widgets.*
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlin.math.sin

/** Both steps live outside the lazy catalog. Leaving this panel discards the password. */
@Composable
internal fun FnConnectPanel(
    repo: FnMusic, editing: FnServer?, modifier: Modifier, canCancel: Boolean, playerOpen: Boolean,
    initialError: String, audioFocus: FocusAnchor, onCancel: () -> Unit, onAudio: () -> Unit, onSaved: (FnServer) -> Unit,
) {
    val c = LocalPrismColors.current
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf(editing?.address.orEmpty()) }
    var http by remember { mutableStateOf(address.startsWith("http://")) }
    var user by remember { mutableStateOf(editing?.username.orEmpty()) }
    var pass by remember { mutableStateOf("") }
    var label by remember { mutableStateOf(editing?.label.orEmpty()) }
    var route by remember { mutableStateOf<FnMusic.Connection?>(null) }
    var busy by remember { mutableStateOf(false) }
    var discovery by remember { mutableStateOf<Job?>(null) }
    var problem by remember(initialError) { mutableStateOf(initialError) }
    val first = remember { FocusAnchor() }
    val password = remember { FocusAnchor() }
    val scroll = rememberScrollState()
    val destination = route
    val canReuse = remember(editing, destination) {
        editing != null && destination != null && FnAddress.canReuse(editing.address, destination.input)
    }
    val preview = remember(address, http) { runCatching { FnAddress.parse(address, http) }.getOrNull() }
    val canUseHttp = remember(address) { runCatching { !FnAddress.parse(address, true).isHttps }.getOrDefault(false) }
    fun back() {
        if (busy) {
            if (route == null) {
                discovery?.cancel()
                discovery = null
                busy = false
            }
            return
        }
        pass = ""
        problem = ""
        if (route != null) route = null else onCancel()
    }
    BackHandler(enabled = !playerOpen && (busy || destination != null || canCancel)) { back() }
    var focusStep by remember { mutableStateOf(canCancel) }
    LaunchedEffect(destination) {
        scroll.scrollTo(0)
        if (focusStep) {
            withFrameNanos { }
            first.requestIfAttached()
        }
        focusStep = true
    }
    fun submit() {
        if (busy) return
        val input = address
        val allow = http
        val account = user.trim()
        val secret = pass
        val name = label
        if (destination != null && (account.isBlank() || !canReuse && secret.isEmpty())) {
            problem = "请填写飞牛音乐账号和密码"
            if (account.isBlank()) first.requestIfAttached() else password.requestIfAttached()
            return
        }
        problem = ""
        busy = true
        val task = scope.launch {
            try {
                if (destination == null) {
                    route = repo.discover(input, allow)
                } else {
                    val saved = repo.saveConnection(destination, editing?.id, name, account, secret)
                    pass = ""
                    onSaved(saved)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isActive) problem = connectionMessage(e, destination != null, preview?.host == "fnos.net")
            } finally {
                if (isActive) busy = false
            }
        }
        if (destination == null) discovery = task
    }
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center) {
        val wide = maxWidth >= 680.dp
        val shortArtwork = c.isLight && maxHeight < 260.dp
        val shape = RoundedCornerShape(24.dp)
        Row(Modifier.widthIn(max = 1020.dp).fillMaxWidth().heightIn(max = 440.dp).fillMaxHeight()
            .clip(shape).background(if (c.isLight) c.panel else c.panel.copy(alpha = .72f)).border(1.dp, c.line, shape),
            verticalAlignment = Alignment.CenterVertically) {
            if (wide) RecordLandscape(Modifier.weight(.43f).fillMaxHeight(), compact = shortArtwork)
            Column(Modifier.weight(if (wide) .57f else 1f).fillMaxHeight().verticalScroll(scroll)
                .padding(horizontal = if (wide) 34.dp else 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(
                    if (c.isLight && destination != null && problem.isNotBlank()) 8.dp else 12.dp, Alignment.CenterVertically)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Glyph(if (destination == null) "link" else "check", Modifier.size(18.dp), c.accent)
                    Text(if (destination == null) "连接服务器" else "已找到飞牛音乐", color = c.accent, fontSize = 14.sp)
                    Spacer(Modifier.weight(1f))
                    repeat(2) { i ->
                        Box(Modifier.size(22.dp, 3.dp).background(
                            if (i == 0 || destination != null) c.accent else c.line, RoundedCornerShape(2.dp)))
                    }
                }
                Text(when {
                    destination == null -> "服务器地址或飞牛 ID"
                    editing != null -> "编辑音乐账号"
                    else -> "登录飞牛音乐"
                }, color = c.foreground, fontSize = 25.sp, fontWeight = FontWeight.SemiBold)
                val field = Modifier.fillMaxWidth().keepFocusVisible()
                if (destination == null) {
                    Input(address, {
                        if (!busy) { address = it; http = false; problem = "" }
                    }, "输入 IP、域名或飞牛 ID", modifier.focusAnchor(first).then(field),
                        keyboardType = KeyboardType.Uri, manualKeyboard = true, onSubmit = { submit() })
                    if (canUseHttp) PrismSwitchRow("允许局域网 HTTP", http, {
                        if (!busy) { http = it; problem = "" }
                    }, description = "明文传输，仅在可信网络开启")
                } else {
                    Text(if (destination.input.host == "fnos.net") "FN Connect   ·   " + FnAddress.name(destination.input)
                        else destination.input.toString().trimEnd('/'), color = c.muted, fontSize = 14.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Input(user, { if (!busy) { user = it; problem = "" } }, "飞牛音乐账号",
                        modifier.focusAnchor(first).then(field), manualKeyboard = true,
                        onSubmit = { password.requestIfAttached() })
                    Input(pass, { if (!busy) { pass = it; problem = "" } },
                        if (canReuse) "密码（留空保留原密码）" else "飞牛音乐密码", field.focusAnchor(password),
                        secret = true, keyboardType = KeyboardType.Password, manualKeyboard = true, onSubmit = { submit() })
                    Input(label, { if (!busy) label = it }, "连接名称（选填）", field,
                        manualKeyboard = true, onSubmit = { submit() })
                }
                val hint = when {
                    problem.isNotBlank() -> problem
                    destination != null -> ""
                    address.isBlank() -> "例如 192.168.1.8、nas.example.com 或 mynas01"
                    preview == null && canUseHttp -> "请先确认是否允许明文连接"
                    preview == null -> "请检查地址格式或飞牛 ID"
                    preview.host == "fnos.net" -> "FN Connect   ·   " + FnAddress.name(preview)
                    else -> FnAddress.base(preview).toString()
                }
                if (destination == null || hint.isNotBlank()) Text(hint,
                    color = if (problem.isBlank()) c.muted else c.danger, fontSize = 13.sp, lineHeight = 18.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth().heightIn(min = 20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PrismAction(when {
                        busy -> if (destination == null) "正在连接…" else "正在验证…"
                        destination == null -> "连接"
                        editing != null -> "验证并保存"
                        else -> "登录并打开曲库"
                    }, { submit() }, Modifier.weight(1f).keepFocusVisible(), primary = true)
                    if (destination != null || canCancel || busy) {
                        PrismAction(if (destination != null) "上一步" else "取消", { back() }, Modifier.keepFocusVisible())
                    } else {
                        PrismAction("音频设置", { if (!busy) onAudio() }, Modifier.focusAnchor(audioFocus).keepFocusVisible(), icon = "fader")
                    }
                }
            }
        }
    }
}

private fun connectionMessage(error: Exception, login: Boolean, relay: Boolean): String = when {
    error is IllegalArgumentException && !login -> error.message?.takeIf {
        it.startsWith("请") || it.startsWith("飞牛") || it.startsWith("HTTP") || it.startsWith("此端口")
    } ?: "请检查输入的地址"
    error is SSLException -> "无法验证 HTTPS 证书，请使用证书对应的域名"
    error is UnknownHostException -> "找不到服务器，请检查域名和网络"
    error is SocketTimeoutException -> "连接超时，请检查网络和端口后重试"
    login && (error is FnUnauthorized || error is FnApiException || error is FnHttpException && error.code in listOf(401, 403)) ->
        "登录失败，请检查音乐账号、密码及访问权限"
    relay -> "无法连接飞牛，请检查 ID 和 FN Connect 服务"
    !login && error is FnApiException -> error.message.orEmpty()
    else -> "连接失败，请检查服务器地址、端口和音乐服务"
}

@Composable
private fun RecordLandscape(modifier: Modifier, compact: Boolean) {
    val c = LocalPrismColors.current
    Box(modifier) {
        // In the short IME viewport crop the artwork instead of squeezing it behind the title.
        val art = if (compact) Modifier.fillMaxWidth().requiredHeight(285.dp).align(Alignment.Center) else Modifier.fillMaxSize()
        Canvas(art) {
            if (c.isLight) {
                morningRecord()
                return@Canvas
            }
            val w = size.width
            val h = size.height
            val center = Offset(w * .5f, h * .43f)
            val r = minOf(w * .38f, h * .345f)
            drawRect(Brush.verticalGradient(0f to Color(0xFF29232D), .37f to Color(0xFFA55842),
                .62f to Color(0xFFF3AF69), 1f to Color(0xFF181622)))
            drawRect(Brush.radialGradient(listOf(Color(0xFFFFDF8F), Color.Transparent), center, r * 1.6f))
            drawCircle(Color(0xFFFFDB9E), r * 1.06f, center, style = Stroke(1f))
            drawCircle(Brush.sweepGradient(listOf(Color(0xFF201A22), Color(0xFF795146), Color(0xFF241D29),
                Color(0xFF13131D), Color(0xFF815846), Color(0xFF30212B), Color(0xFF201A22)), center), r, center)
            for (i in 32..98 step 2) {
                drawCircle(Color(0xFFFFD398).copy(alpha = if (i % 16 == 0) .32f else .12f),
                    r * i / 100, center, style = Stroke(r * .005f))
            }
            drawCircle(Brush.linearGradient(listOf(Color(0xFFFFE9A8), Color(0xFFE97C45)),
                center - Offset(r * .2f, r * .2f), center + Offset(r * .2f, r * .2f)), r * .3f, center)
            drawCircle(Color(0xFF201720), r * .042f, center)
            val layers = listOf(0xFFC47248, 0xFF8B493B, 0xFF53313A, 0xFF2B202D, 0xFF15151F)
            layers.forEachIndexed { i, ink ->
                val ridge = Path().apply {
                    moveTo(0f, h)
                    for (j in 0..200) {
                        val x = j / 200f
                        val wave = .055f * sin(6f * x + i * 2f) + .02f * sin(17f * x + i) +
                            .009f * sin(48f * x + i) + .004f * sin(119f * x)
                        lineTo(w * x, h * (.62f + i * .054f + wave - .11f * kotlin.math.abs(x - .5f)))
                    }
                    lineTo(w, h)
                    close()
                }
                drawPath(ridge, Color(ink))
            }
        }
        if (!compact) Text("飞牛音乐", modifier = Modifier.align(Alignment.BottomStart).padding(24.dp),
            color = if (c.isLight) c.foreground else Color(0xFFFFEDD1), fontSize = 26.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp)
    }
}

/** A porcelain pressing above a lake. The disc's warm label doubles as the reflected sun. */
private fun DrawScope.morningRecord() {
    val w = size.width
    val h = size.height
    val hub = Offset(w * .5f, h * .406f)
    val r = minOf(w * .365f, h * .33f)
    drawRect(Brush.verticalGradient(
        0f to Color(0xFFADD9E3), .40f to Color(0xFFE3F0EB), .65f to Color(0xFFFFE3BE),
        1f to Color(0xFFCFE7E9)))
    drawRect(Brush.radialGradient(listOf(Color(0xFFFFEDCB), Color.Transparent), hub, r * 1.55f))
    val ice = Color(0xFFFEFFFA)
    val jade = Color(0xFF207C85)
    drawCircle(ice.copy(alpha = .8f), r * 1.07f, hub, style = Stroke(.8.dp.toPx()))
    drawCircle(Brush.sweepGradient(listOf(Color(0xFFA2D2D6), ice, Color(0xFFCCE6E5),
        Color(0xFF88BCC6), ice, Color(0xFFEBF9F5), Color(0xFFA2D2D6)), hub), r, hub)
    drawCircle(ice, r, hub, style = Stroke(1.35.dp.toPx()))
    for (i in 31..98 step 2) {
        val ring = if (i % 12 == 1) .36f else .17f
        drawCircle(jade.copy(alpha = ring), r * i / 100, hub, style = Stroke(r * .005f))
    }
    drawCircle(ice, r * .31f, hub)
    drawCircle(Brush.linearGradient(listOf(Color(0xFFFFDB8F), Color(0xFFEE8258)),
        hub - Offset(0f, r * .3f), hub + Offset(0f, r * .3f)), r * .29f, hub)
    drawCircle(Color(0xFF174752), r * .039f, hub)
    val horizon = h * .748f
    val hills = listOf(0xFFB0CFCC, 0xFF7FAFB0, 0xFF518D94, 0xFF256573)
    hills.forEachIndexed { i, ink ->
        val ridge = Path().apply {
            moveTo(0f, horizon)
            for (j in 0..180) {
                val x = j / 180f
                val detail = sin(18f * x + i) * .012f + sin(57f * x + i) * .004f + sin(133f * x) * .002f
                val edge = kotlin.math.abs(x - .5f)
                val y = .62f + .055f * i - edge * .29f + sin(8f * x + i * 2f) * .033f + detail
                lineTo(w * x, minOf(y * h, horizon))
            }
            lineTo(w, horizon)
            close()
        }
        drawPath(ridge, Brush.verticalGradient(
            listOf(Color(ink), Color(ink).copy(alpha = .6f)), h * .56f, horizon))
    }
    drawRect(Brush.verticalGradient(listOf(Color(0xFF98CFD1), Color(0xFFD9EEEE), Color(0xFFEDF6F4)),
        horizon, h), Offset(0f, horizon), Size(w, h - horizon))
    // Keep the water still and leave the lower left clear for the title.
    repeat(50) { i ->
        val x = w * ((i * 41) % 101) / 101f
        val y = horizon + h * .19f * ((i * 73) % 103) / 103f
        drawLine(ice.copy(alpha = .46f), Offset(x, y), Offset(x + w * (.045f + .02f * (i % 5)), y), h * .002f)
    }
    repeat(17) { i ->
        val x = hub.x + r * .045f * sin(i * 3.4f)
        val y = horizon + h * (.004f + .008f * i)
        val span = r * (.22f - .009f * i) * (.8f + .2f * sin(i * 4f))
        drawLine(Color(0xFFFFF4D6).copy(alpha = .95f - i * .04f), Offset(x - span, y),
            Offset(x + span, y), h * .004f)
    }
}
