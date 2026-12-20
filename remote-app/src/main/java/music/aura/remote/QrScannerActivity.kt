package music.aura.remote

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.util.Size as AndroidSize
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Pack a Camera2 Y-plane buffer safely into a tight `width * height` byte array.
 * Many Android devices report `rowStride > width` and omit trailing padding on the last row,
 * which crashes ZXing if the raw buffer and stride are handed over directly.
 */
internal fun packYPlane(src: ByteArray, width: Int, height: Int, rowStride: Int): ByteArray {
    if (width <= 0 || height <= 0) return ByteArray(0)
    val out = ByteArray(width * height)
    if (rowStride == width && src.size >= out.size) {
        System.arraycopy(src, 0, out, 0, out.size)
        return out
    }
    var y = 0
    while (y < height) {
        val srcStart = y * rowStride
        if (srcStart >= src.size) break
        val available = (src.size - srcStart).coerceAtMost(width)
        System.arraycopy(src, srcStart, out, y * width, available)
        y++
    }
    return out
}

class QrScannerActivity : ComponentActivity() {
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var imageReader: ImageReader? = null
    private var cameraThread: HandlerThread? = null
    private var cameraHandler: Handler? = null
    private var textureView: TextureView? = null
    private var previewSize: AndroidSize = AndroidSize(1280, 720)
    private val decoded = AtomicBoolean(false)
    private var torchOn by mutableStateOf(false)
    private var hintText by mutableStateOf("将电视上的手机遥控二维码放入框内")
    private var requestBuilder: CaptureRequest.Builder? = null

    private val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true,
            ),
        )
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startThread()
            textureView?.let { tv ->
                tv.surfaceTexture?.let { openCamera(it, tv.width, tv.height) }
            }
        } else {
            hintText = "未授予相机权限，请返回使用局域网发现或粘贴链接"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.decorView.setBackgroundColor(0xFF000000.toInt())
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
        setContent {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                AndroidView(
                    factory = { ctx ->
                        TextureView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                                    if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                                        openCamera(st, w, h)
                                    }
                                }
                                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                                    configurePreviewTransform(w, h)
                                }
                                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                                    closeCamera()
                                    return true
                                }
                                override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
                            }
                        }.also { textureView = it }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
                Canvas(Modifier.fillMaxSize()) {
                    val side = minOf(size.width, size.height) * 0.64f
                    val left = (size.width - side) / 2f
                    val top = (size.height - side) / 2f
                    drawRoundRect(
                        color = Color(0xFFE2C383),
                        topLeft = Offset(left, top),
                        size = Size(side, side),
                        cornerRadius = CornerRadius(24f, 24f),
                        style = Stroke(width = 5f),
                    )
                }
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { finish() }) {
                        Text("关闭", color = Color.White, fontSize = 15.sp)
                    }
                    Text("扫码连接电视", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = { toggleTorch() }) {
                        Text(if (torchOn) "关灯" else "照明", color = Color(0xFFE2C383), fontSize = 15.sp)
                    }
                }
                Box(
                    Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = 52.dp, start = 24.dp, end = 24.dp)
                        .background(Color(0xB30D1014), RoundedCornerShape(14.dp))
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                ) {
                    Text(hintText, color = Color.White, fontSize = 13.sp)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        startThread()
        val tv = textureView
        if (tv != null && tv.isAvailable && cameraDevice == null &&
            checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        ) {
            openCamera(tv.surfaceTexture ?: return, tv.width, tv.height)
        }
    }

    override fun onPause() {
        closeCamera()
        stopThread()
        super.onPause()
    }

    private fun startThread() {
        if (cameraThread != null && cameraHandler != null) return
        cameraThread = HandlerThread("AuraQrCamera").also {
            it.start()
            cameraHandler = Handler(it.looper)
        }
    }

    private fun stopThread() {
        cameraThread?.quitSafely()
        runCatching { cameraThread?.join(500) }
        cameraThread = null
        cameraHandler = null
    }

    private fun pickSize(choices: Array<AndroidSize>?, targetW: Int, targetH: Int, maxW: Int): AndroidSize {
        if (choices.isNullOrEmpty()) return AndroidSize(targetW, targetH)
        val bounded = choices.filter { it.width <= maxW && it.height <= maxW }.ifEmpty { choices.toList() }
        val targetRatio = targetW.toFloat() / targetH.toFloat()
        return bounded.minByOrNull { sz ->
            val ratioDiff = abs((sz.width.toFloat() / sz.height.toFloat()) - targetRatio)
            val areaDiff = abs((sz.width * sz.height) - (targetW * targetH)).toFloat() / (targetW * targetH)
            ratioDiff * 2.0f + areaDiff
        } ?: choices.first()
    }

    private fun configurePreviewTransform(viewW: Int, viewH: Int) {
        val tv = textureView ?: return
        if (viewW <= 0 || viewH <= 0 || previewSize.width <= 0 || previewSize.height <= 0) return
        // Back camera buffers are typically landscape relative to portrait phone view.
        val bufW = previewSize.height.toFloat()
        val bufH = previewSize.width.toFloat()
        val viewRatio = viewW.toFloat() / viewH.toFloat()
        val bufRatio = bufW / bufH
        val scaleX: Float
        val scaleY: Float
        if (bufRatio > viewRatio) {
            scaleX = bufRatio / viewRatio
            scaleY = 1f
        } else {
            scaleX = 1f
            scaleY = viewRatio / bufRatio
        }
        val matrix = Matrix()
        matrix.setScale(scaleX, scaleY, viewW / 2f, viewH / 2f)
        tv.setTransform(matrix)
    }

    @SuppressLint("MissingPermission")
    private fun openCamera(surfaceTexture: SurfaceTexture, viewW: Int, viewH: Int) {
        if (cameraDevice != null) return
        startThread()
        val handler = cameraHandler ?: return
        val manager = getSystemService(CameraManager::class.java) ?: run {
            hintText = "当前设备无法访问相机服务"
            return
        }
        val cameraId = runCatching {
            manager.cameraIdList.firstOrNull { id ->
                manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_BACK
            } ?: manager.cameraIdList.firstOrNull()
        }.getOrNull() ?: run {
            hintText = "未检测到可用摄像头"
            return
        }
        val streamMap = runCatching {
            manager.getCameraCharacteristics(cameraId).get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        }.getOrNull()
        previewSize = pickSize(streamMap?.getOutputSizes(SurfaceTexture::class.java), 1280, 720, 1920)
        val analyzeSize = pickSize(streamMap?.getOutputSizes(ImageFormat.YUV_420_888), 640, 480, 1280)
        surfaceTexture.setDefaultBufferSize(previewSize.width, previewSize.height)
        runOnUiThread { configurePreviewTransform(viewW, viewH) }
        val previewSurface = Surface(surfaceTexture)
        val ir = ImageReader.newInstance(analyzeSize.width, analyzeSize.height, ImageFormat.YUV_420_888, 2).also { readerView ->
            imageReader = readerView
            readerView.setOnImageAvailableListener({ imgReader ->
                val img = imgReader.acquireLatestImage() ?: return@setOnImageAvailableListener
                try {
                    if (decoded.get()) return@setOnImageAvailableListener
                    val plane = img.planes[0]
                    val buf = plane.buffer
                    val rawBytes = ByteArray(buf.remaining())
                    buf.get(rawBytes)
                    val packed = packYPlane(rawBytes, img.width, img.height, plane.rowStride)
                    if (packed.size != img.width * img.height) return@setOnImageAvailableListener
                    val source = PlanarYUVLuminanceSource(
                        packed, img.width, img.height, 0, 0, img.width, img.height, false,
                    )
                    val bitmap = BinaryBitmap(HybridBinarizer(source))
                    val raw = runCatching { reader.decodeWithState(bitmap).text }.getOrNull().orEmpty()
                    reader.reset()
                    if (raw.isNotBlank()) {
                        val parsed = RemoteUrlParser.parse(raw)
                        if (parsed != null) {
                            if (decoded.compareAndSet(false, true)) {
                                runOnUiThread {
                                    setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_URL, parsed.fullUrl))
                                    finish()
                                }
                            }
                        } else {
                            runOnUiThread { hintText = "这不是极光音乐电视的遥控二维码" }
                        }
                    }
                } catch (_: Throwable) {
                    reader.reset()
                } finally {
                    img.close()
                }
            }, handler)
        }
        runCatching {
            manager.openCamera(
                cameraId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(device: CameraDevice) {
                        cameraDevice = device
                        val targets = listOf(previewSurface, ir.surface)
                        runCatching {
                            val req = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                addTarget(previewSurface)
                                addTarget(ir.surface)
                                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                            }
                            requestBuilder = req
                            @Suppress("DEPRECATION")
                            device.createCaptureSession(
                                targets,
                                object : CameraCaptureSession.StateCallback() {
                                    override fun onConfigured(session: CameraCaptureSession) {
                                        captureSession = session
                                        runCatching {
                                            session.setRepeatingRequest(req.build(), null, handler)
                                        }.onFailure {
                                            runOnUiThread { hintText = "相机预览启动失败，请返回重试" }
                                        }
                                    }
                                    override fun onConfigureFailed(session: CameraCaptureSession) {
                                        runOnUiThread { hintText = "相机预览配置失败，请返回重试" }
                                    }
                                },
                                handler,
                            )
                        }.onFailure {
                            runOnUiThread { hintText = "无法创建相机会话，请返回重试" }
                        }
                    }

                    override fun onDisconnected(device: CameraDevice) {
                        device.close()
                        cameraDevice = null
                    }

                    override fun onError(device: CameraDevice, error: Int) {
                        device.close()
                        cameraDevice = null
                        runOnUiThread { hintText = "相机启动出错（错误码 $error），请返回重试" }
                    }
                },
                handler,
            )
        }.onFailure {
            hintText = "打开相机失败：${it.message ?: "请检查权限"}"
        }
    }

    private fun toggleTorch() {
        val req = requestBuilder ?: return
        val session = captureSession ?: return
        val handler = cameraHandler ?: return
        torchOn = !torchOn
        req.set(
            CaptureRequest.FLASH_MODE,
            if (torchOn) CaptureRequest.FLASH_MODE_TORCH else CaptureRequest.FLASH_MODE_OFF,
        )
        runCatching { session.setRepeatingRequest(req.build(), null, handler) }
    }

    private fun closeCamera() {
        runCatching { captureSession?.close() }
        captureSession = null
        runCatching { cameraDevice?.close() }
        cameraDevice = null
        runCatching { imageReader?.close() }
        imageReader = null
        requestBuilder = null
    }

    companion object {
        const val EXTRA_URL = "aura_remote_url"
    }
}
