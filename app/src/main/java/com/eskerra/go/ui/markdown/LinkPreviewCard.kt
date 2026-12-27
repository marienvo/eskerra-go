package com.eskerra.go.ui.markdown

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.eskerra.go.core.repository.LinkPreviewRepository
import java.net.URI

/** Provided by the app layer once settings are known; without it links stay plain. */
val LocalLinkPreviewRepository = staticCompositionLocalOf<LinkPreviewRepository?> { null }

/** Fixed height, so a preview that arrives late does not move the text below it. */
@Composable
internal fun LinkPreviewCard(url: String, repository: LinkPreviewRepository) {
    var preview by remember(url) { mutableStateOf(repository.cached(url)) }
    LaunchedEffect(url, repository) {
        repository.load(url)?.let { preview = it }
    }
    var imageIndex by remember(preview) { mutableIntStateOf(0) }
    val uriHandler = LocalUriHandler.current
    val host = remember(url) { runCatching { URI(url).host }.getOrNull() ?: url }

    DisableSelection {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .padding(vertical = 4.dp)
                .fillMaxWidth()
                .height(96.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(VaultMarkdownTokens.CodeBackground)
                // No app for the scheme is not worth a crash.
                .clickable { runCatching { uriHandler.openUri(url) } }
        ) {
            val image = preview?.imageUrls?.getOrNull(imageIndex)
            if (image != null) {
                AsyncImage(
                    model = image,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    onError = { imageIndex++ },
                    modifier = Modifier.padding(start = 12.dp).size(64.dp)
                )
            }
            Column(
                modifier = Modifier.padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = preview?.title ?: url,
                    style = MaterialTheme.typography.titleSmall,
                    color = VaultMarkdownTokens.ExternalSite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                preview?.description?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = VaultMarkdownTokens.Body,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = preview?.siteName ?: host,
                    style = MaterialTheme.typography.labelSmall,
                    color = VaultMarkdownTokens.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
