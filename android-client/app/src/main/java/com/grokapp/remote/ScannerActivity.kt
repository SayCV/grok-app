package com.grokapp.remote

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

/** 扫码配对页：CameraX 预览 + ML Kit 本地识别二维码。 */
class ScannerActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var hintText: TextView
    private lateinit var grantBtn: Button
    private val analysisExecutor = Executors.newSingleThreadExecutor()
    private var handled = false

    private val cameraPermission = Manifest.permission.CAMERA

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_scanner)

        previewView = findViewById(R.id.preview_view)
        hintText = findViewById(R.id.scan_hint)
        grantBtn = findViewById(R.id.btn_grant)

        grantBtn.setOnClickListener {
            requestPermissions(arrayOf(cameraPermission), REQ_CAMERA)
        }

        hintText.text = getString(R.string.scan_hint)
        maybeStartCamera()
    }

    private fun hasCameraPermission() =
        ContextCompat.checkSelfPermission(this, cameraPermission) == PackageManager.PERMISSION_GRANTED

    private fun maybeStartCamera() {
        if (hasCameraPermission()) {
            grantBtn.visibility = android.view.View.GONE
            startCamera()
        } else {
            requestPermissions(arrayOf(cameraPermission), REQ_CAMERA)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_CAMERA) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                startCamera()
            } else {
                hintText.text = getString(R.string.scan_permission_rationale)
                grantBtn.visibility = android.view.View.VISIBLE
            }
        }
    }

    @SuppressLint("UnsafeOptInUsageError")
    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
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
                if (!handled) decode(proxy, scanner)
                else proxy.close()
            }

            provider.unbindAll()
            provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
        }, ContextCompat.getMainExecutor(this))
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
            .addOnCompleteListener { proxy.close() }
    }

    override fun onDestroy() {
        analysisExecutor.shutdownNow()
        super.onDestroy()
    }

    companion object {
        private const val REQ_CAMERA = 4001
    }
}

/** ScannerActivity 用的轻量 toast（避免依赖 MainActivity）。 */
object Ui2 {
    fun toast(activity: android.app.Activity, msg: String) {
        android.widget.Toast.makeText(activity, msg, android.widget.Toast.LENGTH_SHORT).show()
    }
}
