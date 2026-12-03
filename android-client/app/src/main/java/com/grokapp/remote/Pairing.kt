package com.grokapp.remote

import android.content.Context
import android.net.Uri
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * 手机镜像配对：解析桌面端二维码 / 深链里的镜像 URL，并持久化到私有存储。
 *
 * URL 形态（来自 src-tauri/src/mirror/lan.rs::mirror_path_url）:
 *   http://<lan-ip>:<port>/t/<token>/
 *   https://<random>.trycloudflare.com/t/<token>/   (公网隧道)
 */
object Pairing {

    data class PairingInfo(
        val baseUrl: String,   // 含 /t/<token>/ 前缀，带尾斜杠
        val token: String,
        val isTunnel: Boolean,
        val savedAt: Long,
    )

    private const val PREFS = "mirror_pairing"
    private const val KEY_BASE_URL = "base_url"
    private const val KEY_TOKEN = "token"
    private const val KEY_SAVED_AT = "saved_at"

    /** 从二维码文本 / 深链中提取配对信息；无效返回 null。 */
    fun parse(raw: String): PairingInfo? {
        val text = raw.trim()
        if (text.isEmpty()) return null

        // 深链形态： grokapp://pair?url=<encoded mirror url>
        if (text.startsWith("grokapp://", ignoreCase = true)) {
            val uri = Uri.parse(text)
            if (!uri.host.orEmpty().equals("pair", true)) return null
            val embedded = uri.getQueryParameter("url") ?: return null
            return parseMirrorUrl(embedded)
        }
        return parseMirrorUrl(text)
    }

    /** 直接解析镜像 URL。 */
    fun parseMirrorUrl(raw: String): PairingInfo? {
        val text = raw.trim()
        if (text.isEmpty()) return null
        val uri = try {
            Uri.parse(text)
        } catch (_: Exception) {
            null
        } ?: return null

        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host ?: return null
        if (uri.port == -1 && scheme == "http") {
            // trycloudflare 隧道等 https 默认端口
            if (!host.endsWith(".trycloudflare.com")) return null
        }
        // 路径必须含 /t/<token>/（token 32 字节 base64url ≈ 43 字符）
        val path = uri.path ?: return null
        val m = Regex("^/t/([^/]+)").find(path) ?: return null
        val token = m.groupValues[1]
        if (token.isEmpty()) return null
        val prefixEnd = path.indexOf(token) + token.length
        val base = text.substringBefore(path).let { prefix ->
            scheme + "://" + uri.host + (if (uri.port != -1) ":${uri.port}" else "") + path.substring(0, prefixEnd)
        }
        val baseWithSlash = if (base.endsWith("/")) base else "$base/"
        return PairingInfo(
            baseUrl = baseWithSlash,
            token = token,
            isTunnel = host.endsWith(".trycloudflare.com"),
            savedAt = System.currentTimeMillis(),
        )
    }

    fun save(context: Context, info: PairingInfo) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_BASE_URL, info.baseUrl)
            .putString(KEY_TOKEN, info.token)
            .putLong(KEY_SAVED_AT, info.savedAt)
        .apply()
    }

    fun load(context: Context): PairingInfo? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val base = p.getString(KEY_BASE_URL, null) ?: return null
        val token = p.getString(KEY_TOKEN, null) ?: return null
        return PairingInfo(base, token, base.contains("trycloudflare.com"), p.getLong(KEY_SAVED_AT, 0L))
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    /** GET <base>api/health，成功返回 true。桌面端实现见 src-tauri/src/mirror/http.rs::health_handler。 */
    fun probeHealth(baseUrl: String, timeoutMs: Int = 4000): Boolean {
        return try {
            val conn = URL(baseUrl + "api/health").openConnection() as HttpURLConnection
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.requestMethod = "GET"
            try {
                conn.responseCode in 200..299
            } finally {
                conn.disconnect()
            }
        } catch (_: Exception) {
            false
        }
    }
}
