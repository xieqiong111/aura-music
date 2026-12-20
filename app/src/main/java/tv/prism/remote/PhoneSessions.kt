package tv.prism.remote

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

internal class PhoneSessions(
    private val context: Context,
    private val themeProvider: () -> String = { "gold" },
    private val onStatus: (String) -> Unit,
) {
    internal var remoteSession by mutableStateOf<PhoneInput?>(null)
        private set
    private var formSession by mutableStateOf<PhoneInput?>(null)
    internal val activeSession: PhoneInput? get() = if (remoteMode) remoteSession else formSession
    /* The QR dialog is only the way in. Hiding it must not stop the server: the whole point
       of the remote is to use the phone while the TV stays unobstructed. */
    internal var dialogVisible by mutableStateOf(false)
    internal var remoteMode by mutableStateOf(false)
    internal var remoteEntry by mutableStateOf("play")
    internal var remoteConnectedCount by mutableIntStateOf(0)
        private set
    internal var remotePulseToken by mutableIntStateOf(0)
        private set
    internal var remoteAutoDismissArmed by mutableStateOf(false)
        private set
    internal var formOpened by mutableStateOf(false)
        private set
    internal var formSubmitted by mutableStateOf(false)
        private set

    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val remoteClients = mutableMapOf<String, Long>()
    private var lastRemoteRenewAt = 0L
    private var remoteTimeout: Runnable? = null
    private var remotePrune: Runnable? = null
    private var formTimeout: Runnable? = null
    internal var formTitle by mutableStateOf("手机代填")
    private var formReturn: (() -> Unit)? = null
    private val discovery = RemoteDiscovery(context)

    internal fun dismissActive() {
        val returnToForm = if (remoteMode) null else formReturn
        closeSession(remoteMode)
        returnToForm?.invoke()
    }

    internal fun hideRemoteDialog() {
        remoteAutoDismissArmed = false
        dialogVisible = false
    }

    private fun scheduleRemoteTimeout() {
        remoteTimeout?.let { handler.removeCallbacks(it) }
        lastRemoteRenewAt = SystemClock.elapsedRealtime()
        remoteTimeout = Runnable {
            closeSession(true)
            onStatus("手机遥控已过期，请重新打开")
        }.also { handler.postDelayed(it, REMOTE_IDLE_MS) }
    }

    private fun pruneRemoteClients() {
        val cutoff = SystemClock.elapsedRealtime() - CLIENT_ACTIVE_MS
        val changed = remoteClients.entries.removeAll { it.value < cutoff }
        if (changed) remoteConnectedCount = remoteClients.size
        if (remoteSession != null) {
            remotePrune?.let { handler.removeCallbacks(it) }
            remotePrune = Runnable { pruneRemoteClients() }.also { handler.postDelayed(it, 5_000L) }
        }
    }

    private fun onRemoteActivity(session: PhoneInput, clientId: String) {
        if (remoteSession !== session) return
        val now = SystemClock.elapsedRealtime()
        val isNew = clientId !in remoteClients
        remoteClients[clientId] = now
        remoteConnectedCount = remoteClients.size
        if (isNew) {
            remotePulseToken++
            if (!dialogVisible) onStatus("已有手机连入遥控（共 ${remoteConnectedCount} 台）")
        }
        if (now - lastRemoteRenewAt >= 60_000L) scheduleRemoteTimeout()
    }

    private fun closeSession(remote: Boolean) {
        val session = if (remote) remoteSession else formSession
        if (activeSession === session) dialogVisible = false
        val timeout = if (remote) remoteTimeout else formTimeout
        timeout?.let { handler.removeCallbacks(it) }
        session?.close()
        if (remote) {
            discovery.stop()
            remotePrune?.let { handler.removeCallbacks(it) }
            remotePrune = null
            remoteSession = null
            remoteTimeout = null
            remoteClients.clear()
            remoteConnectedCount = 0
            remoteAutoDismissArmed = false
        } else {
            formSession = null
            formTimeout = null
            formReturn = null
            formOpened = false
            formSubmitted = false
        }
    }

    internal fun openForm(
        fields: List<Pair<String, String>>, initialValues: Map<String, String> = emptyMap(),
        title: String = "填写音源配置", message: String = "留空的配置项不修改。填写后回到电视确认并保存。",
        onReturn: () -> Unit = {}, onSubmit: (Map<String, String>) -> Unit,
    ) {
        closeSession(false)
        try {
            lateinit var form: PhoneInput
            form = PhoneInput(
                context = context,
                fields = fields,
                initialValues = initialValues,
                formTitle = title,
                formMessage = message,
                theme = themeProvider(),
                onClientActivity = { _, kind ->
                    if (formSession === form && kind == "page") formOpened = true
                },
            ) { values ->
                if (formSession === form) {
                    formSubmitted = true
                    onSubmit(values)
                    // Allow the QR confirmation pulse/checkmark to finish gracefully before closing.
                    handler.postDelayed({
                        if (formSession === form) {
                            val ret = formReturn
                            closeSession(false)
                            ret?.invoke()
                        }
                    }, 950L)
                }
            }
            formSession = form
            formTitle = title
            formReturn = onReturn
            formOpened = false
            formSubmitted = false
            remoteMode = false
            dialogVisible = true
            formTimeout = Runnable {
                val returnToField = formReturn.takeIf { activeSession === form && dialogVisible }
                closeSession(false)
                returnToField?.invoke()
                onStatus("扫码输入已过期，请重新打开")
            }.also { handler.postDelayed(it, 300_000) }
        } catch (e: Exception) { onStatus("无法启动手机输入：${e.message}") }
    }

    /* The remote panel is meant to stay open while someone browses the TV. It lives half an
       hour from the last phone heartbeat; hiding the QR only hides the dialog. */
    internal fun openRemote(
        snapshot: (clientId: String) -> String,
        command: suspend (clientId: String, String) -> String,
        cover: ((songKey: String) -> Pair<String, ByteArray>?)? = null,
        lyricsProvider: ((songKey: String) -> String)? = null,
    ) {
        closeSession(true)
        try {
            lateinit var session: PhoneInput
            session = PhoneInput(
                context = context,
                snapshot = snapshot,
                command = command,
                cover = cover,
                lyricsProvider = lyricsProvider,
                theme = themeProvider(),
                /* Only count active /state and /action heartbeats carrying the tab's cid: the
                   initial HTML GET has no cid and would otherwise register a second IP|UA entry
                   for the same phone (and let scanner prefetches dismiss the QR prematurely). */
                onClientActivity = { clientId, kind ->
                    if (kind != "page") onRemoteActivity(session, clientId)
                },
            )
            remoteSession = session
            remoteMode = true
            remoteAutoDismissArmed = true
            dialogVisible = true
            discovery.start(session.url, partyMode = false)
            scheduleRemoteTimeout()
            pruneRemoteClients()
        } catch (e: Exception) { onStatus("无法启动手机遥控：${e.message}") }
    }

    fun showRemoteQr(): Boolean {
        if (remoteSession == null) return false
        remoteMode = true
        // Only auto-dismiss when no phone is connected yet; reopening while connected lets
        // another phone scan without closing in their face.
        remoteAutoDismissArmed = remoteConnectedCount == 0
        dialogVisible = true
        return true
    }

    fun revokeRemote() = closeSession(true)

    fun closeForm() = closeSession(false)

    fun close() {
        closeSession(false)
        closeSession(true)
    }

    private companion object {
        const val REMOTE_IDLE_MS = 1_800_000L
        const val CLIENT_ACTIVE_MS = 20_000L
    }
}
