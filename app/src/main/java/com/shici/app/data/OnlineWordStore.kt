package com.shici.app.data

import android.content.Context
import com.shici.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** 一个在线词包 */
data class PackInfo(
    val id: String,
    val name: String,
    val desc: String,
    val count: Int,
    val file: String,
    val sizeKb: Int,
)

data class CatalogResult(val packs: List<PackInfo>, val fromCache: Boolean)

class OnlineException(message: String) : Exception(message)

/**
 * 在线词库客户端。
 *
 * 词包托管在项目的 GitHub 仓库 `wordpacks/` 目录：
 *   catalog.json  —— 目录（词包列表）
 *   cet4.json ... —— 每个词包一个 JSON
 *
 * 拉取时按顺序尝试多个镜像：自定义镜像（调试用）→ GitHub Contents API →
 * raw.githubusercontent.com → jsDelivr CDN。目录会缓存在本地，断网时显示上次的目录，
 * 词包下载后写入 Room，之后完全离线可用。
 */
object OnlineWordStore {

    private const val REPO = "lhy003x/shici"
    private const val BRANCH = "main"
    private const val PREFS = "online_cache"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .build()

    private data class Mirror(val base: String, val githubApi: Boolean = false)

    private fun mirrors(): List<Mirror> {
        val list = mutableListOf<Mirror>()
        val custom = BuildConfig.PACK_MIRROR.trim().trimEnd('/')
        if (custom.isNotEmpty()) list += Mirror(custom)
        list += Mirror("https://api.github.com/repos/$REPO/contents/wordpacks", githubApi = true)
        list += Mirror("https://raw.githubusercontent.com/$REPO/$BRANCH/wordpacks")
        list += Mirror("https://cdn.jsdelivr.net/gh/$REPO@$BRANCH/wordpacks")
        return list
    }

    private fun fetchBlocking(file: String): String {
        var lastError = "未知错误"
        for (m in mirrors()) {
            val url = if (m.githubApi) "${m.base}/$file?ref=$BRANCH" else "${m.base}/$file"
            try {
                val builder = Request.Builder()
                    .url(url)
                    .header("User-Agent", "shici-android")
                if (m.githubApi) builder.header("Accept", "application/vnd.github.raw")
                client.newCall(builder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        lastError = "HTTP ${resp.code}"
                        return@use
                    }
                    val body = resp.body?.string().orEmpty()
                    if (body.isBlank()) {
                        lastError = "返回内容为空"
                        return@use
                    }
                    return body
                }
            } catch (e: Exception) {
                lastError = e.message ?: e.javaClass.simpleName
            }
        }
        throw OnlineException("网络不可用（$lastError），请检查网络后重试")
    }

    /** 拉取词库目录；失败时回退到上次缓存的目录 */
    suspend fun catalog(context: Context): CatalogResult = withContext(Dispatchers.IO) {
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        try {
            val text = fetchBlocking("catalog.json")
            val packs = parseCatalog(text)
            sp.edit().putString("catalog", text).apply()
            CatalogResult(packs, fromCache = false)
        } catch (e: Exception) {
            val cached = sp.getString("catalog", null)
            if (cached != null) {
                val packs = runCatching { parseCatalog(cached) }.getOrNull()
                if (packs != null) return@withContext CatalogResult(packs, fromCache = true)
            }
            throw if (e is OnlineException) e else OnlineException(e.message ?: "获取在线词库失败")
        }
    }

    /** 下载词包原始 JSON 文本 */
    suspend fun pack(file: String): String = withContext(Dispatchers.IO) {
        fetchBlocking(file)
    }

    private fun parseCatalog(text: String): List<PackInfo> {
        val root = JSONObject(text)
        val arr = root.optJSONArray("packs") ?: throw OnlineException("词库目录格式有误")
        val list = ArrayList<PackInfo>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            list += PackInfo(
                id = o.optString("id"),
                name = o.optString("name"),
                desc = o.optString("desc"),
                count = o.optInt("count"),
                file = o.optString("file"),
                sizeKb = o.optInt("sizeKb"),
            )
        }
        if (list.isEmpty()) throw OnlineException("词库目录是空的")
        return list
    }
}
