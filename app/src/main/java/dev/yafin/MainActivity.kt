package dev.yafin

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dev.yafin.data.ApiException
import dev.yafin.player.PlayerActivity
import dev.yafin.player.StrmParser
import dev.yafin.ui.AppRoot
import dev.yafin.ui.AppViewModel
import dev.yafin.ui.ThemeColor
import dev.yafin.ui.ThemeMode
import dev.yafin.ui.YafinTheme
import dev.yafin.ui.userMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val graph get() = (application as YafinApplication).graph
    private val appViewModel by viewModels<AppViewModel> { AppViewModel.factory(graph) }
    private var returningFromPlayback = false
    private val openStrm = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) readStrm(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        setContent {
            val ready by appViewModel.sessionReady.collectAsStateWithLifecycle()
            if (!ready) return@setContent
            val preferences by appViewModel.preferences.collectAsStateWithLifecycle()
            YafinTheme(
                themeMode = ThemeMode.fromId(preferences.themeMode),
                themeColor = ThemeColor.fromId(preferences.themeColor),
            ) {
                AppRoot(appViewModel,
                    onPlay = { item, resume ->
                        returningFromPlayback = true
                        PlayerActivity.play(this, item, resume)
                    },
                    onOpenStrm = { openStrm.launch(arrayOf("*/*")) },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        appViewModel.refreshOnReturn(returningFromPlayback)
        returningFromPlayback = false
    }

    private fun readStrm(uri: Uri) {
        val resolver = applicationContext.contentResolver
        lifecycleScope.launch {
            try {
                val (title, content) = withContext(Dispatchers.IO) {
                    val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    } ?: "视频.strm"
                    if (!name.endsWith(".strm", ignoreCase = true)) throw ApiException("请选择 .strm 文件")
                    val text = resolver.openInputStream(uri)?.use { input ->
                        val buffer = ByteArray(StrmParser.MAX_BYTES + 1)
                        var size = 0
                        while (size < buffer.size) {
                            val read = input.read(buffer, size, buffer.size - size)
                            if (read < 0) break
                            size += read
                        }
                        if (size > StrmParser.MAX_BYTES) throw ApiException("STRM 文件过大，请选择只包含视频地址的文件")
                        String(buffer, 0, size, Charsets.UTF_8)
                    }
                        ?: throw ApiException("无法读取 STRM 文件")
                    StrmParser.parse(text)
                    name.dropLast(5).ifBlank { "STRM 视频" } to text
                }
                returningFromPlayback = true
                PlayerActivity.playStrm(this@MainActivity, title, content)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                appViewModel.notify(userMessage(error))
            }
        }
    }
}
