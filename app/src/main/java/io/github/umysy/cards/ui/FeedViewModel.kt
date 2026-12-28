package io.github.umysy.cards.ui

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.umysy.cards.core.AbCard
import io.github.umysy.cards.core.CardLibrary
import io.github.umysy.cards.core.CardProgress
import io.github.umysy.cards.core.ChoiceCard
import io.github.umysy.cards.core.ConceptCard
import io.github.umysy.cards.core.EggCard
import io.github.umysy.cards.core.Grade
import io.github.umysy.cards.core.KCard
import io.github.umysy.cards.core.Outcome
import io.github.umysy.cards.core.Session
import io.github.umysy.cards.data.CardsDb
import io.github.umysy.cards.data.GitHubSync
import io.github.umysy.cards.data.GitHubSyncConfig
import io.github.umysy.cards.data.GitHubSyncPrefs
import io.github.umysy.cards.data.RoomProgressStore
import io.github.umysy.cards.data.SyncResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 屏幕上要画的全部东西。不含任何逻辑，截图测试直接构造它。 */
data class FeedUi(
    val loading: Boolean = true,
    val card: KCard? = null,
    /** 正在回看历史里的第几张；null 表示在看当前卡。 */
    val peek: Int? = null,
    /** 回看时这张卡当时的结果。 */
    val peekOutcome: Outcome? = null,
    val peekNext: String? = null,
    val flipped: Boolean = false,
    /** 选择题选了第几项（"0"–"3"），或 UI 二选一选了 "a" / "b"。 */
    val picked: String? = null,
    /** 概念卡翻面后选中的评分；没点过就是默认的「记得」。 */
    val grade: Grade = Grade.GOOD,
    val canGoBack: Boolean = false,
    val starred: Boolean = false,
    val flagged: Boolean = false,
    val nextDue: String? = null,
    /** 加练的卡：不评分，也不改排期。 */
    val practice: Boolean = false,
    val toast: Toast? = null,
) {
    /** 是否显示评分按钮：当前概念卡翻面后，或回看自评过的概念卡。 */
    val showGrades get() = card is ConceptCard && (if (peek == null) flipped && !practice else peekOutcome is Outcome.Rated)
}

data class Toast(val text: String, val id: Long)

interface FeedActions {
    fun flip()
    fun pick(choice: String)
    fun grade(g: Grade)
    fun next()
    fun back()
    fun exitPeek()
    fun toggleStar()
    fun toggleFlag()
    fun refresh()
    fun startPractice()

    companion object {
        val None = object : FeedActions {
            override fun flip() {}
            override fun pick(choice: String) {}
            override fun grade(g: Grade) {}
            override fun next() {}
            override fun back() {}
            override fun exitPeek() {}
            override fun toggleStar() {}
            override fun toggleFlag() {}
            override fun refresh() {}
            override fun startPractice() {}
        }
    }
}

class FeedViewModel(app: Application) : AndroidViewModel(app), FeedActions {
    private val session: Session = Session(
        CardLibrary.parse(app.assets.list("cards")!!.sorted().map { name ->
            app.assets.open("cards/$name").bufferedReader().use { it.readText() }
        }),
        RoomProgressStore(CardsDb.open(app)),
    )

    private val syncPrefs = GitHubSyncPrefs(app)
    private val gitHubSync = GitHubSync()

    var ui by mutableStateOf(FeedUi()); private set
    /** 进度或收藏/标记变化时自增，让卡库和设置页感知最新 progress。 */
    var progressVersion by mutableIntStateOf(0); private set
    var syncConfig by mutableStateOf(syncPrefs.load()); private set
    var lastSyncAt by mutableStateOf(syncPrefs.lastSyncAt()); private set
    var syncing by mutableStateOf(false); private set
    var syncMessage by mutableStateOf<String?>(null); private set
    private var dirty = false
    private var toastId = 0L
    /** 去回看之前，当前卡翻没翻面、选了什么、点了什么评分。回来时原样恢复。 */
    private var currentState: FeedUi? = null
    /** 正在保存上一张：这期间再滑一次不能把同一张卡记两遍。 */
    private var committing = false

    init { viewModelScope.launch { session.start(); show() } }

    val progress: Map<String, CardProgress> get() = session.progress
    val cards: List<KCard> get() = session.cards
    suspend fun retention() = session.retention()
    suspend fun leeches() = session.leeches()
    internal val historySize get() = session.history.size

    override fun flip() { if (ui.peek == null && (ui.card is ConceptCard || ui.card is EggCard)) ui = ui.copy(flipped = true) }

    override fun pick(choice: String) {
        if (ui.peek == null && ui.picked == null && (ui.card is ChoiceCard || ui.card is AbCard)) ui = ui.copy(picked = choice)
    }

    override fun grade(g: Grade) {
        val peek = ui.peek
        if (peek == null) { ui = ui.copy(grade = g); return }
        viewModelScope.launch { val msg = session.changeGrade(peek, g); dirty = true; showPeek(peek); toast(msg) }
    }

    override fun next() {
        ui.peek?.let { p -> if (p < session.history.lastIndex) showPeek(p + 1) else backToCurrent(); return }
        if (committing) return
        val card = ui.card ?: return
        val outcome = when (card) {
            is ConceptCard -> if (!ui.flipped) Outcome.Skipped else if (ui.practice) Outcome.Read else Outcome.Rated(ui.grade)
            is ChoiceCard -> ui.picked?.let { Outcome.Answered(it.toInt() == card.answer, it) } ?: Outcome.Skipped
            is AbCard -> ui.picked?.let { Outcome.Answered(it == card.answer.key, it) } ?: Outcome.Skipped
            is EggCard -> Outcome.Read
        }
        committing = true
        viewModelScope.launch {
            try {
                val msg = session.commit(outcome)
                if (outcome != Outcome.Skipped && !ui.practice) dirty = true
                show(); if (msg.isNotEmpty()) toast(msg)
            } finally { committing = false }
        }
    }

    override fun back() {
        val p = ui.peek
        when {
            p == null && session.history.isEmpty() -> toast("这是第一张")
            p == null -> { currentState = ui; showPeek(session.history.lastIndex) }
            p > 0 -> showPeek(p - 1)
            else -> toast("没有更早的了")
        }
    }

    override fun exitPeek() = backToCurrent()

    private fun backToCurrent() {
        val saved = currentState?.takeIf { it.card?.id == session.current?.id }
        if (saved == null) { show(); return }
        currentState = null
        val p = saved.card?.let { session.progress[it.id] }
        ui = saved.copy(starred = p?.starred == true, flagged = p?.flagged == true, toast = ui.toast)
    }

    override fun toggleStar() {
        val id = ui.card?.id ?: return
        toggleStarById(id, showToast = true)
    }

    override fun toggleFlag() {
        val id = ui.card?.id ?: return
        toggleFlagById(id, showToast = true)
    }

    fun toggleStarById(cardId: String, showToast: Boolean = false) {
        viewModelScope.launch {
            session.toggleStar(cardId)
            dirty = true
            progressVersion++
            refreshFlags()
            if (showToast) toast(if (session.progress[cardId]?.starred == true) "已收藏" else "已取消收藏")
        }
    }

    fun toggleFlagById(cardId: String, showToast: Boolean = false) {
        viewModelScope.launch {
            session.toggleFlag(cardId)
            dirty = true
            progressVersion++
            refreshFlags()
            if (showToast) toast(if (session.progress[cardId]?.flagged == true) "已标记，下次出卡时会修正" else "已取消标记")
        }
    }

    override fun refresh() { viewModelScope.launch { session.start(); show() } }

    override fun startPractice() { session.startPractice(); show() }

    suspend fun export(uri: Uri) {
        val text = session.exportJson()
        withContext(Dispatchers.IO) {
            getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
        }
        toast("进度已导出")
    }

    suspend fun import(uri: Uri): Boolean = try {
        val text = withContext(Dispatchers.IO) {
            getApplication<Application>().contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
        }
        session.importJson(text); dirty = true; show(); toast("进度已导入"); true
    } catch (e: Exception) {
        toast("导入失败：文件格式不对"); false
    }

    fun saveSyncConfig(config: GitHubSyncConfig) {
        syncPrefs.save(config)
        syncConfig = syncPrefs.load()
        syncMessage = null
    }

    suspend fun syncWithGitHub(quiet: Boolean = false) {
        val cfg = syncConfig
        if (syncing || !cfg.isConfigured) return
        syncing = true
        if (!quiet) syncMessage = null
        try {
            val localJson = session.exportJson()
            val res = withContext(Dispatchers.IO) {
                gitHubSync.sync(cfg, localJson) { l, r -> session.mergeBackupJson(l, r) }
            }
            when (res) {
                is SyncResult.Ok -> {
                    val out = res.value
                    if (out.localChanged) {
                        session.importJson(out.mergedJson)
                        show()
                    }
                    dirty = false
                    val now = System.currentTimeMillis()
                    syncPrefs.setLastSyncAt(now)
                    lastSyncAt = now
                    val msg = when {
                        out.localChanged && out.remoteChanged -> "已双向合并同步"
                        out.localChanged -> "已从云端合并最新进度"
                        out.remoteChanged -> "已同步最新进度到 GitHub"
                        else -> "本地和云端已是最新"
                    }
                    syncMessage = if (quiet) null else msg
                    if (!quiet) toast(msg)
                }
                is SyncResult.Err -> {
                    syncMessage = if (quiet) "上次自动同步失败：${res.message}" else "同步失败：${res.message}"
                }
            }
        } finally {
            syncing = false
        }
    }

    suspend fun downloadFromGitHub(): Boolean {
        val cfg = syncConfig
        if (syncing || !cfg.isConfigured) return false
        syncing = true
        syncMessage = null
        return try {
            when (val res = withContext(Dispatchers.IO) { gitHubSync.download(cfg) }) {
                is SyncResult.Ok -> try {
                    session.importJson(res.value)
                    dirty = false
                    val now = System.currentTimeMillis()
                    syncPrefs.setLastSyncAt(now)
                    lastSyncAt = now
                    syncMessage = "已用云端进度覆盖本地"
                    show()
                    toast("已用云端进度覆盖本地")
                    true
                } catch (_: Exception) {
                    syncMessage = "拉取失败：云端文件格式不对"
                    false
                }
                is SyncResult.Err -> {
                    syncMessage = "拉取失败：${res.message}"
                    false
                }
            }
        } finally {
            syncing = false
        }
    }

    fun autoUploadIfNeeded() {
        if (dirty && syncConfig.isConfigured && syncConfig.autoUpload && !syncing) {
            viewModelScope.launch { syncWithGitHub(quiet = true) }
        }
    }

    private fun show() {
        currentState = null
        progressVersion++
        val c = session.current
        val p = c?.let { session.progress[it.id] }
        ui = FeedUi(
            loading = false, card = c, canGoBack = session.history.isNotEmpty(),
            starred = p?.starred == true, flagged = p?.flagged == true,
            nextDue = if (c == null) session.nextDueText() else null, practice = session.currentIsPractice, toast = ui.toast,
        )
    }

    private fun showPeek(i: Int) {
        val e = session.history[i]
        val p = session.progress[e.card.id]
        ui = FeedUi(
            loading = false, card = e.card, peek = i, peekOutcome = e.outcome,
            peekNext = e.after?.let { Session.until(it.due, java.time.Instant.ofEpochMilli(e.reviewedAt)) },
            flipped = true, picked = (e.outcome as? Outcome.Answered)?.picked,
            grade = (e.outcome as? Outcome.Rated)?.grade ?: Grade.GOOD,
            canGoBack = i > 0, starred = p?.starred == true, flagged = p?.flagged == true, toast = ui.toast,
        )
    }

    private fun refreshFlags() {
        val p = ui.card?.let { session.progress[it.id] }
        ui = ui.copy(starred = p?.starred == true, flagged = p?.flagged == true)
    }

    private fun toast(text: String) { ui = ui.copy(toast = Toast(text, ++toastId)) }
}
