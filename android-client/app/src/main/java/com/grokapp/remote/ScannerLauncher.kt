package com.grokapp.remote

import android.content.Context
import android.content.Intent

/** 从主界面跳转到扫码页。 */
object ScannerLauncher {
    fun open(context: Context) {
        context.startActivity(Intent(context, ScannerActivity::class.java))
    }
}
