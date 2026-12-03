package com.grokapp.remote

import android.view.View
import android.widget.Toast

/** 界面状态切换。 */
object Ui {

    fun showPairingPane(activity: MainActivity) {
        activity.currentBase = null
        activity.pairingPane.visibility = View.VISIBLE
        activity.webview.visibility = View.GONE
        activity.statusText.visibility = View.GONE
    }

    fun showWebview(activity: MainActivity, baseUrl: String) {
        activity.currentBase = baseUrl
        activity.pairingPane.visibility = View.GONE
        activity.statusText.visibility = View.GONE
        activity.webview.visibility = View.VISIBLE
        activity.webview.loadUrl(baseUrl, mapOf("Cache-Control" to "no-cache"))
    }

    fun toast(activity: MainActivity, msg: String) {
        Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
    }
}
