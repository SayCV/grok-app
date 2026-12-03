package com.grokapp.remote

import android.content.Intent
import android.net.Uri

/** grokapp://pair?url=<mirror url> 深链处理。 */
object DeepLinks {

    fun handle(activity: MainActivity, intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val data: Uri = intent.data ?: return
        val info = Pairing.parse(data.toString())
        if (info == null) {
            Ui.toast(activity, activity.getString(R.string.pair_bad_qr))
            return
        }
        Pairing.save(activity, info)
        Ui.toast(activity, activity.getString(R.string.deep_link_repaired))
        Connector.connect(activity, info)
    }
}
