package io.github.umysy.cards.ui

import androidx.compose.foundation.background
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 设置页要显示的数据。 */
data class SettingsUi(
    val reviewed: Int,
    val starred: Int,
    /** 标记有问题的卡：id 和一句预览，方便告诉出卡的人改哪张。 */
    val flagged: List<Pair<String, String>>,
    val version: String,
)

@Composable
fun SettingsScreen(ui: SettingsUi, onBack: () -> Unit, onExport: () -> Unit, onImport: () -> Unit) {
    val pal = LocalPalette.current
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(pal.paper).safeDrawingPadding()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回", tint = pal.ink) }
            Text("设置", color = pal.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Section("进度")
            Text("复习过 ${ui.reviewed} 张 · 收藏 ${ui.starred} 张 · 标记有问题 ${ui.flagged.size} 张", color = pal.ink, fontSize = 15.sp)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onExport, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("导出进度", color = pal.ink) }
                OutlinedButton(onClick = { confirm = true }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("导入进度", color = pal.ink) }
            }
            Text("换手机或重装前先导出，进度文件里也带着收藏和标记。", color = pal.soft, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))

            Section("标记有问题的卡")
            if (ui.flagged.isEmpty()) Text("还没有。刷卡时长按卡片，选「🚩 这张有问题」。", color = pal.soft, fontSize = 14.sp)
            ui.flagged.forEach { (id, preview) ->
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
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("导入进度？") },
            text = { Text("导入会覆盖手机上现在的全部进度、收藏和标记。") },
            confirmButton = { TextButton(onClick = { confirm = false; onImport() }) { Text("选择文件导入") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun Section(title: String) {
    val pal = LocalPalette.current
    Text(title, color = pal.soft, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 22.dp, bottom = 8.dp))
}
