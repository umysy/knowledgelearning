package io.github.umysy.cards.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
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
    onOpenStarred: () -> Unit = {},
    onOpenCard: (String) -> Unit = {},
) {
    val pal = LocalPalette.current
    var confirmImport by remember { mutableStateOf(false) }
    var confirmDownload by remember { mutableStateOf(false) }
    var showSyncConfig by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(pal.paper).safeDrawingPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 6.dp, top = 4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = pal.ink) }
            Text(
                "设置", color = pal.ink, fontFamily = Serif, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 4.dp).semantics { heading() },
            )
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 28.dp)) {
            Group("学习进度") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat("复习过", ui.reviewed, Modifier.weight(1f))
                    Stat("收藏 ›", ui.starred, Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "查看收藏", role = Role.Button, onClick = onOpenStarred).heightIn(min = 48.dp))
                    Stat("要修正", ui.flagged.size + ui.leeches.size, Modifier.weight(1f))
                }
                Rule()
                RetentionBlock(ui.retention)
            }

            Group("GitHub 云端同步") {
                if (ui.sync.config.isConfigured) {
                    Text(formatSyncTime(ui.sync.lastSyncAt), color = pal.ink, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Note("${ui.sync.config.repo} · ${ui.sync.config.path}")
                    if (ui.sync.config.autoUpload) Note("退到后台时自动合并同步")
                    ui.sync.statusMessage?.let { msg ->
                        Text(
                            msg, color = if ("失败" in msg) pal.bad else pal.good, fontSize = 14.sp, lineHeight = 21.sp,
                            modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    ButtonRow {
                        PaperButton(if (ui.sync.syncing) "同步中…" else "立即同步", onSyncUpload, Modifier.weight(1f), primary = true, enabled = !ui.sync.syncing)
                        PaperButton("以云端覆盖", { confirmDownload = true }, Modifier.weight(1f), enabled = !ui.sync.syncing)
                    }
                    TextButton(
                        onClick = { showSyncConfig = true }, enabled = !ui.sync.syncing,
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 48.dp),
                    ) { Text("修改同步配置", color = pal.soft, fontSize = 14.sp) }
                } else {
                    Body("填一次私有仓库的 GitHub 令牌，就能自动双向合并同步进度，不会误覆盖旧记录。")
                    ButtonRow { PaperButton("配置 GitHub 同步", { showSyncConfig = true }, Modifier.weight(1f), primary = true) }
                }
            }

            Group("本地备份") {
                Body("换手机或重装前先导出，进度文件里也带着收藏和标记。")
                ButtonRow {
                    PaperButton("导出进度", onExport, Modifier.weight(1f))
                    PaperButton("导入进度", { confirmImport = true }, Modifier.weight(1f))
                }
            }

            Group("要修正的卡") {
                val fixes = ui.flagged + ui.leeches
                if (fixes.isEmpty()) {
                    Body("还没有。刷卡时长按卡片，选「🚩 这张有问题」；隔天复习忘了 ${Leeches.THRESHOLD} 次的卡也会自动列在这里。")
                }
                fixes.forEachIndexed { i, (id, preview) ->
                    if (i > 0) Rule(4.dp)
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                            .clickable(onClickLabel = "查看这张卡", role = Role.Button) { onOpenCard(id) }
                            .heightIn(min = 48.dp).padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(preview, color = pal.ink, fontSize = 15.sp, lineHeight = 23.sp)
                            Text(id, color = pal.soft, fontSize = 12.sp)
                        }
                        // 只给眼睛看，读屏已经会念「按钮」
                        Text("›", color = pal.soft, fontSize = 18.sp, modifier = Modifier.padding(start = 12.dp).clearAndSetSemantics {})
                    }
                }
            }

            Group("关于") {
                Body("版本 ${ui.version}\n代码以 MIT 协议开源，卡片内容以 CC BY-SA 4.0 协议发布。\n复习排期用 FSRS 算法（java-fsrs）。")
            }
        }
    }

    if (confirmImport) {
        AlertDialog(
            onDismissRequest = { confirmImport = false },
            title = { Text("导入进度？") },
            text = { Text("导入会覆盖手机上现在的全部进度、收藏和标记。") },
            confirmButton = { TextButton(onClick = { confirmImport = false; onImport() }) { Text("选择文件导入", color = pal.bad) } },
            dismissButton = { TextButton(onClick = { confirmImport = false }) { Text("取消") } },
        )
    }

    if (confirmDownload) {
        AlertDialog(
            onDismissRequest = { confirmDownload = false },
            title = { Text("用云端进度覆盖手机？") },
            text = { Text("会丢弃手机上未合并的改动，完全以 GitHub 为准。平常直接点「立即同步」会自动双向合并。") },
            confirmButton = { TextButton(onClick = { confirmDownload = false; onSyncDownload() }) { Text("确认覆盖", color = pal.bad) } },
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
                        .toggleable(autoUpload, role = Role.Checkbox) { autoUpload = it },
                ) {
                    // 整行都能点，勾选框只负责显示
                    Checkbox(checked = autoUpload, onCheckedChange = null)
                    Text("刷完退到后台时自动合并同步", fontSize = 14.sp, modifier = Modifier.padding(start = 12.dp))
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

/** 一组设置：组名在外，内容在一张纸片上。 */
@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    val pal = LocalPalette.current
    Text(
        title, color = pal.soft, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp,
        modifier = Modifier.padding(start = 4.dp, top = 22.dp, bottom = 8.dp).semantics { heading() },
    )
    Column(
        Modifier.fillMaxWidth().background(pal.card, RoundedCornerShape(16.dp)).border(1.dp, pal.line, RoundedCornerShape(16.dp)).padding(16.dp),
        content = content,
    )
}

@Composable
private fun Rule(gap: Dp = 16.dp) =
    Box(Modifier.padding(vertical = gap).fillMaxWidth().height(1.dp).background(LocalPalette.current.line))

@Composable
private fun Body(text: String) = Text(text, color = LocalPalette.current.soft, fontSize = 14.sp, lineHeight = 23.sp)

@Composable
private fun Note(text: String) =
    Text(text, color = LocalPalette.current.soft, fontSize = 13.sp, lineHeight = 20.sp, modifier = Modifier.padding(top = 4.dp))

@Composable
private fun Stat(label: String, value: Int, modifier: Modifier) {
    val pal = LocalPalette.current
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text("$value", color = pal.ink, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp)
        Text(label, color = pal.soft, fontSize = 13.sp)
    }
}

/** 30 天保持率。次数够了才画百分比和进度条，免得几次复习就下结论。 */
@Composable
private fun RetentionBlock(r: Retention?) {
    val pal = LocalPalette.current
    Text("30 天保持率", color = pal.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    val rate = r?.takeIf { it.reviews >= RETENTION_MIN_REVIEWS }?.rate?.toFloat()
    if (rate != null) {
        val target = DESIRED_RETENTION.toFloat()
        Text("${Math.round(rate * 100)}%", color = pal.ink, fontFamily = Serif, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 44.sp)
        // 竖线是目标；下面的文字已经说了数字，读屏不用再念图
        Box(
            Modifier.padding(top = 4.dp).fillMaxWidth().height(14.dp).drawBehind {
                val h = 6.dp.toPx()
                val top = (size.height - h) / 2
                val r6 = CornerRadius(h / 2)
                drawRoundRect(pal.line, Offset(0f, top), Size(size.width, h), r6)
                drawRoundRect(pal.good, Offset(0f, top), Size(size.width * rate.coerceIn(0f, 1f), h), r6)
                drawRect(pal.ink, Offset(size.width * target - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
            },
        )
    }
    Text(retentionText(r), color = pal.ink, fontSize = 14.sp, lineHeight = 23.sp, modifier = Modifier.padding(top = 8.dp))
    if (rate != null) Note("记住的比例明显低于目标，说明卡太难或者太久没刷；明显高于目标，说明复习排得偏勤。")
}

@Composable
private fun ButtonRow(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.padding(top = 14.dp).height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp), content = content)

/** 每组最多一个实心按钮，标出最常用的那个；会覆盖进度的操作都用描边。 */
@Composable
private fun PaperButton(text: String, onClick: () -> Unit, modifier: Modifier, primary: Boolean = false, enabled: Boolean = true) {
    val pal = LocalPalette.current
    OutlinedButton(
        onClick = onClick, enabled = enabled, shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (primary && enabled) pal.ink else pal.line),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (primary) pal.ink else Color.Transparent, contentColor = if (primary) pal.paper else pal.ink,
            disabledContentColor = pal.soft,
        ),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
        modifier = modifier.fillMaxHeight().heightIn(min = 48.dp),
    ) { Text(text, fontSize = 15.sp, textAlign = TextAlign.Center) }
}
