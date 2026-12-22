package io.github.umysy.cards

import io.github.umysy.cards.core.Backup
import io.github.umysy.cards.core.BackupMerge
import io.github.umysy.cards.core.CardProgress
import io.github.umysy.cards.core.FsrsState
import io.github.umysy.cards.core.Grade
import io.github.umysy.cards.core.MergeOutcome
import io.github.umysy.cards.core.ReviewRecord
import io.github.umysy.cards.data.GitHubSync
import io.github.umysy.cards.data.GitHubSyncConfig
import io.github.umysy.cards.data.GitHubSyncOutcome
import io.github.umysy.cards.data.HttpResponse
import io.github.umysy.cards.data.SyncHttpClient
import io.github.umysy.cards.data.SyncResult
import io.github.umysy.cards.ui.formatSyncTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.io.IOException
import java.util.Base64
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GitHubSyncTest {
    private data class RecordedCall(
        val method: String,
        val url: String,
        val headers: Map<String, String>,
        val body: String?,
    )

    private class FakeHttp(private val handler: (RecordedCall) -> HttpResponse) : SyncHttpClient {
        val calls = mutableListOf<RecordedCall>()
        override fun request(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse {
            val call = RecordedCall(method, url, headers, body)
            calls += call
            return handler(call)
        }
    }

    private val cfg = GitHubSyncConfig(
        repo = "umysy/knowledgelearning-sources",
        path = "progress.json",
        token = "github_pat_test123",
    )

    @Test
    fun uploadCreatesNewFileWhenRemoteMissing() {
        val http = FakeHttp { call ->
            when (call.method) {
                "GET" -> HttpResponse(404, """{"message":"Not Found"}""")
                "PUT" -> HttpResponse(201, """{"content":{"sha":"newsha"}}""")
                else -> error("unexpected ${call.method}")
            }
        }
        val res = GitHubSync(http).upload(cfg, """{"version":1,"progress":[]}""")
        assertIs<SyncResult.Ok<Unit>>(res)
        assertEquals(2, http.calls.size)
        val put = http.calls[1]
        assertEquals("https://api.github.com/repos/umysy/knowledgelearning-sources/contents/progress.json", put.url)
        assertEquals("Bearer github_pat_test123", put.headers["Authorization"])
        val obj = Json.decodeFromString<JsonObject>(put.body!!)
        assertNull(obj["sha"])
        val decoded = Base64.getDecoder().decode(obj["content"]!!.jsonPrimitive.content).decodeToString()
        assertEquals("""{"version":1,"progress":[]}""", decoded)
    }

    @Test
    fun uploadUpdatesExistingFileWithSha() {
        val http = FakeHttp { call ->
            when (call.method) {
                "GET" -> HttpResponse(200, """{"sha":"abc123"}""")
                "PUT" -> HttpResponse(200, """{"content":{"sha":"def456"}}""")
                else -> error("unexpected ${call.method}")
            }
        }
        val res = GitHubSync(http).upload(cfg, """{"version":1}""")
        assertIs<SyncResult.Ok<Unit>>(res)
        val obj = Json.decodeFromString<JsonObject>(http.calls[1].body!!)
        assertEquals("abc123", obj["sha"]?.jsonPrimitive?.content)
    }

    @Test
    fun uploadRetriesOnceOnConflict() {
        var getCount = 0
        var putCount = 0
        val http = FakeHttp { call ->
            when (call.method) {
                "GET" -> {
                    getCount++
                    HttpResponse(200, """{"sha":"sha$getCount"}""")
                }
                "PUT" -> {
                    putCount++
                    if (putCount == 1) HttpResponse(409, """{"message":"conflict"}""")
                    else HttpResponse(200, """{"content":{"sha":"sha3"}}""")
                }
                else -> error("unexpected")
            }
        }
        val res = GitHubSync(http).upload(cfg, """{"version":1}""")
        assertIs<SyncResult.Ok<Unit>>(res)
        assertEquals(2, getCount)
        assertEquals(2, putCount)
        val secondPut = Json.decodeFromString<JsonObject>(http.calls[3].body!!)
        assertEquals("sha2", secondPut["sha"]?.jsonPrimitive?.content)
    }

    @Test
    fun downloadReturnsRawBody() {
        val http = FakeHttp { call ->
            assertEquals("application/vnd.github.raw+json", call.headers["Accept"])
            HttpResponse(200, """{"version":1,"progress":[]}""")
        }
        val res = GitHubSync(http).download(cfg)
        assertIs<SyncResult.Ok<String>>(res)
        assertEquals("""{"version":1,"progress":[]}""", res.value)
    }

    @Test
    fun downloadNotFoundReturnsFriendlyError() {
        val http = FakeHttp { HttpResponse(404, "") }
        val res = GitHubSync(http).download(cfg)
        assertIs<SyncResult.Err>(res)
        assertTrue(res.message.contains("云端还没有进度文件"))
    }

    @Test
    fun authAndNetworkErrorsAreReadable() {
        val unauth = GitHubSync(FakeHttp { HttpResponse(401, """{"message":"Bad credentials"}""") }).upload(cfg, "{}")
        assertIs<SyncResult.Err>(unauth)
        assertTrue(unauth.message.contains("令牌无效"))
        assertTrue(unauth.message.contains("Bad credentials"))

        val forbidden = GitHubSync(FakeHttp { call ->
            if (call.method == "GET") HttpResponse(404, "") else HttpResponse(403, "")
        }).upload(cfg, "{}")
        assertIs<SyncResult.Err>(forbidden)
        assertTrue(forbidden.message.contains("写入权限"))

        val offline = GitHubSync(FakeHttp { throw IOException("timeout") }).download(cfg)
        assertIs<SyncResult.Err>(offline)
        assertTrue(offline.message.contains("连不上 GitHub"))
    }

    @Test
    fun sanitizeTokenStripsWhitespaceAndBearerPrefix() {
        val messy = cfg.copy(token = "  Bearer github_pat_abc\n 123\r\t456  ")
        assertEquals("github_pat_abc123456", messy.cleanToken)
    }

    @Test
    fun buildUrlNormalizesFullRepoUrlAndRejectsInvalid() {
        val sync = GitHubSync(FakeHttp { error("unused") })
        assertEquals(
            "https://api.github.com/repos/umysy/knowledgelearning-sources/contents/dir/progress.json",
            sync.buildUrl(cfg.copy(repo = "https://github.com/umysy/knowledgelearning-sources.git", path = "/dir/progress.json")),
        )
        assertNull(sync.buildUrl(cfg.copy(token = "  ")))
        assertNull(sync.buildUrl(cfg.copy(repo = "just-one-part")))
    }

    @Test
    fun formatSyncTimeWorks() {
        val now = 1_797_808_292_667L
        assertEquals("还没同步过", formatSyncTime(null, now))
        assertEquals("上次同步：刚刚", formatSyncTime(now - 10_000L, now))
        assertEquals("上次同步：15 分钟前", formatSyncTime(now - 15 * 60_000L, now))
    }

    private fun fsrs(lastReview: Long, due: Long = lastReview + 86_400_000L) =
        FsrsState(state = "REVIEW", stability = 3.0, difficulty = 5.0, due = due, lastReview = lastReview)

    private fun encodeBackup(b: Backup): String = Json.encodeToString(Backup.serializer(), b)

    private fun mergeJson(localJson: String, remoteJson: String, now: Long = 9000L): MergeOutcome {
        val l = Json.decodeFromString(Backup.serializer(), localJson)
        val r = Json.decodeFromString(Backup.serializer(), remoteJson)
        val m = BackupMerge.merge(l, r, now)
        return MergeOutcome(
            mergedJson = encodeBackup(m),
            localChanged = !BackupMerge.sameContent(l, m),
            remoteChanged = !BackupMerge.sameContent(r, m),
            pulledCards = (m.progress.map { it.cardId }.toSet() - l.progress.map { it.cardId }.toSet()).size,
            pulledLogs = (m.logs.size - l.logs.size).coerceAtLeast(0),
        )
    }

    @Test
    fun mergePreservesBothDevicesAndNeverWipesCloudFromEmptyLocal() {
        val remote = Backup(
            version = 1,
            exportedAt = 2000L,
            progress = listOf(
                CardProgress("a", fsrs = fsrs(1000L), starred = true),
                CardProgress("egg.1", seen = true),
            ),
            logs = listOf(ReviewRecord(1, "a", Grade.GOOD, 1000L)),
        )
        val emptyLocal = Backup(version = 1, exportedAt = 3000L, progress = emptyList(), logs = emptyList())
        val merged = BackupMerge.merge(emptyLocal, remote, now = 4000L)
        assertTrue(BackupMerge.sameContent(remote, merged))
        assertEquals(2, merged.progress.size)
        assertTrue(merged.progress.first { it.cardId == "a" }.starred)
        assertEquals(1, merged.logs.size)
    }

    @Test
    fun mergeCombinesDifferentCardsAndTakesNewerReviewForSameCard() {
        val local = Backup(
            version = 1,
            exportedAt = 5000L,
            progress = listOf(
                CardProgress("shared", fsrs = fsrs(4000L)),
                CardProgress("local-only", fsrs = fsrs(3000L)),
            ),
            logs = listOf(
                ReviewRecord(1, "shared", Grade.GOOD, 1000L),
                ReviewRecord(2, "shared", Grade.GOOD, 4000L),
                ReviewRecord(3, "local-only", Grade.AGAIN, 3000L),
            ),
        )
        val remote = Backup(
            version = 1,
            exportedAt = 4500L,
            progress = listOf(
                CardProgress("shared", fsrs = fsrs(2000L), seen = true),
                CardProgress("remote-only", fsrs = fsrs(2500L), flagged = true),
            ),
            logs = listOf(
                ReviewRecord(1, "shared", Grade.GOOD, 1000L),
                ReviewRecord(2, "shared", Grade.HARD, 2000L),
                ReviewRecord(3, "remote-only", Grade.GOOD, 2500L),
            ),
        )
        val merged = BackupMerge.merge(local, remote, now = 6000L)
        assertEquals(listOf("local-only", "remote-only", "shared"), merged.progress.map { it.cardId })
        val shared = merged.progress.first { it.cardId == "shared" }
        assertEquals(4000L, shared.fsrs?.lastReview)
        assertTrue(shared.seen)
        assertEquals(5, merged.logs.size)
        assertEquals(listOf(1000L, 2000L, 2500L, 3000L, 4000L), merged.logs.map { it.at })
    }

    @Test
    fun syncSkipsPutWhenEmptyLocalPullsFromRemote() {
        val remote = Backup(
            version = 1,
            exportedAt = 2000L,
            progress = listOf(CardProgress("a", fsrs = fsrs(1000L))),
            logs = listOf(ReviewRecord(1, "a", Grade.GOOD, 1000L)),
        )
        val remoteB64 = Base64.getEncoder().encodeToString(encodeBackup(remote).toByteArray(Charsets.UTF_8))
        val http = FakeHttp { call ->
            when (call.method) {
                "GET" -> HttpResponse(200, """{"sha":"rsha","content":"$remoteB64"}""")
                else -> error("Empty local should NOT PUT to remote!")
            }
        }
        val emptyLocalJson = encodeBackup(Backup(1, 3000L, emptyList(), emptyList()))
        val res = GitHubSync(http).sync(cfg, emptyLocalJson) { l, r -> mergeJson(l, r) }
        val ok = assertIs<SyncResult.Ok<GitHubSyncOutcome>>(res).value
        assertTrue(ok.localChanged)
        assertFalse(ok.remoteChanged)
        assertEquals(1, ok.pulledCards)
        assertEquals(1, http.calls.size)
    }

    @Test
    fun syncRefusesToOverwriteCorruptRemote() {
        val badB64 = Base64.getEncoder().encodeToString("not-json".toByteArray(Charsets.UTF_8))
        val http = FakeHttp { call ->
            when (call.method) {
                "GET" -> HttpResponse(200, """{"sha":"rsha","content":"$badB64"}""")
                else -> error("Must not PUT when remote is corrupt")
            }
        }
        val res = GitHubSync(http).sync(cfg, encodeBackup(Backup(1, 1000L, emptyList(), emptyList()))) { l, r -> mergeJson(l, r) }
        val err = assertIs<SyncResult.Err>(res)
        assertTrue(err.message.contains("未覆盖云端"))
        assertEquals(1, http.calls.size)
    }
}
