package com.grokapp.remote

import android.view.View
import android.widget.Toast

/** 界面状态切换。 */
object Ui {

    /** 未配对 / 主机不可达：完整配对页。 */
    fun showPairingPane(activity: MainActivity) {
        activity.currentBase = null
        activity.pairingPane.visibility = View.VISIBLE
        activity.webview.visibility = View.GONE
        activity.statusText.visibility = View.GONE
        HostList.render(activity)
    }

    /** 已连接时打开电脑列表（保留当前镜像页，点当前电脑即可原样返回）。 */
    fun openHosts(activity: MainActivity) {
        activity.pairingPane.visibility = View.VISIBLE
        activity.webview.visibility = View.GONE
        activity.statusText.visibility = View.GONE
        HostList.render(activity)
    }

    fun showWebview(activity: MainActivity, baseUrl: String) {
        activity.currentBase = baseUrl
        activity.pairingPane.visibility = View.GONE
        activity.statusText.visibility = View.GONE
        activity.webview.visibility = View.VISIBLE
        // 同一台电脑切回来时不重载，保留 SPA 里的滚动与输入状态
        if (activity.loadedBase != baseUrl) {
            activity.loadedBase = baseUrl
            activity.webview.loadUrl(baseUrl, mapOf("Cache-Control" to "no-cache"))
            hintBackToHosts(activity)
        }
    }

    /** 首次连上时提示一次：返回键就是电脑列表入口，不需要任何悬浮按钮。 */
    private fun hintBackToHosts(activity: MainActivity) {
        val prefs = activity.getSharedPreferences("ui_hints", android.content.Context.MODE_PRIVATE)
        if (prefs.getBoolean("back_to_hosts", false)) return
        prefs.edit().putBoolean("back_to_hosts", true).apply()
        toast(activity, activity.getString(R.string.hint_back_to_hosts))
    }

    /** 正在探测主机：先露出配对页（含电脑列表），避免黑屏等待。 */
    fun markChecking(activity: MainActivity) {
        activity.statusText.text = activity.getString(R.string.status_checking)
        activity.pairingPane.visibility = View.VISIBLE
        activity.webview.visibility = View.GONE
        activity.statusText.visibility = View.VISIBLE
        HostList.render(activity)
    }

    fun toast(activity: MainActivity, msg: String) {
        Toast.makeText(activity, msg, Toast.LENGTH_SHORT).show()
    }
}
