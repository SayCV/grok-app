package com.grokapp.remote

import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat

/** 「已保存的电脑」列表：点击连接，长按重命名，右侧移除。 */
object HostList {

    fun render(activity: MainActivity) {
        val hosts = Pairing.loadAll(activity)
        val activeUrl = Pairing.load(activity)?.baseUrl
        val box = activity.hostBox
        box.removeAllViews()

        activity.hostSection.visibility = if (hosts.isEmpty()) View.GONE else View.VISIBLE
        activity.hostTitle.text = activity.getString(R.string.hosts_title, hosts.size)

        hosts.forEachIndexed { index, info ->
            box.addView(buildRow(activity, info, info.baseUrl == activeUrl))
            if (index != hosts.lastIndex) box.addView(divider(activity))
        }
    }

    private fun buildRow(
        activity: MainActivity,
        info: Pairing.PairingInfo,
        isActive: Boolean,
    ): View {
        val row = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(activity, 10), 0, dp(activity, 10))
        }

        val name = TextView(activity).apply {
            text = if (isActive) "● " + Pairing.nameOf(info) else "○ " + Pairing.nameOf(info)
            textSize = 16f
            setTextColor(
                ContextCompat.getColor(
                    activity,
                    if (isActive) R.color.brand_primary else R.color.brand_fg,
                )
            )
            if (isActive) setTypeface(typeface, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f,
            )
            setOnClickListener { switchTo(activity, info) }
            setOnLongClickListener {
                rename(activity, info)
                true
            }
        }

        val remove = TextView(activity).apply {
            text = activity.getString(R.string.host_remove)
            textSize = 13f
            setTextColor(ContextCompat.getColor(activity, R.color.brand_muted))
            setPadding(dp(activity, 16), dp(activity, 8), 0, dp(activity, 8))
            setOnClickListener {
                Pairing.remove(activity, info.baseUrl)
                Ui.toast(
                    activity,
                    activity.getString(R.string.host_removed, Pairing.nameOf(info)),
                )
                if (info.baseUrl == activity.currentBase) activity.currentBase = null
                render(activity)
            }
        }

        row.addView(name)
        row.addView(remove)
        return row
    }

    private fun switchTo(activity: MainActivity, info: Pairing.PairingInfo) {
        Pairing.save(activity, info)
        Connector.connect(activity, info)
    }

    private fun rename(activity: MainActivity, info: Pairing.PairingInfo) {
        val input = EditText(activity).apply {
            setText(Pairing.nameOf(info))
            setHint(R.string.host_rename_hint)
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT
            setSelection(text.length)
        }
        val pad = dp(activity, 20)
        val holder = FrameLayout(activity).apply {
            setPadding(pad, dp(activity, 8), pad, 0)
            addView(
                input,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
        AlertDialog.Builder(activity)
            .setTitle(R.string.host_rename)
            .setView(holder)
            .setPositiveButton(R.string.ok) { _, _ ->
                Pairing.rename(activity, info.baseUrl, input.text.toString())
                render(activity)
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun divider(activity: MainActivity): View = View(activity).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            1,
        )
        setBackgroundColor(ContextCompat.getColor(activity, R.color.brand_divider))
    }

    private fun dp(activity: MainActivity, value: Int): Int =
        (value * activity.resources.displayMetrics.density).toInt()
}
