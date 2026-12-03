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
    lateinit var removeBtn: Button
    lateinit var hostSection: View
    lateinit var hostTitle: TextView
    lateinit var hostBox: android.widget.LinearLayout

    val executor = Executors.newSingleThreadExecutor()
    var currentBase: String? = null

    /** WebView 里当前已加载的地址（同一台切回来就不重新加载）。 */
    var loadedBase: String? = null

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
        removeBtn = findViewById(R.id.btn_remove)
        hostSection = findViewById(R.id.host_section)
        hostTitle = findViewById(R.id.host_title)
        hostBox = findViewById(R.id.host_box)

        WebViewSetup.apply(this)
        WebViewSetup.wireChromeClient(this)

        scanBtn.setOnClickListener {
            awaitPairResult = true
            ScannerLauncher.open(this)
        }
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
        removeBtn.setOnClickListener {
            val cur = Pairing.load(this)
            if (cur == null) {
                Ui.showPairingPane(this)
            } else {
                Pairing.remove(this, cur.baseUrl)
                Ui.toast(this, getString(R.string.host_removed, Pairing.nameOf(cur)))
                currentBase = null
                Ui.showPairingPane(this)
            }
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
        // 扫码页回来：可能刚添加了一台新电脑，直接连过去
        if (awaitPairResult) {
            awaitPairResult = false
            Connector.refresh(this)
            return
        }
        // 首次进入由 onCreate 的 refresh 驱动
        if (firstResumeDone) {
            if (currentBase == null) Connector.refresh(this)
        } else {
            firstResumeDone = true
        }
    }

    /** 是否刚从扫码页返回（返回后需要重新判定该连哪台电脑）。 */
    private var awaitPairResult = false

    private var firstResumeDone = false

    override fun onBackPressed() {
        // 不占用顶栏：镜像页按返回键打开电脑列表；SPA 内部可后退时先退回上一页
        if (webview.visibility == View.VISIBLE) {
            if (webview.canGoBack()) webview.goBack() else Ui.openHosts(this)
            return
        }
        // 列表页再按返回键才退出应用
        super.onBackPressed()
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
