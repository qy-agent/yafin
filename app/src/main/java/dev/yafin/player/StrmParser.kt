package dev.yafin.player

import dev.yafin.data.ApiException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class StrmSource(val url: HttpUrl, val headers: Map<String, String> = emptyMap())

/** STRM is a text pointer, never a local video path or a script to execute. */
object StrmParser {
    const val MAX_BYTES = 65_536
    private val headerName = Regex("^[!#$%&'*+.^_`|~0-9A-Za-z-]+$")
    private val excludedHeaders = setOf("host", "content-length", "connection", "transfer-encoding", "range")

    fun parse(content: String, requiredHeaders: Map<String, String> = emptyMap()): StrmSource {
        if (content.toByteArray(StandardCharsets.UTF_8).size > MAX_BYTES) throw ApiException("STRM 文件过大，请选择只包含视频地址的文件")
        val lines = content.removePrefix("\uFEFF").lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
        val link = lines.firstOrNull { !it.startsWith('#') } ?: throw ApiException("STRM 文件中没有视频地址")
        val url = link.substringBefore('|').trim().toHttpUrlOrNull()
            ?: throw ApiException("STRM 需要包含 HTTP/HTTPS 视频地址；服务器本地路径请通过 Jellyfin 播放")
        val headers = linkedMapOf<String, String>()
        lines.filter { it.startsWith("#EXTVLCOPT:", ignoreCase = true) }.forEach { line ->
            val option = line.substringAfter(':')
            when (option.substringBefore('=').lowercase()) {
                "http-user-agent" -> addHeader(headers, "User-Agent", option.substringAfter('=', ""))
                "http-referrer" -> addHeader(headers, "Referer", option.substringAfter('=', ""))
            }
        }
        if ('|' in link) {
            link.substringAfter('|').split('&').filter(String::isNotBlank).forEach { pair ->
                if ('=' !in pair) throw ApiException("STRM 请求头格式不正确，应为名称=值")
                try {
                    val name = URLDecoder.decode(pair.substringBefore('='), "UTF-8")
                    val value = URLDecoder.decode(pair.substringAfter('='), "UTF-8")
                    addHeader(headers, name, value)
                } catch (e: IllegalArgumentException) {
                    throw ApiException("STRM 请求头编码不正确")
                }
            }
        }
        requiredHeaders.forEach { (name, value) -> addHeader(headers, name, value) }
        return StrmSource(url, headers)
    }

    private fun addHeader(headers: MutableMap<String, String>, name: String, value: String) {
        if (!headerName.matches(name) || value.any { it < ' ' && it != '\t' || it == '\u007f' }) {
            throw ApiException("STRM 包含无效的 HTTP 请求头")
        }
        if (name.lowercase() in excludedHeaders) return
        headers.keys.firstOrNull { it.equals(name, ignoreCase = true) }?.let { headers.remove(it) }
        headers[name] = value.trim()
    }
}
