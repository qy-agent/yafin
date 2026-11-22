package dev.xstrm

import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import dev.xstrm.data.ApiException
import dev.xstrm.player.PlayerActivity
import dev.xstrm.player.StrmParser
import dev.xstrm.ui.AppRoot
import dev.xstrm.ui.AppViewModel
import dev.xstrm.ui.ThemeMode
import dev.xstrm.ui.XStreamTheme
import dev.xstrm.ui.userMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private lateinit var appViewModel: AppViewModel
    private val openStrm = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) readStrm(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        val graph = (application as XStreamApplication).graph
        setContent {
            appViewModel = viewModel(factory = AppViewModel.factory(graph))
            val preferences by appViewModel.preferences.collectAsStateWithLifecycle()
            XStreamTheme(themeMode = ThemeMode.fromId(preferences.themeMode)) {
                AppRoot(appViewModel,
                    onPlay = { item, resume -> PlayerActivity.play(this, item, resume) },
                    onOpenStrm = { openStrm.launch(arrayOf("*/*")) },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::appViewModel.isInitialized && appViewModel.session.value != null) appViewModel.refreshOnReturn()
    }

    private fun readStrm(uri: Uri) {
        lifecycleScope.launch {
            try {
                val (title, content) = withContext(Dispatchers.IO) {
                    val name = contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    } ?: "视频.strm"
                    if (!name.endsWith(".strm", ignoreCase = true)) throw ApiException("请选择 .strm 文件")
                    val bytes = contentResolver.openInputStream(uri)?.use { input ->
                        val buffer = ByteArray(StrmParser.MAX_BYTES + 1)
                        var size = 0
                        while (size < buffer.size) {
                            val read = input.read(buffer, size, buffer.size - size)
                            if (read < 0) break
                            size += read
                        }
                        buffer.copyOf(size)
                    }
                        ?: throw ApiException("无法读取 STRM 文件")
                    if (bytes.size > StrmParser.MAX_BYTES) throw ApiException("STRM 文件过大，请选择只包含视频地址的文件")
                    val text = String(bytes, Charsets.UTF_8)
                    StrmParser.parse(text)
                    name.dropLast(5).ifBlank { "STRM 视频" } to text
                }
                PlayerActivity.playStrm(this@MainActivity, title, content)
            } catch (error: Exception) {
                if (error is kotlinx.coroutines.CancellationException) throw error
                appViewModel.notify(userMessage(error))
            }
        }
    }
}
