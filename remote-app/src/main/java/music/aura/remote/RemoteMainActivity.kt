package music.aura.remote

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.KeyEvent
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class RemoteMainActivity : ComponentActivity() {
    private val bg = Color(0xFF0D1014)
    private val surface = Color(0xFF151920)
    private val line = Color(0xFF282E38)
    private val gold = Color(0xFFE2C383)
    private val muted = Color(0xFF8E96A3)

    private var activeUrl by mutableStateOf<String?>(null)
    private var webError by mutableStateOf<String?>(null)
    private var pageLoading by mutableStateOf(false)
    private var pageHadError = false
    private var manualInput by mutableStateOf("")
    private var connectStatus by mutableStateOf("")
    private var discoveredTvs by mutableStateOf<List<DiscoveredTv>>(emptyList())
    private var historyUrls by mutableStateOf<List<String>>(emptyList())
    private var clipboardHint by mutableStateOf<String?>(null)
    private var volumeControlEnabled by mutableStateOf(true)

    private var webView: WebView? = null
    private lateinit var discovery: LanDiscovery
    private val io = Executors.newSingleThreadExecutor()
    private val http = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .build()

    private val scanLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val url = res.data?.getStringExtra(QrScannerActivity.EXTRA_URL)
            if (!url.isNullOrBlank()) connectTo(url)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.setBackgroundColor(0xFF0D1014.toInt())
        historyUrls = loadHistory()
        volumeControlEnabled = getSharedPreferences("remote_prefs", MODE_PRIVATE).getBoolean("volume_keys", true)
        discovery = LanDiscovery(this) { list ->
            runOnUiThread { discoveredTvs = list }
        }

        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    val wv = webView
                    if (activeUrl != null && wv != null) {
                        wv.evaluateJavascript("(window.__auraHandleBack && window.__auraHandleBack()) ? '1' : '0'") { result ->
                            if (result?.contains("1") != true) {
                                runOnUiThread { disconnect() }
                            }
                        }
                    } else {
                        isEnabled = false
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
            },
        )

        val lastUrl = historyUrls.firstOrNull()
        if (lastUrl != null) {
            probeAndAutoConnect(lastUrl)
        }

        setContent {
            val current = activeUrl
            if (current != null) {
                ConnectedRemoteScreen(current)
            } else {
                ConnectHomeScreen()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (activeUrl == null) {
            discovery.start()
            refreshClipboardHint()
        }
    }

    override fun onPause() {
        discovery.stop()
        super.onPause()
    }

    override fun onDestroy() {
        discovery.stop()
        io.shutdownNow()
        webView?.destroy()
        webView = null
        super.onDestroy()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val wv = webView
        if (activeUrl != null && wv != null && volumeControlEnabled) {
            when (keyCode) {
                KeyEvent.KEYCODE_VOLUME_UP -> {
                    wv.evaluateJavascript("window.__auraVolumeStep && window.__auraVolumeStep(1)", null)
                    return true
                }
                KeyEvent.KEYCODE_VOLUME_DOWN -> {
                    wv.evaluateJavascript("window.__auraVolumeStep && window.__auraVolumeStep(-1)", null)
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun refreshClipboardHint() {
        val cm = getSystemService(ClipboardManager::class.java) ?: return
        val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString().orEmpty()
        clipboardHint = RemoteUrlParser.parse(text)?.fullUrl
    }

    private fun loadHistory(): List<String> {
        val raw = getSharedPreferences("remote_prefs", MODE_PRIVATE).getString("history", "").orEmpty()
        return raw.split('\n').map { it.trim() }.filter { RemoteUrlParser.parse(it) != null }.distinct().take(6)
    }

    private fun saveHistory(url: String) {
        val next = (listOf(url) + loadHistory()).distinct().take(6)
        historyUrls = next
        getSharedPreferences("remote_prefs", MODE_PRIVATE).edit()
            .putString("history", next.joinToString("\n"))
            .apply()
    }

    private fun probeAndAutoConnect(url: String) {
        val parsed = RemoteUrlParser.parse(url) ?: return
        connectStatus = "正在尝试重连上次电视…"
        io.execute {
            val alive = runCatching {
                val req = Request.Builder().url(parsed.stateUrl).get().build()
                http.newCall(req).execute().use { it.isSuccessful }
            }.getOrDefault(false)
            runOnUiThread {
                if (alive && activeUrl == null) {
                    connectStatus = ""
                    connectTo(parsed.fullUrl)
                } else {
                    connectStatus = ""
                }
            }
        }
    }

    private fun connectTo(rawUrl: String) {
        val parsed = RemoteUrlParser.parse(rawUrl)
        if (parsed == null) {
            connectStatus = "请输入有效的局域网极光遥控地址"
            return
        }
        discovery.stop()
        saveHistory(parsed.fullUrl)
        webError = null
        connectStatus = ""
        activeUrl = parsed.fullUrl
    }

    private fun disconnect() {
        webView?.stopLoading()
        activeUrl = null
        webError = null
        discovery.start()
        refreshClipboardHint()
    }

    @androidx.compose.runtime.Composable
    private fun ConnectHomeScreen() {
        Column(
            Modifier.fillMaxSize().background(bg).statusBarsPadding()
                .verticalScroll(rememberScrollState()).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    Modifier.size(44.dp).clip(RoundedCornerShape(14.dp))
                        .background(Color(0x26E2C383)).border(1.dp, Color(0x66E2C383), RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("▲", color = gold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Column {
                    Text("极光遥控", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                    Text("Aura Music 手机端原生遥控器", color = muted, fontSize = 13.sp)
                }
            }

            Button(
                onClick = { scanLauncher.launch(Intent(this@RemoteMainActivity, QrScannerActivity::class.java)) },
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = gold, contentColor = bg),
            ) {
                Text("扫码连接电视", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }

            val clip = clipboardHint
            if (clip != null) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(Color(0x1AE2C383)).border(1.dp, Color(0x55E2C383), RoundedCornerShape(14.dp))
                        .clickable { connectTo(clip) }.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("检测到剪贴板遥控链接", color = gold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(clip, color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("连接", color = gold, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 12.dp))
                }
            }

            if (connectStatus.isNotBlank()) {
                Text(connectStatus, color = gold, fontSize = 13.sp)
            }

            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                    .background(surface).border(1.dp, line, RoundedCornerShape(18.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("局域网发现", color = gold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                if (discoveredTvs.isEmpty()) {
                    Text("正在搜索同一 Wi-Fi 下开启「手机遥控」的电视…", color = muted, fontSize = 12.sp)
                } else {
                    discoveredTvs.forEach { tv ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF1D222B)).clickable {
                                    manualInput = "http://${tv.host}:${tv.port}/"
                                    connectStatus = "已发现 ${tv.displayName}（${tv.host}:${tv.port}），首次请点上方「扫码连接电视」完成授权"
                                }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(tv.displayName, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                                Text("${tv.host}:${tv.port}" + if (tv.partyMode) " · 聚会点歌" else "", color = muted, fontSize = 11.sp)
                            }
                            Text("需扫码", color = gold, fontSize = 12.sp)
                        }
                    }
                }
            }

            if (historyUrls.isNotEmpty()) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .background(surface).border(1.dp, line, RoundedCornerShape(18.dp)).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("最近连接", color = gold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    historyUrls.forEach { saved ->
                        val parsed = RemoteUrlParser.parse(saved)
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF1D222B)).clickable { connectTo(saved) }.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                parsed?.let { "${it.host}:${it.port}" } ?: saved,
                                color = Color.White,
                                fontSize = 14.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text("重连 →", color = gold, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }

            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                    .background(surface).border(1.dp, line, RoundedCornerShape(18.dp)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("手动粘贴链接", color = gold, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = manualInput,
                    onValueChange = { manualInput = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    placeholder = { Text("http://192.168.1.x:端口/令牌", color = muted, fontSize = 13.sp) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = gold,
                        unfocusedBorderColor = line,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                    ),
                )
                OutlinedButton(
                    onClick = { connectTo(manualInput) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Text("连接电视", color = gold)
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    @androidx.compose.runtime.Composable
    private fun ConnectedRemoteScreen(url: String) {
        Box(Modifier.fillMaxSize().background(bg)) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        setBackgroundColor(AndroidColor.parseColor("#0D1014"))
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.cacheMode = WebSettings.LOAD_NO_CACHE
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.mediaPlaybackRequiresUserGesture = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                val target = request?.url ?: return false
                                val scheme = target.scheme?.lowercase().orEmpty()
                                val targetHost = target.host.orEmpty()
                                val baseHost = RemoteUrlParser.parse(url)?.host.orEmpty()
                                if ((scheme == "http" || scheme == "https") && targetHost == baseHost) {
                                    return false
                                }
                                if (scheme == "http" || scheme == "https") {
                                    runCatching { startActivity(Intent(Intent.ACTION_VIEW, target)) }
                                    return true
                                }
                                return true
                            }

                            override fun onPageStarted(
                                view: WebView?,
                                startedUrl: String?,
                                favicon: android.graphics.Bitmap?,
                            ) {
                                runOnUiThread {
                                    pageHadError = false
                                    pageLoading = true
                                    webError = null
                                }
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?,
                            ) {
                                if (request?.isForMainFrame == true) {
                                    val code = error?.errorCode ?: -1
                                    val desc = error?.description?.toString().orEmpty()
                                    runOnUiThread {
                                        pageHadError = true
                                        pageLoading = false
                                        webError = "暂时无法连接电视（$code${if (desc.isNotBlank()) " · $desc" else ""}），请确认电视端「手机遥控」已开启且在同一 Wi-Fi"
                                    }
                                }
                            }

                            override fun onReceivedHttpError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                errorResponse: WebResourceResponse?,
                            ) {
                                if (request?.isForMainFrame == true) {
                                    val status = errorResponse?.statusCode ?: 0
                                    if (status >= 400) {
                                        runOnUiThread {
                                            pageHadError = true
                                            pageLoading = false
                                            webError = "电视端返回 HTTP $status，可能是二维码已过期，请重新扫码连接"
                                        }
                                    }
                                }
                            }

                            override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                                runOnUiThread {
                                    pageLoading = false
                                    if (!pageHadError) webError = null
                                }
                            }
                        }
                        tag = url
                        pageHadError = false
                        pageLoading = true
                        loadUrl(url)
                        webView = this
                    }
                },
                update = { wv ->
                    if (wv.tag != url) {
                        wv.tag = url
                        pageHadError = false
                        pageLoading = true
                        webError = null
                        wv.loadUrl(url)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )

            if (pageLoading && webError == null) {
                Box(
                    Modifier.fillMaxSize().background(bg),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("正在连接电视…", color = gold, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text("请保持手机与电视在同一 Wi-Fi", color = muted, fontSize = 12.sp)
                    }
                }
            }

            // Subtle floating switch-TV pill in top-right safe area
            Row(
                Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 8.dp, end = 10.dp)
                    .clip(CircleShape).background(Color(0x880D1014))
                    .clickable { disconnect() }.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("切电视", color = Color(0xDDE2C383), fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }

            val err = webError
            if (err != null) {
                Box(
                    Modifier.fillMaxSize().background(Color(0xD90D1014)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        Modifier.padding(24.dp).clip(RoundedCornerShape(18.dp))
                            .background(surface).border(1.dp, line, RoundedCornerShape(18.dp)).padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("连接已断开", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text(err, color = muted, fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(
                                onClick = {
                                    webError = null
                                    webView?.loadUrl(url)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = gold, contentColor = bg),
                            ) {
                                Text("重试")
                            }
                            TextButton(onClick = { disconnect() }) {
                                Text("重新扫码", color = gold)
                            }
                        }
                    }
                }
            }
        }
    }
}
