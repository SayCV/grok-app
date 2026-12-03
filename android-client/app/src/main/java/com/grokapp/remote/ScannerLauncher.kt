package com.grokapp.remote

import android.content.Context
import android.content.Intent

/** 从主界面跳转到扫码页。 */
object ScannerLauncher {
    fun open(context: Context) {
        val intent = Intent(context, ScannerActivity::class.java)
        // 防御：Activity 未在 manifest 声明 / Context 非 Activity 时不要静默崩掉主线程
        if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (e: Exception) {
            val msg = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
            Ui2.toast(context as? android.app.Activity ?: return, context.getString(R.string.scan_launch_failed, msg))
        }
    }
}
