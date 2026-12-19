package tv.prism.ui.widgets

import android.content.Context
import android.content.res.Configuration
import android.os.SystemClock
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import tv.prism.ui.LocalDeviceProfile

private fun hasConnectedHardwareKeyboard(context: Context): Boolean {
    val config = context.resources.configuration
    return config.keyboard != Configuration.KEYBOARD_NOKEYS &&
        config.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO
}

private fun hardwareKeyboardSuppressesIme(context: Context): Boolean {
    if (!hasConnectedHardwareKeyboard(context)) return false
    val allowed = runCatching {
        Settings.Secure.getInt(context.contentResolver, "show_ime_with_hard_keyboard", 0) == 1
    }.getOrDefault(false)
    return !allowed
}

@Composable internal fun Input(value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, secret: Boolean = false, keyboardType: KeyboardType = KeyboardType.Text, manualKeyboard: Boolean = false, onSubmit: (() -> Unit)? = null, downTarget: FocusAnchor? = null, onEditingChange: (Boolean) -> Unit = {}) {
    val deviceProfile = LocalDeviceProfile.current
    val inputMode = LocalInputModeManager.current
    /* manualKeyboard exists to stop TV D-pad traversal from popping up the soft keyboard.
       On touch-first devices in Touch mode, keep BasicTextField directly editable (readOnly = false)
       so the first tap starts TextInputSession synchronously and native caret placement / paste work. */
    val useManualKeyboard = manualKeyboard &&
        (!deviceProfile.touchFirst || inputMode.inputMode != InputMode.Touch)
    var focused by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(!manualKeyboard) }
    var imeRequestId by remember { mutableIntStateOf(0) }
    var lastImeRequestAt by remember { mutableLongStateOf(0L) }
    var textChangeToken by remember { mutableIntStateOf(0) }
    var typedWithoutIme by remember { mutableStateOf(false) }
    var softImeShownInSession by remember { mutableStateOf(false) }
    var imeUnavailableHint by remember { mutableStateOf<String?>(null) }
    var wasImeVisible by remember { mutableStateOf(false) }
    var textFieldValue by remember { mutableStateOf(TextFieldValue(value, selection = TextRange(value.length))) }
    val selfFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val view = LocalView.current
    val imm = remember(context) { context.getSystemService(InputMethodManager::class.java) }
    val config = LocalConfiguration.current
    val hardKeyboardConnected = config.keyboard != Configuration.KEYBOARD_NOKEYS &&
        config.hardKeyboardHidden == Configuration.HARDKEYBOARDHIDDEN_NO
    var hwSuppressesIme by remember { mutableStateOf(false) }
    LaunchedEffect(context, hardKeyboardConnected, focused, editing, imeRequestId) {
        hwSuppressesIme = if (!hardKeyboardConnected) {
            false
        } else {
            withContext(Dispatchers.IO) { hardwareKeyboardSuppressesIme(context) }
        }
    }
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val latestImeVisible by rememberUpdatedState(imeVisible)
    val latestFocused by rememberUpdatedState(focused)
    val latestEditing by rememberUpdatedState(editing)
    val latestUseManualKeyboard by rememberUpdatedState(useManualKeyboard)
    val latestTextChangeToken by rememberUpdatedState(textChangeToken)
    val c = LocalPrismColors.current

    fun requestImeSession(resetCursorToEnd: Boolean = true) {
        if (resetCursorToEnd) {
            textFieldValue = textFieldValue.copy(
                selection = TextRange(textFieldValue.text.length),
                composition = null,
            )
        }
        imeUnavailableHint = null
        if (!latestImeVisible) softImeShownInSession = false
        lastImeRequestAt = SystemClock.uptimeMillis()
        if (manualKeyboard) editing = true
        runCatching { selfFocus.requestFocus() }
        imeRequestId++
    }

    LaunchedEffect(value) {
        if (textFieldValue.text != value) textFieldValue = TextFieldValue(value, selection = TextRange(value.length))
    }
    LaunchedEffect(editing) {
        if (!editing) {
            typedWithoutIme = false
            softImeShownInSession = false
        }
        onEditingChange(editing)
    }
    LaunchedEffect(imeVisible) {
        if (imeVisible) {
            wasImeVisible = true
            softImeShownInSession = true
            typedWithoutIme = false
            imeUnavailableHint = null
        } else if (wasImeVisible) {
            wasImeVisible = false
            // A stale close-insets drop from a prior Back press must not cancel a fresh tap/OK.
            if (manualKeyboard && editing && SystemClock.uptimeMillis() - lastImeRequestAt > 450L) {
                editing = false
            }
        }
    }
    /* A read-only field can still be handed the IME the moment it gains focus, which is exactly
       when the remote is travelling through with direction keys. Keep it closed until OK asks. */
    LaunchedEffect(focused, editing, useManualKeyboard) {
        if (useManualKeyboard && focused && !editing) {
            withFrameNanos { }
            keyboardController?.hide()
        }
    }
    /* Recomposition must flip BasicTextField(readOnly = false) and acquire focus before
       Compose's TextInputSession accepts showSoftInput. Always attempt to show before diagnosing
       failures so custom car ROMs with filtered enabledInputMethodList are never blocked early. */
    LaunchedEffect(imeRequestId) {
        if (imeRequestId == 0) return@LaunchedEffect
        val requestTextToken = latestTextChangeToken
        repeat(2) { withFrameNanos { } }
        var waitFocusMs = 0
        while (!latestFocused && waitFocusMs < 240) {
            delay(20)
            waitFocusMs += 20
        }
        if (!latestFocused || (latestUseManualKeyboard && !latestEditing)) return@LaunchedEffect

        // Wait for CoreTextField's startInputSession (isActive(view) && isAcceptingText),
        // then request soft input once (no repeated showSoftInput loop fighting Back presses).
        var waitInputMs = 0
        while ((imm?.isActive(view) != true || !imm.isAcceptingText) && waitInputMs < 240) {
            if (!latestFocused || (latestUseManualKeyboard && !latestEditing)) return@LaunchedEffect
            delay(20)
            waitInputMs += 20
        }
        if (!latestFocused || (latestUseManualKeyboard && !latestEditing)) return@LaunchedEffect

        keyboardController?.show()
        val posted = CompletableDeferred<Boolean>()
        view.post {
            if (latestFocused && (!latestUseManualKeyboard || latestEditing)) {
                val ok = runCatching {
                    val target = view.findFocus() ?: view
                    if (!target.hasFocus()) target.requestFocus()
                    imm?.showSoftInput(target, 0) == true
                }.getOrDefault(false)
                posted.complete(ok)
            } else {
                posted.complete(false)
            }
        }
        val showAccepted = withTimeoutOrNull(250L) { posted.await() } == true

        var observeMs = 0
        while (!latestImeVisible && latestTextChangeToken == requestTextToken && observeMs < 720) {
            if (!latestFocused || (latestUseManualKeyboard && !latestEditing)) return@LaunchedEffect
            delay(60)
            observeMs += 60
        }
        if (!latestImeVisible && latestTextChangeToken == requestTextToken &&
            latestFocused && (!latestUseManualKeyboard || latestEditing)
        ) {
            val (enabledImes, suppressedByHw) = withContext(Dispatchers.IO) {
                val list = runCatching { imm?.enabledInputMethodList.orEmpty() }.getOrDefault(emptyList())
                val suppressed = hardwareKeyboardSuppressesIme(context)
                list to suppressed
            }
            hwSuppressesIme = suppressedByHw
            val activeNow = imm?.isActive(view) == true && imm.isAcceptingText
            imeUnavailableHint = when {
                enabledImes.isEmpty() ->
                    "系统未启用输入法，可在系统设置启用或使用手机输入"
                suppressedByHw ->
                    "系统因外接键盘策略禁止弹出软键盘，请在系统设置开启或使用手机输入"
                !activeNow || !showAccepted ->
                    "未能唤起系统输入法，可检查系统输入法设置或使用手机输入"
                else -> null
            }
        }
    }
    BasicTextField(value = textFieldValue, onValueChange = {
        val previousText = textFieldValue.text
        textFieldValue = it
        if (it.text != previousText) {
            textChangeToken++
            imeUnavailableHint = null
            if (!imeVisible) typedWithoutIme = true
            onChange(it.text)
        }
    }, singleLine = true, readOnly = useManualKeyboard && !editing,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = {
            keyboardController?.hide()
            if (manualKeyboard) editing = false
            /* Where the next control lives depends on the page: an inline button sits to the
               right (导入/搜索), a stacked form continues below (保存/扫码输入). */
            if (onSubmit != null) onSubmit() else if (!focusManager.moveFocus(FocusDirection.Right)) focusManager.moveFocus(FocusDirection.Down)
        }),
        textStyle = TextStyle(color = c.foreground, fontSize = 16.sp),
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        modifier = modifier.onPreviewKeyEvent { event ->
            val down = event.type == KeyEventType.KeyDown
            /* External hardware keyboards (with show_ime_with_hard_keyboard=0) and floating car IMEs
               keep WindowInsets.ime at 0 while the user is actively editing; preserve Left/Right caret
               movement and Enter submission until the user leaves via Up/Down or blur. */
            val nonImeEditing = editing && !imeVisible &&
                (typedWithoutIme || (hwSuppressesIme && !softImeShownInSession))
            if (editing && imeVisible) false
            else if (nonImeEditing && event.key in setOf(Key.DirectionLeft, Key.DirectionRight, Key.Enter, Key.NumPadEnter)) false
            else if (down && manualKeyboard && event.key in PrismConfirmKeys) {
                requestImeSession(resetCursorToEnd = !editing)
                true
            }
            // 键盘收起后，方向键交回页面导航；键盘显示期间留给文字编辑。
            else if (down && event.key == Key.DirectionRight) {
                if (manualKeyboard && editing) { editing = false; keyboardController?.hide() }
                focusManager.moveFocus(FocusDirection.Right); true
            }
            else if (down && event.key == Key.DirectionLeft) {
                if (manualKeyboard && editing) { editing = false; keyboardController?.hide() }
                focusManager.moveFocus(FocusDirection.Left); true
            }
            /* BasicTextField eats Down to move its caret, which would trap the remote in the
               field while suggestions sit right below it. A single-line field has no caret line
               to move to, so Down always leaves — closing the IME first if it is still up. */
            else if (down && event.key == Key.DirectionDown) {
                if (manualKeyboard && editing) { editing = false; keyboardController?.hide() }
                /* 页面点名了落点就照点名走，几何搜索只认正下方最近的控件。 */
                if (!downTarget.requestIfAttached()) focusManager.moveFocus(FocusDirection.Down)
                true
            }
            /* Up is eaten the same way (caret line movement), which would make the nav bar
               unreachable from the field. Single line, so there is nowhere to move to. */
            else if (down && event.key == Key.DirectionUp) {
                if (manualKeyboard && editing) { editing = false; keyboardController?.hide() }
                focusManager.moveFocus(FocusDirection.Up); true
            }
            else false
        }
        .focusRequester(selfFocus)
        .pointerHoverIcon(PointerIcon.Text)
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val downPosition = down.position
                val downTime = down.uptimeMillis
                var canceled = down.isConsumed
                val touchSlop = viewConfiguration.touchSlop
                val longPressTimeout = viewConfiguration.longPressTimeoutMillis
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.changes.size > 1) canceled = true
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.isConsumed || (change.position - downPosition).getDistance() > touchSlop) {
                        canceled = true
                    }
                    if (!change.pressed) {
                        val elapsed = change.uptimeMillis - downTime
                        if (!canceled && elapsed < longPressTimeout) {
                            val wasReadOnly = latestUseManualKeyboard && !latestEditing
                            requestImeSession(resetCursorToEnd = wasReadOnly)
                        }
                        break
                    }
                }
            }
        }
        .auraFocus(androidx.compose.foundation.shape.RoundedCornerShape(10.dp), 1f).onFocusChanged {
            focused = it.isFocused
            if (it.isFocused) {
                if (manualKeyboard && !useManualKeyboard) editing = true
            } else {
                imeUnavailableHint = null
                if (manualKeyboard) editing = false
            }
        }.border(1.dp, if (c.isLight) c.muted.copy(alpha = .55f) else c.line, RoundedCornerShape(10.dp))
            .background(if (c.isLight && !focused) c.background else c.panel, RoundedCornerShape(10.dp))
            .padding(12.dp),
        decorationBox = { inner ->
            val longHint = hint.length > 22
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(if (longHint || imeUnavailableHint != null) 4.dp else 0.dp)) {
                Box(Modifier.fillMaxWidth()) {
                    /* Masked fields show a fixed-length placeholder and the character count when
                       idle — a full dot grid of a long cookie reads as nothing; the real input
                       appears only while editing. */
                    val maskedIdle = secret && value.isNotEmpty() && !editing
                    if (maskedIdle) Text("••••••••  ${value.length} 字符", color = c.muted, fontSize = 15.sp, maxLines = 1)
                    else {
                        if (value.isEmpty()) Text(if (longHint) "请输入" else hint, color = c.muted, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        inner()
                    }
                }
                if (longHint) Text(hint, color = c.muted, fontSize = 12.sp, lineHeight = 17.sp)
                imeUnavailableHint?.let { notice ->
                    Text(notice, color = c.accent, fontSize = 12.sp, lineHeight = 17.sp)
                }
            }
        })
    }
