package com.command.accessibility

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import com.command.R

object AccessibilityTags {
    const val LIST = "accessibility_list"
    fun section(index: Int) = "accessibility_section_$index"
}

/** One way of answering an alarm for someone who cannot use the usual one: a heading and what to do. */
private class Section(@StringRes val title: Int, @StringRes val body: Int)

/** The sections, in the order a person meets them on a ringing alarm: the way out first, then each challenge. */
private val SECTIONS = listOf(
    Section(R.string.accessibility_silence_title, R.string.accessibility_silence_body),
    Section(R.string.accessibility_hold_title, R.string.accessibility_hold_body),
    Section(R.string.accessibility_typing_title, R.string.accessibility_typing_body),
    Section(R.string.accessibility_device_title, R.string.accessibility_device_body),
    Section(R.string.accessibility_voice_title, R.string.accessibility_voice_body),
    Section(R.string.accessibility_words_title, R.string.accessibility_words_body),
    Section(R.string.accessibility_choose_title, R.string.accessibility_choose_body),
)

/**
 * A short page that says what a person can do on a ringing alarm when the usual way is not one they can use: the accessible alternatives
 * that the ring screen already has (nothing here changes how an alarm behaves). It reads top to bottom with a heading per section, so a
 * screen reader can jump between them. Stateless.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccessibilityScreen(onBack: () -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.accessibility_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.accessibility_back))
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding).testTag(AccessibilityTags.LIST),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { Text(stringResource(R.string.accessibility_intro), style = MaterialTheme.typography.bodyLarge) }
            SECTIONS.forEachIndexed { index, section ->
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            stringResource(section.title),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.semantics { heading() }.testTag(AccessibilityTags.section(index)),
                        )
                        Text(stringResource(section.body), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}
