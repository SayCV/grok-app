package com.grokapp.remote

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 手机镜像配对：解析桌面端二维码 / 深链里的镜像 URL，并持久化到私有存储。
 *
 * URL 形态（来自 src-tauri/src/mirror/lan.rs::mirror_path_url）:
 *   http://<lan-ip>:<port>/t/<token>/
 *   https://<random>.trycloudflare.com/t/<token>/   (公网隧道)
 *
 * 支持多台电脑：hosts 是列表，active_url 指向当前使用的那台。
 */
object Pairing {

    data class PairingInfo(
        val baseUrl: String,   // 含 /t/<token>/ 前缀，带尾斜杠
        val token: String,
        val isTunnel: Boolean,
        val savedAt: Long,
        val label: String = "", // 用户重命名，空则按地址推导
    )

    private const val PREFS = "mirror_pairing"
    private const val KEY_HOSTS = "hosts"
    private const val KEY_ACTIVE = "active_url"

    private const val K_URL = "url"
    private const val K_TOKEN = "token"
    private const val K_SAVED_AT = "saved_at"
    private const val K_LABEL = "label"

    // 1.0.x 只存一台，这些键仅用于迁移
    private const val LEGACY_BASE_URL = "base_url"
    private const val LEGACY_TOKEN = "token"
    private const val LEGACY_SAVED_AT = "saved_at"

    private fun prefs(c: Context): SharedPreferences =
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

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
        val base = scheme + "://" + uri.host + (if (uri.port != -1) ":${uri.port}" else "") +
            path.substring(0, prefixEnd)
        val baseWithSlash = if (base.endsWith("/")) base else "$base/"
        return PairingInfo(
            baseUrl = baseWithSlash,
            token = token,
            isTunnel = host.endsWith(".trycloudflare.com"),
            savedAt = System.currentTimeMillis(),
        )
    }

    /** 无自定义名称时按地址推导：隧道只显示子域名，局域网显示 ip:port。 */
    fun defaultLabel(baseUrl: String): String {
        val uri = try {
            Uri.parse(baseUrl)
        } catch (_: Exception) {
            null
        } ?: return baseUrl
        val host = uri.host ?: return baseUrl
        return when {
            host.endsWith(".trycloudflare.com") -> host.removeSuffix(".trycloudflare.com")
            uri.port != -1 -> "$host:${uri.port}"
            else -> host
        }
    }

    /** 列表里显示的电脑名。 */
    fun nameOf(info: PairingInfo): String =
        info.label.ifBlank { defaultLabel(info.baseUrl) }

    fun loadAll(context: Context): List<PairingInfo> {
        val p = prefs(context)
        migrateLegacy(p)
        return readHosts(p)
    }

    /** 当前电脑；没有显式 active 时退回列表第一台。 */
    fun load(context: Context): PairingInfo? {
        val p = prefs(context)
        migrateLegacy(p)
        val hosts = readHosts(p)
        if (hosts.isEmpty()) return null
        val active = p.getString(KEY_ACTIVE, null)
        return hosts.firstOrNull { it.baseUrl == active } ?: hosts.first()
    }

    /** 保存（同地址覆盖已有项）并设为当前电脑。 */
    fun save(context: Context, info: PairingInfo) {
        val p = prefs(context)
        migrateLegacy(p)
        val hosts = readHosts(p).toMutableList()
        val idx = hosts.indexOfFirst { it.baseUrl == info.baseUrl }
        // 重新扫码不应冲掉用户给这台电脑起的名字
        val entry = if (idx >= 0) info.copy(label = hosts[idx].label) else info
        if (idx >= 0) hosts[idx] = entry else hosts.add(entry)
        writeHosts(p, hosts)
        p.edit().putString(KEY_ACTIVE, entry.baseUrl).apply()
        // 旧版键始终同步保留：即便新格式读不出来，重装/回退也不会丢配对
        writeLegacy(p, entry)
    }

    fun setActive(context: Context, baseUrl: String) {
        val p = prefs(context)
        p.edit().putString(KEY_ACTIVE, baseUrl).apply()
        readHosts(p).firstOrNull { it.baseUrl == baseUrl }?.let { writeLegacy(p, it) }
    }

    fun rename(context: Context, baseUrl: String, label: String) {
        val p = prefs(context)
        val hosts = readHosts(p).toMutableList()
        val idx = hosts.indexOfFirst { it.baseUrl == baseUrl }
        if (idx < 0) return
        hosts[idx] = hosts[idx].copy(label = label.trim())
        writeHosts(p, hosts)
    }

    /** 移除一台；移掉的若是当前电脑，自动切到剩下的第一台。 */
    fun remove(context: Context, baseUrl: String) {
        val p = prefs(context)
        val hosts = readHosts(p).toMutableList()
        val removed = hosts.removeAll { it.baseUrl == baseUrl }
        if (!removed) return
        writeHosts(p, hosts)
        if (p.getString(KEY_ACTIVE, null) == baseUrl) {
            val next = hosts.firstOrNull()?.baseUrl
            if (next == null) {
                p.edit().remove(KEY_ACTIVE).apply()
                // 用户主动删掉最后一台，才清掉旧版备份
                p.edit()
                    .remove(LEGACY_BASE_URL)
                    .remove(LEGACY_TOKEN)
                    .remove(LEGACY_SAVED_AT)
                    .apply()
            } else {
                p.edit().putString(KEY_ACTIVE, next).apply()
                readHosts(p).firstOrNull { it.baseUrl == next }?.let { writeLegacy(p, it) }
            }
        }
    }

    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
    }

    private fun readHosts(p: SharedPreferences): List<PairingInfo> {
        val raw = p.getString(KEY_HOSTS, null) ?: return emptyList()
        val arr = try {
            JSONArray(raw)
        } catch (_: Exception) {
            return emptyList()
        }
        val out = ArrayList<PairingInfo>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val url = o.optString(K_URL, "")
            val token = o.optString(K_TOKEN, "")
            if (url.isEmpty() || token.isEmpty()) continue
            out.add(
                PairingInfo(
                    baseUrl = url,
                    token = token,
                    isTunnel = url.contains("trycloudflare.com"),
                    savedAt = o.optLong(K_SAVED_AT, 0L),
                    label = o.optString(K_LABEL, ""),
                )
            )
        }
        return out
    }

    private fun writeHosts(p: SharedPreferences, hosts: List<PairingInfo>) {
        val arr = JSONArray()
        hosts.forEach { h ->
            arr.put(
                JSONObject()
                    .put(K_URL, h.baseUrl)
                    .put(K_TOKEN, h.token)
                    .put(K_SAVED_AT, h.savedAt)
                    .put(K_LABEL, h.label)
            )
        }
        p.edit().putString(KEY_HOSTS, arr.toString()).apply()
    }

    /** 1.0.x 的单条配对（base_url/token/saved_at）升格为列表第一条。 */
    private fun migrateLegacy(p: SharedPreferences) {
        val legacyUrl = p.getString(LEGACY_BASE_URL, null) ?: return
        val legacyToken = p.getString(LEGACY_TOKEN, null) ?: return
        val hosts = readHosts(p).toMutableList()
        if (hosts.none { it.baseUrl == legacyUrl }) {
            hosts.add(
                PairingInfo(
                    baseUrl = legacyUrl,
                    token = legacyToken,
                    isTunnel = legacyUrl.contains("trycloudflare.com"),
                    savedAt = p.getLong(LEGACY_SAVED_AT, 0L),
                )
            )
            writeHosts(p, hosts)
            if (p.getString(KEY_ACTIVE, null) == null) {
                p.edit().putString(KEY_ACTIVE, legacyUrl).apply()
            }
        }
        // 关键：迁移不删旧键。旧键是兜底备份，删了就再也没法从 1.0.x 格式恢复。
    }

    /** 旧版单条格式始终保留一份（当前电脑）。 */
    private fun writeLegacy(p: SharedPreferences, info: PairingInfo) {
        p.edit()
            .putString(LEGACY_BASE_URL, info.baseUrl)
            .putString(LEGACY_TOKEN, info.token)
            .putLong(LEGACY_SAVED_AT, info.savedAt)
            .apply()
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
