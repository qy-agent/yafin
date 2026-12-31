package dev.yafin.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.crossfade
import dev.yafin.R
import dev.yafin.data.JellyfinApi
import dev.yafin.data.LibraryItem
import dev.yafin.data.Session
import java.util.Locale

internal val PagePadding = 20.dp
internal val ArtworkScrim = Color(0xFF101216)

@Composable
fun Brand(modifier: Modifier = Modifier, large: Boolean = false) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.ic_launcher), null, Modifier.size(if (large) 44.dp else 30.dp))
        Spacer(Modifier.width(8.dp))
        Text("Yafin", fontSize = if (large) 28.sp else 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp)
    }
}

@Composable
fun Artwork(url: String?, session: Session?, modifier: Modifier = Modifier, contentDescription: String? = null, crossfade: Boolean = true) {
    val context = LocalContext.current
    val request = remember(url, session?.userId, session?.accessToken, crossfade) {
        ImageRequest.Builder(context).data(url).crossfade(crossfade)
            .memoryCacheKey("${session?.userId}:$url")
            .diskCacheKey("${session?.userId}:$url")
            .apply { if (session != null) httpHeaders(NetworkHeaders.Builder().set("Authorization", session.authorization()).build()) }
            .build()
    }
    Box(modifier.background(Brush.linearGradient(ArtworkGradient)), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Movie, null, Modifier.size(44.dp), tint = ArtworkIconTint)
        if (url != null) AsyncImage(request, contentDescription, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

@Composable
fun MediaCard(item: LibraryItem, api: JellyfinApi, modifier: Modifier = Modifier, landscape: Boolean = false, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClickLabel = "查看影片详情", onClick = onClick), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(if (landscape) 1.7f else 2f / 3f).clip(RoundedCornerShape(12.dp))) {
            Artwork(api.imageUrl(item, backdrop = landscape), api.session, Modifier.fillMaxSize(), contentDescription = null, crossfade = false)
            if (item.userData.played) Icon(Icons.Rounded.Check, "已看完", Modifier.align(Alignment.TopEnd).padding(7.dp)
                .clip(RoundedCornerShape(50)).background(Accent).padding(3.dp).size(14.dp), tint = MaterialTheme.colorScheme.onPrimary)
            if (!landscape && item.rating != null) Text(String.format(Locale.US, "%.1f", item.rating), Modifier.align(Alignment.TopStart)
                .padding(7.dp).clip(RoundedCornerShape(5.dp)).background(ArtworkScrim.copy(alpha = 0.72f)).padding(horizontal = 5.dp, vertical = 2.dp),
                color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            if (item.resumeMs > 0 && item.durationMs > 0) LinearProgressIndicator(
                progress = { (item.resumeMs.toFloat() / item.durationMs).coerceIn(0f, 1f) },
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp), color = Accent, trackColor = Divider,
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.displayName, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp,
                maxLines = if (landscape) 1 else 2, overflow = TextOverflow.Ellipsis)
            Text(if (item.isEpisode) item.episodeLabel else listOfNotNull(item.year?.toString(), if (item.isSeries) "剧集" else "电影").joinToString(" · "),
                color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun ScreenHeader(title: String, subtitle: String? = null, onBack: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(horizontal = if (onBack == null) PagePadding else 8.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "返回") }
            Spacer(Modifier.width(8.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, color = Muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}

@Composable
fun EmptyState(title: String, message: String, modifier: Modifier = Modifier, retry: (() -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(if (retry != null) Icons.Rounded.CloudOff else Icons.Rounded.Movie, null, Modifier.size(42.dp), tint = Muted)
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Text(message, style = MaterialTheme.typography.bodyMedium, color = Muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (retry != null) Button(onClick = retry) { Text("重试") }
    }
}

@Composable
fun Loading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp) }
}

@Composable
fun PlayButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = modifier.heightIn(min = 48.dp), enabled = enabled, shape = RoundedCornerShape(12.dp)) {
        Icon(Icons.Rounded.PlayArrow, null, Modifier.size(22.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

fun formatTime(milliseconds: Long): String {
    val total = milliseconds.coerceAtLeast(0) / 1000
    return if (total >= 3600) String.format(Locale.US, "%d:%02d:%02d", total / 3600, total % 3600 / 60, total % 60)
    else String.format(Locale.US, "%02d:%02d", total / 60, total % 60)
}

fun metadata(item: LibraryItem): String = listOfNotNull(
    if (item.isSeries) "剧集" else if (item.isEpisode) item.episodeLabel.ifBlank { "剧集" } else "电影",
    item.year?.toString(), item.durationMs.takeIf { it > 0 }?.let { "${it / 60_000} 分钟" }, item.officialRating,
).joinToString(" · ")
