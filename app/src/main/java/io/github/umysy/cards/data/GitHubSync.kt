package io.github.umysy.cards.data

import android.content.Context
import io.github.umysy.cards.core.MergeOutcome
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Base64

const val DEFAULT_SYNC_REPO = "umysy/knowledgelearning-sources"
const val DEFAULT_SYNC_PATH = "progress.json"

/** 清理粘贴令牌时可能带进来的空白、换行或误复制的 Bearer/token 前缀。 */
fun sanitizeToken(raw: String): String {
    val strippedPrefix = raw.trim()
        .removePrefix("Bearer ")
        .removePrefix("bearer ")
        .removePrefix("token ")
        .removePrefix("Token ")
    return strippedPrefix.replace(Regex("\\s+"), "")
}

/** GitHub 进度同步配置。令牌只存在本机应用私有目录，不随系统备份上传。 */
data class GitHubSyncConfig(
    val repo: String = DEFAULT_SYNC_REPO,
    val path: String = DEFAULT_SYNC_PATH,
    val token: String = "",
    val autoUpload: Boolean = true,
) {
    val cleanToken: String get() = sanitizeToken(token)
    val isConfigured: Boolean
        get() = repo.trim().isNotEmpty() && path.trim().isNotEmpty() && cleanToken.isNotEmpty()
}

sealed interface SyncResult<out T> {
    data class Ok<T>(val value: T) : SyncResult<T>
    data class Err(val message: String) : SyncResult<Nothing>
}

data class GitHubSyncOutcome(
    val mergedJson: String,
    val localChanged: Boolean,
    val remoteChanged: Boolean,
    val pulledCards: Int,
    val pulledLogs: Int,
)

private data class RemoteFile(val sha: String, val content: String)

data class HttpResponse(val code: Int, val body: String)

interface SyncHttpClient {
    fun request(method: String, url: String, headers: Map<String, String>, body: String? = null): HttpResponse
}

class UrlConnectionHttpClient(private val timeoutMs: Int = 15_000) : SyncHttpClient {
    override fun request(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            headers.forEach { (k, v) -> setRequestProperty(k, v) }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
        }
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            HttpResponse(code, text)
        } finally {
            conn.disconnect()
        }
    }
}

@Serializable
private data class PutContentRequest(
    val message: String,
    val content: String,
    val sha: String? = null,
)

/**
 * 通过 GitHub Contents API 读写单个进度文件。
 * 上传前先查远端文件的 sha（更新需要带 sha，首次新建不带）；拉取直接请求原始文本，避免 1MB base64 限制。
 */
class GitHubSync(private val http: SyncHttpClient = UrlConnectionHttpClient()) {
    private val json = Json { ignoreUnknownKeys = true }

    fun upload(config: GitHubSyncConfig, jsonText: String): SyncResult<Unit> {
        val url = buildUrl(config) ?: return SyncResult.Err(invalidConfigMessage(config))
        val cleanToken = config.cleanToken
        val headers = authHeaders(cleanToken, accept = "application/vnd.github+json")
        return try {
            val firstAttempt = uploadOnce(url, headers, jsonText, cleanToken)
            if (firstAttempt is SyncResult.Err && firstAttempt.message == CONFLICT_MARKER) {
                // 远端刚刚有变动导致 sha 过期，重新查一次 sha 再试一次
                val retry = uploadOnce(url, headers, jsonText, cleanToken)
                if (retry is SyncResult.Err && retry.message == CONFLICT_MARKER) {
                    SyncResult.Err("同步冲突，请稍后重试")
                } else {
                    retry
                }
            } else {
                firstAttempt
            }
        } catch (_: IOException) {
            SyncResult.Err("连不上 GitHub，请检查网络或代理")
        }
    }

    fun download(config: GitHubSyncConfig): SyncResult<String> {
        val url = buildUrl(config) ?: return SyncResult.Err(invalidConfigMessage(config))
        val cleanToken = config.cleanToken
        val headers = authHeaders(cleanToken, accept = "application/vnd.github.raw+json")
        return try {
            val resp = http.request("GET", url, headers)
            when (resp.code) {
                200 -> SyncResult.Ok(resp.body)
                404 -> SyncResult.Err("云端还没有进度文件，先点「上传到 GitHub」试试")
                else -> SyncResult.Err(httpErrorMessage(resp, forWrite = false, tokenLen = cleanToken.length))
            }
        } catch (_: IOException) {
            SyncResult.Err("连不上 GitHub，请检查网络或代理")
        }
    }

    /**
     * 双向合并同步：先拉云端再合并，只有云端确实需要更新时才提交；
     * 哪怕本机刚重装为空，也只会把云端合并回来，绝不会把云端盖空。
     */
    fun sync(
        config: GitHubSyncConfig,
        localJson: String,
        merge: (localJson: String, remoteJson: String) -> MergeOutcome,
    ): SyncResult<GitHubSyncOutcome> {
        val url = buildUrl(config) ?: return SyncResult.Err(invalidConfigMessage(config))
        val cleanToken = config.cleanToken
        val headers = authHeaders(cleanToken, accept = "application/vnd.github+json")
        return try {
            val first = syncOnce(url, headers, cleanToken, localJson, merge)
            if (first is SyncResult.Err && first.message == CONFLICT_MARKER) {
                val retry = syncOnce(url, headers, cleanToken, localJson, merge)
                if (retry is SyncResult.Err && retry.message == CONFLICT_MARKER) {
                    SyncResult.Err("同步冲突，请稍后重试")
                } else {
                    retry
                }
            } else {
                first
            }
        } catch (_: IOException) {
            SyncResult.Err("连不上 GitHub，请检查网络或代理")
        }
    }

    private fun syncOnce(
        url: String,
        headers: Map<String, String>,
        cleanToken: String,
        localJson: String,
        merge: (String, String) -> MergeOutcome,
    ): SyncResult<GitHubSyncOutcome> {
        val remote = when (val r = fetchRemoteFile(url, headers, cleanToken)) {
            is SyncResult.Ok -> r.value
            is SyncResult.Err -> return r
        }
        if (remote == null) {
            // 云端还没有文件：首次创建
            return when (val put = putFile(url, headers, localJson, sha = null, tokenLen = cleanToken.length)) {
                is SyncResult.Ok -> SyncResult.Ok(
                    GitHubSyncOutcome(localJson, localChanged = false, remoteChanged = true, pulledCards = 0, pulledLogs = 0),
                )
                is SyncResult.Err -> put
            }
        }
        val merged = runCatching { merge(localJson, remote.content) }.getOrElse {
            return SyncResult.Err("云端进度文件格式不对，已停止同步（未覆盖云端）")
        }
        if (merged.remoteChanged) {
            when (val put = putFile(url, headers, merged.mergedJson, sha = remote.sha, tokenLen = cleanToken.length)) {
                is SyncResult.Ok -> Unit
                is SyncResult.Err -> return put
            }
        }
        return SyncResult.Ok(
            GitHubSyncOutcome(
                mergedJson = merged.mergedJson,
                localChanged = merged.localChanged,
                remoteChanged = merged.remoteChanged,
                pulledCards = merged.pulledCards,
                pulledLogs = merged.pulledLogs,
            ),
        )
    }

    private fun fetchRemoteFile(url: String, headers: Map<String, String>, cleanToken: String): SyncResult<RemoteFile?> {
        val resp = http.request("GET", url, headers)
        return when (resp.code) {
            404 -> SyncResult.Ok(null)
            200 -> {
                val obj = runCatching { json.decodeFromString<JsonObject>(resp.body) }.getOrNull()
                    ?: return SyncResult.Err("远端文件格式异常")
                val sha = obj["sha"]?.jsonPrimitive?.content
                if (sha.isNullOrBlank()) return SyncResult.Err("远端文件格式异常（缺少 sha）")
                val encoded = obj["content"]?.jsonPrimitive?.content?.replace(Regex("\\s+"), "")
                val text = if (!encoded.isNullOrEmpty()) {
                    runCatching { Base64.getDecoder().decode(encoded).decodeToString() }.getOrNull()
                        ?: return SyncResult.Err("远端文件内容解码失败")
                } else {
                    // 文件大于 1MB 时 Contents API 不内联 content，改用 raw 头再取一次
                    val rawResp = http.request("GET", url, authHeaders(cleanToken, accept = "application/vnd.github.raw+json"))
                    if (rawResp.code != 200) return SyncResult.Err(httpErrorMessage(rawResp, forWrite = false, tokenLen = cleanToken.length))
                    rawResp.body
                }
                SyncResult.Ok(RemoteFile(sha, text))
            }
            else -> SyncResult.Err(httpErrorMessage(resp, forWrite = false, tokenLen = cleanToken.length))
        }
    }

    private fun putFile(
        url: String,
        headers: Map<String, String>,
        jsonText: String,
        sha: String?,
        tokenLen: Int,
    ): SyncResult<Unit> {
        val encoded = Base64.getEncoder().encodeToString(jsonText.toByteArray(Charsets.UTF_8))
        val payload = json.encodeToString(PutContentRequest("同步知识卡进度", encoded, sha))
        val putResp = http.request("PUT", url, headers, payload)
        return when (putResp.code) {
            200, 201 -> SyncResult.Ok(Unit)
            409 -> SyncResult.Err(CONFLICT_MARKER)
            else -> SyncResult.Err(httpErrorMessage(putResp, forWrite = true, tokenLen = tokenLen))
        }
    }

    private fun uploadOnce(url: String, headers: Map<String, String>, jsonText: String, cleanToken: String): SyncResult<Unit> {
        val sha = when (val meta = fetchSha(url, headers, cleanToken.length)) {
            is SyncResult.Ok -> meta.value
            is SyncResult.Err -> return meta
        }
        return putFile(url, headers, jsonText, sha, cleanToken.length)
    }

    private fun fetchSha(url: String, headers: Map<String, String>, tokenLen: Int): SyncResult<String?> {
        val resp = http.request("GET", url, headers)
        return when (resp.code) {
            200 -> {
                val sha = runCatching {
                    json.decodeFromString<JsonObject>(resp.body)["sha"]?.jsonPrimitive?.content
                }.getOrNull()
                if (sha.isNullOrBlank()) SyncResult.Err("远端文件格式异常（缺少 sha）")
                else SyncResult.Ok(sha)
            }
            404 -> SyncResult.Ok(null)
            else -> SyncResult.Err(httpErrorMessage(resp, forWrite = false, tokenLen = tokenLen))
        }
    }

    private fun authHeaders(token: String, accept: String): Map<String, String> = mapOf(
        "Authorization" to "Bearer $token",
        "Accept" to accept,
        "X-GitHub-Api-Version" to "2022-11-28",
        "User-Agent" to "knowledgelearning-android",
    )

    internal fun buildUrl(config: GitHubSyncConfig): String? {
        val repo = config.repo.trim().removePrefix("https://github.com/").removeSuffix(".git").trim('/')
        val parts = repo.split('/')
        if (parts.size != 2 || parts.any { it.isBlank() || it.any(Char::isWhitespace) }) return null
        val pathSegments = config.path.trim().trim('/').split('/').filter { it.isNotEmpty() }
        if (pathSegments.isEmpty() || config.cleanToken.isEmpty()) return null
        val encodedPath = pathSegments.joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        return "https://api.github.com/repos/${parts[0]}/${parts[1]}/contents/$encodedPath"
    }

    private fun invalidConfigMessage(config: GitHubSyncConfig): String = when {
        config.cleanToken.isEmpty() -> "还没有填写 GitHub 令牌"
        config.repo.trim().split('/').size != 2 -> "仓库格式应为「用户名/仓库名」"
        else -> "请填写文件路径（如 progress.json）"
    }

    private fun httpErrorMessage(resp: HttpResponse, forWrite: Boolean, tokenLen: Int): String {
        val detail = runCatching {
            json.decodeFromString<JsonObject>(resp.body)["message"]?.jsonPrimitive?.content
        }.getOrNull()?.take(80)
        val base = when (resp.code) {
            401 -> "令牌无效或已过期（已发 $tokenLen 位）"
            403 -> if (forWrite) "令牌没有写入权限（需要给该仓库开 Contents 读写权限）" else "没有权限读取该仓库，请检查令牌范围"
            404 -> "找不到这个仓库或路径，请检查仓库名和令牌权限"
            422 -> "提交被拒绝，请检查仓库默认分支是否已初始化"
            else -> "GitHub 返回错误（HTTP ${resp.code}）"
        }
        return if (detail.isNullOrBlank()) base else "$base：$detail"
    }

    companion object {
        private const val CONFLICT_MARKER = "__CONFLICT__"
    }
}

class GitHubSyncPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("github_sync", Context.MODE_PRIVATE)

    fun load(): GitHubSyncConfig = GitHubSyncConfig(
        repo = prefs.getString("repo", DEFAULT_SYNC_REPO) ?: DEFAULT_SYNC_REPO,
        path = prefs.getString("path", DEFAULT_SYNC_PATH) ?: DEFAULT_SYNC_PATH,
        token = prefs.getString("token", "") ?: "",
        autoUpload = prefs.getBoolean("auto_upload", true),
    )

    fun save(config: GitHubSyncConfig) {
        prefs.edit()
            .putString("repo", config.repo.trim().ifEmpty { DEFAULT_SYNC_REPO })
            .putString("path", config.path.trim().ifEmpty { DEFAULT_SYNC_PATH })
            .putBoolean("auto_upload", config.autoUpload)
            .putString("token", config.cleanToken)
            .apply()
    }

    fun lastSyncAt(): Long? = prefs.getLong("last_sync_at", -1L).takeIf { it > 0L }

    fun setLastSyncAt(at: Long) {
        prefs.edit().putLong("last_sync_at", at).apply()
    }
}
