package io.github.umysy.cards

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import io.github.umysy.cards.core.ConceptCard
import io.github.umysy.cards.core.ChoiceCard
import io.github.umysy.cards.core.AbCard
import io.github.umysy.cards.core.EggCard
import io.github.umysy.cards.core.CardProgress
import io.github.umysy.cards.core.CardSearch
import io.github.umysy.cards.core.KCard
import io.github.umysy.cards.core.LibraryScope
import io.github.umysy.cards.core.Retention
import io.github.umysy.cards.core.Subject
import io.github.umysy.cards.ui.CardDetailScreen
import io.github.umysy.cards.ui.CardsTheme
import io.github.umysy.cards.ui.FeedScreen
import io.github.umysy.cards.ui.FeedViewModel
import io.github.umysy.cards.ui.LibraryScreen
import io.github.umysy.cards.ui.LibraryUi
import io.github.umysy.cards.ui.SettingsScreen
import io.github.umysy.cards.ui.SettingsUi
import io.github.umysy.cards.ui.SyncUi
import kotlinx.coroutines.launch
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    private val vm: FeedViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.auto(0, 0), SystemBarStyle.auto(0, 0))
        setContent {
            CardsTheme {
                // 页面栈：返回总是回到来的那一页，每页的滚动位置和筛选条件都留着
                val pages = rememberSaveable(saver = listSaver({ it.toList() }, { it.toMutableStateList() })) { mutableStateListOf(FEED) }
                val holder = rememberSaveableStateHolder()
                fun key(i: Int) = "$i:${pages[i]}"
                fun open(page: String) { if (pages.last() != page) pages += page }
                fun back() { if (pages.size > 1) { holder.removeState(key(pages.lastIndex)); pages.removeAt(pages.lastIndex) } }
                fun home() { while (pages.size > 1) back() }

                val scope = rememberCoroutineScope()
                val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
                    if (uri != null) scope.launch { vm.export(uri) }
                }
                val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) scope.launch { if (vm.import(uri)) home() }
                }
                // 放在页面外面：从卡片返回设置页时先用上次的结果，列表不会先变短、把滚动位置顶掉
                var retention by remember { mutableStateOf<Retention?>(null) }
                var leeches by remember { mutableStateOf(emptyMap<String, Int>()) }
                val p = remember(vm.progressVersion) { vm.progress }

                BackHandler(enabled = pages.size > 1) { back() }
                val page = pages.last()
                holder.SaveableStateProvider(key(pages.lastIndex)) {
                    when (page) {
                        FEED -> FeedScreen(vm.ui, vm, onOpenSettings = { open(SETTINGS) }, onOpenLibrary = { open(LIBRARY) })
                        SETTINGS -> {
                            LaunchedEffect(Unit) { retention = vm.retention(); leeches = vm.leeches() }
                            SettingsScreen(
                                SettingsUi(
                                    reviewed = p.values.count { it.fsrs != null },
                                    starred = vm.cards.count { p[it.id]?.starred == true },
                                    flagged = vm.cards.filter { p[it.id]?.flagged == true }.map { it.id to preview(it) },
                                    version = BuildConfigVersion.name(this),
                                    retention = retention,
                                    leeches = vm.cards.filter { it.id in leeches && p[it.id]?.flagged != true }
                                        .map { it.id to "总记不住（忘了 ${leeches[it.id]} 次）· ${preview(it)}" },
                                    sync = SyncUi(
                                        config = vm.syncConfig,
                                        lastSyncAt = vm.lastSyncAt,
                                        syncing = vm.syncing,
                                        statusMessage = vm.syncMessage,
                                    ),
                                ),
                                onBack = ::back,
                                onExport = { exporter.launch("知识卡进度-${LocalDate.now()}.json") },
                                onImport = { importer.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                                onSaveSyncConfig = { vm.saveSyncConfig(it) },
                                onSyncUpload = { scope.launch { vm.syncWithGitHub() } },
                                onSyncDownload = { scope.launch { if (vm.downloadFromGitHub()) home() } },
                                onOpenStarred = { open(STARRED) },
                                onOpenCard = { open(CARD + it) },
                            )
                        }
                        LIBRARY, STARRED -> Library(vm.cards, p, if (page == STARRED) LibraryScope.STARRED else LibraryScope.ALL, ::back) { open(CARD + it) }
                        else -> {
                            val id = page.removePrefix(CARD)
                            val card = vm.cards.firstOrNull { it.id == id }
                            // 应用更新后这张卡可能已经删了
                            if (card == null) LaunchedEffect(Unit) { back() }
                            else CardDetailScreen(
                                card, starred = p[id]?.starred == true, flagged = p[id]?.flagged == true,
                                onBack = ::back, onToggleStar = { vm.toggleStarById(id) }, onToggleFlag = { vm.toggleFlagById(id) },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        vm.autoUploadIfNeeded()
    }

    private fun preview(c: KCard) = when (c) {
        is ConceptCard -> c.title
        is ChoiceCard -> c.front.lineSequence().first()
        is AbCard -> c.front
        is EggCard -> c.title
    }.take(30)
}

private const val FEED = "feed"
private const val SETTINGS = "settings"
private const val LIBRARY = "library"
private const val STARRED = "library-starred"
private const val CARD = "card:"

/** 卡库列表的搜索词、范围、学科和滚动位置。 */
@Composable
private fun Library(cards: List<KCard>, progress: Map<String, CardProgress>, initialScope: LibraryScope, onBack: () -> Unit, onOpenCard: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var scope by rememberSaveable { mutableStateOf(initialScope) }
    var subject by rememberSaveable { mutableStateOf<Subject?>(null) }
    val list = rememberLazyListState()
    val ui = remember(cards, progress, query, scope, subject) {
        LibraryUi(
            items = CardSearch.filter(cards, progress, query, scope, subject),
            total = cards.size, starredTotal = cards.count { progress[it.id]?.starred == true },
            query = query, scope = scope, subject = subject,
        )
    }
    // 换了条件就从头看；不能用 LaunchedEffect，从卡片返回时它也会跑，把滚动位置冲掉
    fun top() = list.requestScrollToItem(0)
    LibraryScreen(
        ui, onBack,
        onQuery = { if (it != query) { query = it; top() } },
        onScope = { scope = it; top() },
        onSubject = { subject = it; top() },
        onClearFilters = { query = ""; subject = null; top() },
        onOpenCard = onOpenCard, listState = list,
    )
}

object BuildConfigVersion {
    fun name(a: ComponentActivity): String =
        a.packageManager.getPackageInfo(a.packageName, 0).versionName ?: "?"
}
