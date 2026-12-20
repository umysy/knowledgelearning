package io.github.umysy.cards.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.umysy.cards.core.DESIRED_RETENTION
import io.github.umysy.cards.core.Leeches
import io.github.umysy.cards.core.Retention
import io.github.umysy.cards.data.GitHubSyncConfig
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** GitHub 同步区块的展示状态。 */
data class SyncUi(
    val config: GitHubSyncConfig = GitHubSyncConfig(),
    val lastSyncAt: Long? = null,
    val syncing: Boolean = false,
    val statusMessage: String? = null,
)

/** 设置页要显示的数据。 */
data class SettingsUi(
    val reviewed: Int,
    val starred: Int,
    /** 标记有问题的卡：id 和一句预览，方便告诉出卡的人改哪张。 */
    val flagged: List<Pair<String, String>>,
    val version: String,
    /** 最近 30 天的实际保持率；还没算出来时为 null。 */
    val retention: Retention? = null,
    /** 顽固卡：id 和一句预览（预览里带忘了几次）。 */
    val leeches: List<Pair<String, String>> = emptyList(),
    val sync: SyncUi = SyncUi(),
)

/** 实际保持率至少要这么多次隔天的复习才有参考价值。 */
const val RETENTION_MIN_REVIEWS = 20

fun retentionText(r: Retention?): String = when {
    r == null -> "计算中…"
    r.reviews < RETENTION_MIN_REVIEWS ->
        "最近 30 天隔天以上的复习有 ${r.reviews} 次，满 $RETENTION_MIN_REVIEWS 次再看保持率才有参考价值。"
    else -> "最近 30 天隔天以上的复习 ${r.reviews} 次，记住了 ${Math.round(r.rate!! * 100)}%（目标 ${Math.round(DESIRED_RETENTION * 100)}%）。"
}

private val SYNC_TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm")

fun formatSyncTime(at: Long?, now: Long = System.currentTimeMillis()): String {
    if (at == null) return "还没同步过"
    val diffMin = (now - at) / 60_000L
    return when {
        diffMin < 1 -> "上次同步：刚刚"
        diffMin < 60 -> "上次同步：$diffMin 分钟前"
        else -> "上次同步：${Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(SYNC_TIME_FMT)}"
    }
}

@Composable
fun SettingsScreen(
    ui: SettingsUi,
    onBack: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onSaveSyncConfig: (GitHubSyncConfig) -> Unit = {},
    onSyncUpload: () -> Unit = {},
    onSyncDownload: () -> Unit = {},
) {
    val pal = LocalPalette.current
    var confirmImport by remember { mutableStateOf(false) }
    var confirmDownload by remember { mutableStateOf(false) }
    var showSyncConfig by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(pal.paper).safeDrawingPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = pal.ink) }
            Text("设置", color = pal.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Section("进度")
            Text("复习过 ${ui.reviewed} 张 · 收藏 ${ui.starred} 张 · 要修正 ${ui.flagged.size + ui.leeches.size} 张", color = pal.ink, fontSize = 15.sp)
            Text(retentionText(ui.retention), color = pal.ink, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
            Text("记住的比例明显低于目标，说明卡太难或者太久没刷；明显高于目标，说明复习排得偏勤。", color = pal.soft, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onExport, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("导出进度", color = pal.ink) }
                OutlinedButton(onClick = { confirmImport = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("导入进度", color = pal.ink) }
            }
            Text("换手机或重装前先导出，进度文件里也带着收藏和标记。", color = pal.soft, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))

            Section("云端同步（GitHub）")
            if (ui.sync.config.isConfigured) {
                Text("${ui.sync.config.repo} · ${ui.sync.config.path}", color = pal.ink, fontSize = 14.sp)
                Text(
                    buildString {
                        append(formatSyncTime(ui.sync.lastSyncAt))
                        if (ui.sync.config.autoUpload) append(" · 退到后台自动上传")
                    },
                    color = pal.soft,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 4.dp),
                )
                ui.sync.statusMessage?.let { msg ->
                    Text(msg, color = pal.ink, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onSyncUpload,
                        enabled = !ui.sync.syncing,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text(if (ui.sync.syncing) "同步中…" else "上传到 GitHub", color = pal.ink) }
                    OutlinedButton(
                        onClick = { confirmDownload = true },
                        enabled = !ui.sync.syncing,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) { Text("从 GitHub 拉取", color = pal.ink) }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { showSyncConfig = true },
                    enabled = !ui.sync.syncing,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("修改同步配置", color = pal.ink) }
            } else {
                Text("填一次私有仓库的 GitHub 令牌，就能一键把进度同步到仓库里，不用每次手动导出。", color = pal.soft, fontSize = 13.sp)
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { showSyncConfig = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("配置 GitHub 同步", color = pal.ink) }
            }

            Section("要修正的卡")
            if (ui.flagged.isEmpty() && ui.leeches.isEmpty()) {
                Text("还没有。刷卡时长按卡片，选「🚩 这张有问题」；隔天复习忘了 ${Leeches.THRESHOLD} 次的卡也会自动列在这里。", color = pal.soft, fontSize = 14.sp)
            }
            (ui.flagged + ui.leeches).forEach { (id, preview) ->
                Column(Modifier.padding(vertical = 6.dp)) {
                    Text(preview, color = pal.ink, fontSize = 15.sp)
                    Text(id, color = pal.soft, fontSize = 12.sp)
                }
            }

            Section("关于")
            Text("版本 ${ui.version}\n代码以 MIT 协议开源，卡片内容以 CC BY-SA 4.0 协议发布。\n复习排期用 FSRS 算法（java-fsrs）。", color = pal.soft, fontSize = 13.sp, lineHeight = 21.sp)
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmImport) {
        AlertDialog(
            onDismissRequest = { confirmImport = false },
            title = { Text("导入进度？") },
            text = { Text("导入会覆盖手机上现在的全部进度、收藏和标记。") },
            confirmButton = { TextButton(onClick = { confirmImport = false; onImport() }) { Text("选择文件导入") } },
            dismissButton = { TextButton(onClick = { confirmImport = false }) { Text("取消") } },
        )
    }

    if (confirmDownload) {
        AlertDialog(
            onDismissRequest = { confirmDownload = false },
            title = { Text("从 GitHub 拉取进度？") },
            text = { Text("拉取会覆盖手机上现在的全部进度、收藏和标记。") },
            confirmButton = { TextButton(onClick = { confirmDownload = false; onSyncDownload() }) { Text("确认拉取") } },
            dismissButton = { TextButton(onClick = { confirmDownload = false }) { Text("取消") } },
        )
    }

    if (showSyncConfig) {
        SyncConfigDialog(
            initial = ui.sync.config,
            onDismiss = { showSyncConfig = false },
            onSave = { cfg -> showSyncConfig = false; onSaveSyncConfig(cfg) },
        )
    }
}

@Composable
private fun SyncConfigDialog(
    initial: GitHubSyncConfig,
    onDismiss: () -> Unit,
    onSave: (GitHubSyncConfig) -> Unit,
) {
    var repo by remember(initial) { mutableStateOf(initial.repo) }
    var path by remember(initial) { mutableStateOf(initial.path) }
    var token by remember(initial) { mutableStateOf(initial.token) }
    var showToken by remember { mutableStateOf(false) }
    var autoUpload by remember(initial) { mutableStateOf(initial.autoUpload) }
    val cleanLen = io.github.umysy.cards.data.sanitizeToken(token).length

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("GitHub 同步配置") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = repo,
                    onValueChange = { repo = it },
                    label = { Text("私有仓库（用户名/仓库名）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = path,
                    onValueChange = { path = it },
                    label = { Text("文件路径") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text("GitHub 令牌（留空可关闭同步）") },
                    singleLine = true,
                    visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        TextButton(onClick = { showToken = !showToken }) {
                            Text(if (showToken) "隐藏" else "显示")
                        }
                    },
                    supportingText = {
                        Text(
                            if (cleanLen == 0) "通常是 github_pat_ 开头（约 93 位）"
                            else "当前已填 $cleanLen 位（保存时会自动去掉空格和换行）",
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("建议用 Fine-grained Token，只勾选这一个私有仓库的 Contents 读写权限。", fontSize = 12.sp)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable { autoUpload = !autoUpload },
                ) {
                    Checkbox(checked = autoUpload, onCheckedChange = { autoUpload = it })
                    Text("刷完退到后台时自动上传", fontSize = 14.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(GitHubSyncConfig(repo, path, token, autoUpload)) }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

@Composable
private fun Section(title: String) {
    val pal = LocalPalette.current
    Text(title, color = pal.soft, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 22.dp, bottom = 8.dp))
}
