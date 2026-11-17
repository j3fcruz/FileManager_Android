package com.patronhubdevs.filemanager.feature.browser

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.patronhubdevs.filemanager.core.filesystem.FileCategory
import com.patronhubdevs.filemanager.core.filesystem.FileItem
import com.patronhubdevs.filemanager.core.filesystem.MimeCategories

/** Images/videos get a real, downsampled, memory+disk-cached thumbnail (Coil); others an icon. */
@Composable
fun Thumbnail(item: FileItem, modifier: Modifier = Modifier) {
    val cat = MimeCategories.categoryOf(item)
    Box(modifier, contentAlignment = Alignment.Center) {
        if (cat == FileCategory.IMAGE || cat == FileCategory.VIDEO) {
            val ctx = LocalContext.current
            AsyncImage(
                model = ImageRequest.Builder(ctx).data(item.ref.value).size(256).crossfade(false).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(categoryIcon(item), null, Modifier.fillMaxSize(0.7f), tint = MaterialTheme.colorScheme.primary)
        }
    }
}
