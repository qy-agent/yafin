package dev.yafin.ui

import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.yafin.data.HeroPosterMode
import dev.yafin.data.PlayerPreferences
import dev.yafin.data.Session
import dev.yafin.player.HdrMode

@Composable
fun SettingsScreen(session: Session, preferences: PlayerPreferences, update: ((PlayerPreferences) -> PlayerPreferences) -> Unit, onDisconnect: () -> Unit, onOpenStrm: () -> Unit) {
    val context = LocalContext.current
    val versionName = remember(context) {
        runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }
    val pipSupported = remember(context) { context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }
    val isDark = IsDarkTheme
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("设置")
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(top = 12.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
            item {
                SettingsSection("账户") {
                    Row(Modifier.padding(PagePadding), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.Storage, null, Modifier.size(24.dp), tint = Muted)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(session.serverName, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(session.userName, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton(onClick = onDisconnect, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                            Text("退出登录", fontSize = 12.sp)
                        }
                    }
                    Text(session.serverUrl.trimEnd('/'), Modifier.padding(start = PagePadding, end = PagePadding, bottom = 16.dp),
                        color = Muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            item {
                SettingsSection("外观") {
                    PreferenceChoice("主题模式", ThemeMode.fromId(preferences.themeMode).id,
                        ThemeMode.entries.map { SettingOption(it.id, it.label) }) { value -> update { it.copy(themeMode = value) } }
                    PreferenceDivider()
                    PreferenceChoice("主题颜色", ThemeColor.fromId(preferences.themeColor).id,
                        ThemeColor.entries.map { SettingOption(it.id, it.label, swatch = it.swatch(isDark)) }) { value -> update { it.copy(themeColor = value) } }
                    PreferenceDivider()
                    PreferenceChoice("首页推荐", HeroPosterMode.fromId(preferences.heroPosterMode).id,
                        HeroPosterMode.entries.map { SettingOption(it.id, it.label,
                            description = if (it == HeroPosterMode.LATEST) "轮播最近添加的 3 部影片" else "从媒体库随机选取 3 部影片") }) { value ->
                        update { it.copy(heroPosterMode = value) }
                    }
                }
            }
            item {
                SettingsSection("播放") {
                    PreferenceSwitch("优先直连", "格式不兼容时自动尝试服务器转码", !preferences.forceTranscode) { checked -> update { it.copy(forceTranscode = !checked) } }
                    PreferenceDivider()
                    PreferenceChoice("转码码率上限", preferences.maxBitrate.toString(), listOf(20, 40, 80).map {
                        SettingOption((it * 1_000_000).toString(), "$it Mbps")
                    }, fallbackLabel = "${preferences.maxBitrate / 1_000_000} Mbps") { value -> update { it.copy(maxBitrate = value.toInt()) } }
                    PreferenceDivider()
                    PreferenceChoice("默认字幕", preferences.subtitleLanguage, listOf(
                        SettingOption("auto", "自动"), SettingOption("zh", "中文优先"),
                        SettingOption("en", "英语优先"), SettingOption("off", "关闭"),
                    )) { value -> update { it.copy(subtitleLanguage = value) } }
                    PreferenceDivider()
                    PreferenceChoice("HDR 色彩", HdrMode.fromId(preferences.hdrMode).id,
                        HdrMode.entries.map { mode -> SettingOption(mode.id, mode.label, mode.summary,
                            enabled = mode != HdrMode.SDR_TONE_MAP || Build.VERSION.SDK_INT >= 31) }) { value -> update { it.copy(hdrMode = value) } }
                    if (pipSupported) {
                        PreferenceDivider()
                        PreferenceSwitch("离开时小窗播放", "返回桌面后继续观看", preferences.autoPip) { checked -> update { it.copy(autoPip = checked) } }
                    }
                }
            }
            item {
                SettingsSection("本地播放") {
                    Row(Modifier.fillMaxWidth().clickable(onClick = onOpenStrm).padding(PagePadding),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(Icons.Rounded.FolderOpen, null, Modifier.size(24.dp), tint = Muted)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("打开 STRM 文件", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                            Text("播放文件中的视频直链", fontSize = 12.sp, color = Muted)
                        }
                        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = Muted)
                    }
                }
            }
            item {
                Text(if (versionName.isBlank()) "Yafin" else "Yafin · $versionName", Modifier.fillMaxWidth().padding(horizontal = PagePadding), fontSize = 12.sp, color = Muted)
            }
        }
    }
}

private data class SettingOption(
    val value: String,
    val label: String,
    val description: String? = null,
    val swatch: Color? = null,
    val enabled: Boolean = true,
)

@Composable
private fun SettingsSection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(horizontal = PagePadding), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, Modifier.padding(start = 4.dp), color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel), content = content)
    }
}

@Composable
private fun PreferenceDivider() {
    HorizontalDivider(Modifier.padding(horizontal = PagePadding), thickness = 0.5.dp, color = Divider)
}

@Composable
private fun PreferenceChoice(
    title: String, value: String, options: List<SettingOption>, fallbackLabel: String = "自动", onSelect: (String) -> Unit,
) {
    var showOptions by rememberSaveable { mutableStateOf(false) }
    val selected = options.firstOrNull { it.value == value }
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button, onClick = { showOptions = true }).padding(horizontal = PagePadding, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Medium)
        selected?.swatch?.let { Box(Modifier.size(10.dp).clip(CircleShape).background(it)) }
        Text(selected?.label ?: fallbackLabel, Modifier.widthIn(max = 128.dp), fontSize = 13.sp, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, Modifier.size(18.dp), tint = Muted)
    }
    if (showOptions) AlertDialog(
        onDismissRequest = { showOptions = false },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).selectableGroup()) {
                options.forEach { option ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp)
                        .selectable(selected = value == option.value, enabled = option.enabled, role = Role.RadioButton, onClick = {
                            onSelect(option.value)
                            showOptions = false
                        }).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        RadioButton(selected = value == option.value, onClick = null, enabled = option.enabled)
                        option.swatch?.let { Box(Modifier.size(14.dp).clip(CircleShape).background(it)) }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(option.label, fontSize = 14.sp, color = if (option.enabled) MaterialTheme.colorScheme.onSurface else Muted)
                            option.description?.let { Text(it, color = Muted, style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { showOptions = false }) { Text("关闭") } },
    )
}

@Composable
private fun PreferenceSwitch(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Switch, onValueChange = onChange).padding(PagePadding),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(description, style = MaterialTheme.typography.bodySmall, color = Muted)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
