package com.grokapp.remote

import android.view.View

/** 配对状态 → 连接动作。 */
object Connector {

    /**
     * 读已存配对，探测主机后决定进入 WebView 或回到配对页。
     *
     * 多电脑：当前那台不可达时，按列表顺序探测其他电脑，能连上就自动切过去（家里/公司
     * 两台机器来回用最省事）；全都不可达才回配对页并提示。
     */
    fun refresh(activity: MainActivity) {
        val hosts = Pairing.loadAll(activity)
        if (hosts.isEmpty()) {
            Ui.showPairingPane(activity)
            return
        }
        val active = Pairing.load(activity) ?: hosts.first()
        Ui.markChecking(activity)
        activity.executor.execute {
            val ok = Pairing.probeHealth(active.baseUrl)
            val fallback = if (ok) {
                null
            } else {
                hosts.firstOrNull {
                    it.baseUrl != active.baseUrl && Pairing.probeHealth(it.baseUrl)
                }
            }
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                when {
                    ok -> Ui.showWebview(activity, active.baseUrl)
                    fallback != null -> {
                        Pairing.setActive(activity, fallback.baseUrl)
                        Ui.toast(
                            activity,
                            activity.getString(R.string.host_switched, Pairing.nameOf(fallback)),
                        )
                        Ui.showWebview(activity, fallback.baseUrl)
                    }
                    else -> {
                        Ui.showPairingPane(activity)
                        activity.statusText.text = activity.getString(R.string.status_unreachable)
                        activity.statusText.visibility = View.VISIBLE
                    }
                }
            }
        }
    }

    /** 新配对（扫码 / 深链 / 手动地址）或列表里点选后直接进入。 */
    fun connect(activity: MainActivity, info: Pairing.PairingInfo) {
        Ui.markChecking(activity)
        activity.executor.execute {
            val ok = Pairing.probeHealth(info.baseUrl)
            activity.runOnUiThread {
                if (activity.isFinishing || activity.isDestroyed) return@runOnUiThread
                if (ok) {
                    Pairing.setActive(activity, info.baseUrl)
                    Ui.toast(activity, activity.getString(R.string.pair_ok))
                    Ui.showWebview(activity, info.baseUrl)
                } else {
                    // 主机暂时不可达也保留配对，方便主机上线后重连
                    Ui.showPairingPane(activity)
                    activity.statusText.text = activity.getString(R.string.status_unreachable)
                    activity.statusText.visibility = View.VISIBLE
                }
            }
        }
    }
}
