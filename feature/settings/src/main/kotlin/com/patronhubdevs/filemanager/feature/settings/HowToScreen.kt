package com.patronhubdevs.filemanager.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import com.patronhubdevs.filemanager.core.designsystem.AppTopBar
import com.patronhubdevs.filemanager.core.designsystem.Dimens
import com.patronhubdevs.filemanager.core.designsystem.Spacing

/** Settings → How to use. Static, offline, and driven only by [HowToContent]. */
@Composable
fun HowToScreen(onBack: () -> Unit) {
    Scaffold(topBar = { AppTopBar(title = "How to use", onBack = onBack) }) { pad ->
        Box(Modifier.padding(pad).fillMaxSize().testTag("howto_screen"), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                Modifier.testTag("howto_list").widthIn(max = Dimens.contentMaxWidth).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.xl),
            ) {
                items(HowToContent.sections, key = { it.title }) { sec ->
                    androidx.compose.foundation.layout.Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        Text(sec.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.semantics { heading() })
                        Text(sec.intro, style = MaterialTheme.typography.bodyLarge)
                        sec.points.forEach { p ->
                            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                Text("•", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(p, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }
}
