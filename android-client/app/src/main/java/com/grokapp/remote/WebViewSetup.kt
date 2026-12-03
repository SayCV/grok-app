package com.grokapp.remote

import android.annotation.SuppressLint
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient

/** WebView 初始化与导航守卫。 */
object WebViewSetup {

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
        }
        activity.webview.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: android.webkit.PermissionRequest) {
                activity.runOnUiThread { request.grant(request.resources) }
            }
        }
    }
}
