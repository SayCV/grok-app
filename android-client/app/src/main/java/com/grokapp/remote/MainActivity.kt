package com.grokapp.remote

import android.os.Bundle
import android.view.View
import android.webkit.WebView
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import java.util.concurrent.Executors

/**
 * 主界面骨架：未配对 → 配对引导；已配对 → WebView 加载手机镜像 SPA。
 */
class MainActivity : AppCompatActivity() {

    lateinit var webview: WebView
    lateinit var pairingPane: View
    lateinit var statusText: TextView
    lateinit var scanBtn: Button
    lateinit var manualInput: android.widget.EditText
    lateinit var manualBtn: Button
    lateinit var reconnectBtn: Button
    lateinit var disconnectBtn: Button

    val executor = Executors.newSingleThreadExecutor()
    var currentBase: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        // 允许 chrome://inspect 远程调试这个 WebView（仅 debuggable 包生效）
        val debuggable =
            (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        if (debuggable) {
            WebView.setWebContentsDebuggingEnabled(true)
        }

        webview = findViewById(R.id.webview)
        pairingPane = findViewById(R.id.pairing_pane)
        statusText = findViewById(R.id.status_text)
        scanBtn = findViewById(R.id.btn_scan)
        manualInput = findViewById(R.id.url_input)
        manualBtn = findViewById(R.id.btn_manual)
        reconnectBtn = findViewById(R.id.btn_reconnect)
        disconnectBtn = findViewById(R.id.btn_disconnect)

        WebViewSetup.apply(this)
        WebViewSetup.wireChromeClient(this)

        scanBtn.setOnClickListener { ScannerLauncher.open(this) }
        manualBtn.setOnClickListener {
            val raw = manualInput.text.toString().trim()
            val info = Pairing.parseMirrorUrl(raw)
            if (info == null) {
                Ui.toast(this, getString(R.string.pair_bad_qr))
            } else {
                Pairing.save(this, info)
                Connector.connect(this, info)
            }
        }
        reconnectBtn.setOnClickListener { Connector.refresh(this) }
        disconnectBtn.setOnClickListener {
            Pairing.clear(this)
            Ui.showPairingPane(this)
        }

        Connector.refresh(this)
        DeepLinks.handle(this, intent)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        DeepLinks.handle(this, intent)
    }

    override fun onResume() {
        super.onResume()
        // 扫码页返回后，若产生新配对则接管界面（首次进入由 onCreate 的 refresh 驱动）
        if (firstResumeDone) {
            if (currentBase == null) Connector.refresh(this)
        } else {
            firstResumeDone = true
        }
    }

    private var firstResumeDone = false

    override fun onBackPressed() {
        if (webview.canGoBack()) webview.goBack() else super.onBackPressed()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        // 麦克风授权结果交给 WebViewSetup 回填给 WebView 的 getUserMedia 请求
        WebViewSetup.onRequestPermissionsResult(this, requestCode, grantResults)
    }

    override fun onDestroy() {
        executor.shutdownNow()
        super.onDestroy()
    }
}
