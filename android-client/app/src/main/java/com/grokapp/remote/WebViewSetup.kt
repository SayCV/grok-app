package com.grokapp.remote

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

/** WebView 初始化与导航守卫。 */
object WebViewSetup {

    private const val REQ_MIC = 4101

    /** WebView 发起的、正在等待系统运行时权限的请求。 */
    private var pendingAudioRequest: PermissionRequest? = null

    @SuppressLint("SetJavaScriptEnabled")
    fun apply(activity: MainActivity) {
        activity.webview.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false // 语音输入
            loadWithOverviewMode = true
            useWideViewPort = true
        }
    }

    fun wireChromeClient(activity: MainActivity) {
        activity.webview.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?,
            ): Boolean {
                val url = request?.url?.toString() ?: return false
                val base = activity.currentBase ?: return true
                return !(url.startsWith(base) || url.startsWith("data:") || url.startsWith("blob:"))
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                // 每次文档加载后补一次布局修正（SPA 路由切换不会丢，样式挂在 <head> 上）
                view?.let { injectPhoneLayoutFix(it) }
            }
        }
        activity.webview.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(msg: android.webkit.ConsoleMessage): Boolean {
                // 镜像 SPA 若在 WebView 里卡住，控制台是唯一线索
                android.util.Log.i(
                    "GrokMirror",
                    "[${msg.messageLevel()}] ${msg.message()} (${msg.sourceId()}:${msg.lineNumber()})",
                )
                return true
            }

            override fun onPermissionRequest(request: PermissionRequest) {
                activity.runOnUiThread {
                    val wantsAudio =
                        request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
                    val hasAudio = ContextCompat.checkSelfPermission(
                        activity,
                        Manifest.permission.RECORD_AUDIO,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (wantsAudio && !hasAudio) {
                        // WebView 授权不够，应用自身没拿到 RECORD_AUDIO 时 getUserMedia 仍会失败
                        pendingAudioRequest = request
                        ActivityCompat.requestPermissions(
                            activity,
                            arrayOf(Manifest.permission.RECORD_AUDIO),
                            REQ_MIC,
                        )
                    } else {
                        request.grant(request.resources)
                    }
                }
            }
        }
    }

    /**
     * 手机布局的输入框是绝对定位覆盖层，聊天滚动区没有为它留出高度，导致最后几条
     * 消息被压到输入框后面。桌面端已修（src/styles/phone.part1.css），这里对尚未
     * 升级的桌面端做同样的兼容：用已测量好的 --composer-float-pad 补到滚动末尾。
     *
     * 注入是幂等的（按 id 去重），且只在手机外壳（.app-shell--phone）下生效。
     */
    private fun injectPhoneLayoutFix(view: WebView) {
        val css = """
            .app-shell--phone .lobe-chat__end-pad{height:calc(var(--composer-float-pad,120px) + 12px)}
        """.trimIndent()
        val js = """
            (function(){
              if (document.getElementById('grok-mirror-endpad-fix')) return;
              var st = document.createElement('style');
              st.id = 'grok-mirror-endpad-fix';
              st.textContent = ${org.json.JSONObject.quote(css)};
              (document.head || document.documentElement).appendChild(st);
            })();
        """.trimIndent()
        view.evaluateJavascript(js, null)
    }

    /** 返回 true 表示该 requestCode 已由本模块处理。 */
    fun onRequestPermissionsResult(
        activity: MainActivity,
        requestCode: Int,
        grantResults: IntArray,
    ): Boolean {
        if (requestCode != REQ_MIC) return false
        val req = pendingAudioRequest
        pendingAudioRequest = null
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            req?.grant(req.resources)
        } else {
            req?.deny()
            Ui.toast(activity, activity.getString(R.string.mic_denied))
        }
        return true
    }
}
