package com.mohammadjafari.sortview.ui.feed

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.Category
import com.mohammadjafari.sortview.core.model.DateSubfolderFormat
import com.mohammadjafari.sortview.data.FeedPrefs
import com.mohammadjafari.sortview.fs.Paths

/** Global date-folder layout and optional category overrides. */
@Composable
internal fun FeedDateSubfolderSettings(
    prefs: FeedPrefs,
    categories: List<Category>,
    onSetDefaultFormat: (String) -> Unit,
    onSetCategoryFormat: (String, String?) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.feed_date_subfolder_title), style = MaterialTheme.typography.labelLarge)
        Text(
            stringResource(R.string.feed_date_subfolder_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        DateSubfolderFormatPicker(
            label = stringResource(R.string.feed_date_subfolder_default),
            selectedFormat = prefs.defaultDateSubfolderFormat,
            defaultFormat = prefs.defaultDateSubfolderFormat,
            inherited = false,
            allowInherit = false,
            onSelect = { it?.let(onSetDefaultFormat) },
        )
        categories.forEach { category ->
            val override = prefs.categoryDateSubfolderFormats[Paths.normalizedPath(category.path)]
            DateSubfolderFormatPicker(
                label = category.name,
                selectedFormat = override ?: prefs.defaultDateSubfolderFormat,
                defaultFormat = prefs.defaultDateSubfolderFormat,
                inherited = override == null,
                allowInherit = true,
                onSelect = { onSetCategoryFormat(category.path, it) },
            )
        }
    }
}

@Composable
private fun DateSubfolderFormatPicker(
    label: String,
    selectedFormat: String,
    defaultFormat: String,
    inherited: Boolean,
    allowInherit: Boolean,
    onSelect: (String?) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = if (inherited) {
        stringResource(R.string.feed_date_subfolder_use_default, formatLabel(defaultFormat))
    } else {
        formatLabel(selectedFormat)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box {
            TextButton(onClick = { expanded = true }) {
                Text(selectedLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                if (allowInherit) {
                    DropdownMenuItem(
                        text = {
                            Text(stringResource(R.string.feed_date_subfolder_use_default, formatLabel(defaultFormat)))
                        },
                        onClick = { expanded = false; onSelect(null) },
                    )
                }
                DateSubfolderFormat.values().forEach { format ->
                    DropdownMenuItem(
                        text = { Text(formatLabel(format.name)) },
                        onClick = { expanded = false; onSelect(format.name) },
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(2.dp))
}

@Composable
private fun formatLabel(key: String): String = when (DateSubfolderFormat.fromStorageKey(key)) {
    DateSubfolderFormat.OFF -> stringResource(R.string.feed_date_format_off)
    DateSubfolderFormat.YYYY -> stringResource(R.string.feed_date_format_year)
    DateSubfolderFormat.YYYY_MM -> stringResource(R.string.feed_date_format_year_month)
    DateSubfolderFormat.YYYY_SLASH_MM -> stringResource(R.string.feed_date_format_year_slash_month)
    DateSubfolderFormat.YYYY_MM_DD -> stringResource(R.string.feed_date_format_year_month_day)
}
