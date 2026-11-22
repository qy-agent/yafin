package dev.yafin.ui

import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.yafin.data.HeroPosterMode
import dev.yafin.data.PlayerPreferences
import dev.yafin.data.Session

@Composable
fun SettingsScreen(session: Session, preferences: PlayerPreferences, update: ((PlayerPreferences) -> PlayerPreferences) -> Unit, onDisconnect: () -> Unit, onOpenStrm: () -> Unit) {
    val context = LocalContext.current
    val pipSupported = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }
    LazyColumn(contentPadding = PaddingValues(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        item { ScreenHeader("设置", "按你的习惯观看") }
        item {
            SettingsSection("当前媒体库") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Icon(Icons.Rounded.Storage, null, Modifier.size(28.dp), tint = Accent)
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(session.serverName, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                        Text(session.userName, color = Muted, fontSize = 13.sp)
                    }
                }
                Text(session.serverUrl.trimEnd('/'), color = Muted, fontSize = 12.sp)
                TextButton(onClick = onDisconnect) { Text("退出登录") }
            }
        }
        item {
            SettingsSection("界面外观") {
                val isDark = IsDarkTheme
                Text("主题模式", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        item {
                            FilterChip(
                                selected = ThemeMode.fromId(preferences.themeMode) == mode,
                                onClick = { update { it.copy(themeMode = mode.id) } },
                                label = { Text(mode.label, fontSize = 12.sp) },
                            )
                        }
                    }
                }
                Text("主题颜色", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeColor.entries.forEach { color ->
                        item {
                            FilterChip(
                                selected = ThemeColor.fromId(preferences.themeColor) == color,
                                onClick = { update { it.copy(themeColor = color.id) } },
                                leadingIcon = {
                                    Box(
                                        Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(color.swatch(isDark)),
                                    )
                                },
                                label = { Text(color.label, fontSize = 12.sp) },
                            )
                        }
                    }
                }
                Text("首页推荐海报", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HeroPosterMode.entries.forEach { mode ->
                        item {
                            FilterChip(
                                selected = HeroPosterMode.fromId(preferences.heroPosterMode) == mode,
                                onClick = { update { it.copy(heroPosterMode = mode.id) } },
                                label = { Text(mode.label, fontSize = 12.sp) },
                            )
                        }
                    }
                }
                Text(
                    "首页顶部轮流展示 3 部推荐影片，可切换为最新添加或随机选取。",
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = Muted,
                )
            }
        }
        item {
            SettingsSection("播放偏好") {
                PreferenceSwitch("优先直连", "直接播放原片；格式不兼容时尝试服务器转码", !preferences.forceTranscode) { checked -> update { it.copy(forceTranscode = !checked) } }
                Text("服务器转码码率上限", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(20, 40, 80).forEach { value -> item {
                        FilterChip(preferences.maxBitrate == value * 1_000_000, { update { it.copy(maxBitrate = value * 1_000_000) } }, label = { Text("$value Mbps", fontSize = 12.sp) })
                    } }
                }
                Text("默认字幕", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("auto" to "自动", "zh" to "中文优先", "en" to "英语优先", "off" to "关闭").forEach { (value, label) -> item {
                        FilterChip(preferences.subtitleLanguage == value, { update { it.copy(subtitleLanguage = value) } }, label = { Text(label, fontSize = 12.sp) })
                    } }
                }
                Text("HDR 色彩模式", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                val toneMapSupported = android.os.Build.VERSION.SDK_INT >= 31
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    dev.yafin.player.HdrMode.entries.forEach { mode ->
                        val enabled = mode != dev.yafin.player.HdrMode.SDR_TONE_MAP || toneMapSupported
                        item {
                            FilterChip(
                                selected = dev.yafin.player.HdrMode.fromId(preferences.hdrMode) == mode,
                                onClick = { update { it.copy(hdrMode = mode.id) } },
                                enabled = enabled,
                                label = { Text(mode.label, fontSize = 12.sp) },
                            )
                        }
                    }
                }
                Text(
                    dev.yafin.player.HdrMode.fromId(preferences.hdrMode).summary,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = Muted,
                )
                if (pipSupported) PreferenceSwitch("离开时小窗播放", "播放中返回桌面，继续以小窗观看", preferences.autoPip) { checked -> update { it.copy(autoPip = checked) } }
            }
        }
        item {
            SettingsSection("STRM 播放") {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onOpenStrm).padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Icon(Icons.Rounded.FolderOpen, null, Modifier.size(25.dp), tint = Accent)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("打开 STRM 文件", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text("播放文件里的视频直链", fontSize = 12.sp, color = Muted)
                    }
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(18.dp), tint = Muted)
                }
                Text("Jellyfin 媒体库中的 STRM 影片可在详情页直接播放。", fontSize = 12.sp, lineHeight = 20.sp, color = Muted)
            }
        }
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Brand()
                Text("0.1.5 · 为你的 Jellyfin 媒体库而做", fontSize = 12.sp, color = Muted)
            }
        }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) { content() }
    }
}

@Composable
private fun PreferenceSwitch(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(description, fontSize = 12.sp, lineHeight = 18.sp, color = Muted)
        }
        Switch(checked, onChange)
    }
}
