package com.grokapp.remote

import android.view.View

/** 配对状态 → 连接动作。 */
object Connector {

    /** 读已存配对，探测主机后决定进入 WebView 或回到配对页。 */
    fun refresh(activity: MainActivity) {
        val info = Pairing.load(activity)
        if (info == null) {
            Ui.showPairingPane(activity)
            return
        }
        activity.statusText.text = activity.getString(R.string.status_checking)
        activity.statusText.visibility = View.VISIBLE
        activity.pairingPane.visibility = View.VISIBLE
        activity.webview.visibility = View.GONE
        activity.executor.execute {
            val ok = Pairing.probeHealth(info.baseUrl)
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                if (ok) {
                    Ui.showWebview(activity, info.baseUrl)
                } else {
                    Ui.showPairingPane(activity)
                    activity.statusText.text = activity.getString(R.string.status_unreachable)
                    activity.statusText.visibility = View.VISIBLE
                }
            }
        }
    }

    /** 新配对（扫码 / 深链）成功后直接进入。 */
    fun connect(activity: MainActivity, info: Pairing.PairingInfo) {
        activity.executor.execute {
            val ok = Pairing.probeHealth(info.baseUrl)
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                if (ok) {
                    Ui.toast(activity, activity.getString(R.string.pair_ok))
                    Ui.showWebview(activity, info.baseUrl)
                } else {
                    // 主机暂时不可达也保存配对，方便主机上线后「重新连接」
                    activity.statusText.text = activity.getString(R.string.status_unreachable)
                    activity.statusText.visibility = View.VISIBLE
                    activity.pairingPane.visibility = View.VISIBLE
                    activity.webview.visibility = View.GONE
                }
            }
        }
    }
}
