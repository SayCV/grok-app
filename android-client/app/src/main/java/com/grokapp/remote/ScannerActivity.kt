package com.grokapp.remote

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

/**
 * 扫码配对页：CameraX 预览 + ML Kit 本地识别二维码。
 *
 * 容错原则：任何启动失败（无相机 / 权限被拒 / CameraX 初始化异常）都只在页内提示，
 * 绝不让异常冒泡导致 Activity 崩溃闪退（那样用户看到的就是"点扫码退回桌面"）。
 */
class ScannerActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var hintText: TextView
    private lateinit var grantBtn: Button
    private lateinit var closeBtn: TextView
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private var handled = false
    private var permissionAsked = false

    private val cameraPermission = Manifest.permission.CAMERA

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_scanner)

        previewView = findViewById(R.id.preview_view)
        hintText = findViewById(R.id.scan_hint)
        grantBtn = findViewById(R.id.btn_grant)
        closeBtn = findViewById(R.id.btn_close)

        // savedInstanceState != null 说明是旋转/重建，别把"已问过一次"误判成永久拒绝
        permissionAsked = savedInstanceState?.getBoolean(STATE_ASKED) ?: false

        closeBtn.setOnClickListener { finish() }
        grantBtn.setOnClickListener { onGrantClicked() }

        hintText.text = getString(R.string.scan_hint)
        maybeStartCamera()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_ASKED, permissionAsked)
    }

    private fun hasCameraPermission() =
        ContextCompat.checkSelfPermission(this, cameraPermission) == PackageManager.PERMISSION_GRANTED

    private fun hasCameraHardware(): Boolean =
        packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)

    private fun maybeStartCamera() {
        if (!hasCameraHardware()) {
            hintText.text = getString(R.string.scan_no_camera)
            grantBtn.visibility = View.GONE
            return
        }
        if (hasCameraPermission()) {
            grantBtn.visibility = View.GONE
            startCamera()
        } else {
            requestCamera()
        }
    }

    private fun requestCamera() {
        permissionAsked = true
        ActivityCompat.requestPermissions(this, arrayOf(cameraPermission), REQ_CAMERA)
    }

    /** 权限被永久拒绝时 requestPermissions 不会再弹窗，只能引导去系统设置。 */
    private fun onGrantClicked() {
        val permanentlyDenied = !ActivityCompat.shouldShowRequestPermissionRationale(
            this,
            cameraPermission,
        )
        if (permissionAsked && permanentlyDenied) {
            openAppSettings()
        } else {
            requestCamera()
        }
    }

    private fun openAppSettings() {
        try {
            startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", packageName, null),
                ),
            )
        } catch (e: Exception) {
            Ui2.toast(this, getString(R.string.scan_permission_rationale))
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_CAMERA) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            grantBtn.visibility = View.GONE
            startCamera()
        } else {
            hintText.text = getString(R.string.scan_permission_rationale)
            grantBtn.visibility = View.VISIBLE
        }
    }

    @SuppressLint("UnsafeOptInUsageError")
    private fun startCamera() {
        val providerFuture = try {
            ProcessCameraProvider.getInstance(this)
        } catch (e: Exception) {
            showCameraError(e)
            return
        }
        providerFuture.addListener({
            try {
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also {
                    it.setSurfaceProvider(previewView.surfaceProvider)
                }
                val options = BarcodeScannerOptions.Builder()
                    .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                    .build()
                val scanner = BarcodeScanning.getClient(options)

                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(analysisExecutor) { proxy ->
                    if (!handled) decode(proxy, scanner) else proxy.close()
                }

                provider.unbindAll()
                provider.bindToLifecycle(
                    this,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis,
                )
            } catch (e: Exception) {
                // 相机被占用 / 无后置相机 / 绑定失败：页内提示，不闪退
                showCameraError(e)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun showCameraError(e: Exception) {
        val msg = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
        hintText.text = getString(R.string.scan_camera_failed, msg)
        grantBtn.visibility = View.GONE
    }

    private fun decode(proxy: ImageProxy, scanner: com.google.mlkit.vision.barcode.BarcodeScanner) {
        val mediaImage = proxy.image ?: run { proxy.close(); return }
        val rotation = proxy.imageInfo.rotationDegrees
        val input = InputImage.fromMediaImage(mediaImage, rotation)
        scanner.process(input)
            .addOnSuccessListener { barcodes ->
                val raw = barcodes.firstOrNull()?.rawValue ?: return@addOnSuccessListener
                if (handled) return@addOnSuccessListener
                val info = Pairing.parse(raw)
                if (info == null) {
                    // 只对「看起来是链接但不是镜像地址」的码提示；无关内容静默忽略
                    val looksLikeLink = raw.startsWith("http") || raw.startsWith("grokapp://")
                    if (looksLikeLink) {
                        handled = true
                        runOnUiThread {
                            Ui2.toast(this, getString(R.string.pair_bad_qr))
                            // 允许重扫：避免一次误扫就锁死页面
                            handled = false
                        }
                    }
                } else {
                    handled = true
                    Pairing.save(this, info)
                    runOnUiThread {
                        Ui2.toast(this, getString(R.string.pair_ok))
                        setResult(RESULT_OK)
                        finish()
                    }
                }
            }
            .addOnFailureListener {
                // 单帧解码失败属于常态，继续下一帧即可
            }
            .addOnCompleteListener { proxy.close() }
    }

    override fun onDestroy() {
        analysisExecutor.shutdownNow()
        super.onDestroy()
    }

    companion object {
        private const val REQ_CAMERA = 4001
        private const val STATE_ASKED = "permission_asked"
    }
}

/** ScannerActivity 用的轻量 toast（避免依赖 MainActivity）。 */
object Ui2 {
    fun toast(activity: android.app.Activity, msg: String) {
        android.widget.Toast.makeText(activity, msg, android.widget.Toast.LENGTH_SHORT).show()
    }
}
