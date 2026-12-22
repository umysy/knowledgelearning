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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.umysy.cards.core.ConceptCard
import io.github.umysy.cards.core.ChoiceCard
import io.github.umysy.cards.core.AbCard
import io.github.umysy.cards.core.EggCard
import io.github.umysy.cards.core.Retention
import io.github.umysy.cards.ui.CardsTheme
import io.github.umysy.cards.ui.FeedScreen
import io.github.umysy.cards.ui.FeedViewModel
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
                var settings by rememberSaveable { mutableStateOf(false) }
                val scope = rememberCoroutineScope()
                val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
                    if (uri != null) scope.launch { vm.export(uri) }
                }
                val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) scope.launch { if (vm.import(uri)) settings = false }
                }
                if (settings) {
                    BackHandler { settings = false }
                    val p = vm.progress
                    val retention by produceState<Retention?>(null) { value = vm.retention() }
                    val leeches by produceState(emptyMap<String, Int>()) { value = vm.leeches() }
                    SettingsScreen(
                        SettingsUi(
                            reviewed = p.values.count { it.fsrs != null },
                            starred = p.values.count { it.starred },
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
                        onBack = { settings = false },
                        onExport = { exporter.launch("知识卡进度-${LocalDate.now()}.json") },
                        onImport = { importer.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                        onSaveSyncConfig = { vm.saveSyncConfig(it) },
                        onSyncUpload = { scope.launch { vm.syncWithGitHub() } },
                        onSyncDownload = { scope.launch { if (vm.downloadFromGitHub()) settings = false } },
                    )
                } else {
                    FeedScreen(vm.ui, vm, onOpenSettings = { settings = true })
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        vm.autoUploadIfNeeded()
    }

    private fun preview(c: io.github.umysy.cards.core.KCard) = when (c) {
        is ConceptCard -> c.title
        is ChoiceCard -> c.front.lineSequence().first()
        is AbCard -> c.front
        is EggCard -> c.title
    }.take(30)
}

object BuildConfigVersion {
    fun name(a: ComponentActivity): String =
        a.packageManager.getPackageInfo(a.packageName, 0).versionName ?: "?"
}
