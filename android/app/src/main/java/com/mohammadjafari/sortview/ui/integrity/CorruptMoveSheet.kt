package com.mohammadjafari.sortview.ui.integrity

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mohammadjafari.sortview.R
import com.mohammadjafari.sortview.core.model.QuickCategoryAddResult
import com.mohammadjafari.sortview.data.Category
import com.mohammadjafari.sortview.ui.CategoryAvatar
import com.mohammadjafari.sortview.ui.QuickCategoryDestinationField

/**
 * Instagram-style category picker sheet + confirmation dialog for safely
 * moving selected corrupt/suspect files to any user category (S27).
 *
 * Includes a quick-create helper for users who do not yet have a
 * "Corrupt Files" category; it requires an explicit destination path and
 * offers the same in-app folder picker used by category management.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CorruptMoveSheet(
    selectedCount: Int,
    categories: List<Category>,
    avatars: Map<String, String>,
    destinationPath: String,
    onDestinationPathChange: (String) -> Unit,
    onQuickCreateCategory: (name: String, destinationPath: String) -> QuickCategoryAddResult,
    onOpenSystemPicker: () -> Unit,
    onSelectCategory: (Category) -> Unit,
    onDismiss: () -> Unit,
) {
    val defaultNewName = stringResource(R.string.corrupt_default_category_name)
    var showCreateField by remember { mutableStateOf(false) }
    var newCategoryName by remember(defaultNewName) { mutableStateOf(defaultNewName) }
    var createResult by remember { mutableStateOf<QuickCategoryAddResult?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.corrupt_move_sheet_title, selectedCount),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(R.string.corrupt_move_sheet_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Quick-create category button / inline field
            if (!showCreateField) {
                OutlinedButton(
                    onClick = { showCreateField = true; createResult = null },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.corrupt_quick_create_cat))
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = newCategoryName,
                        onValueChange = { newCategoryName = it; createResult = null },
                        singleLine = true,
                        isError = createResult == QuickCategoryAddResult.EMPTY_NAME,
                        label = { Text(stringResource(R.string.corrupt_new_cat_label)) },
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            val result = onQuickCreateCategory(newCategoryName, destinationPath)
                            if (result == QuickCategoryAddResult.ADDED) {
                                showCreateField = false
                                onDestinationPathChange("")
                                createResult = null
                            } else {
                                createResult = result
                            }
                        },
                    ) {
                        Text(stringResource(R.string.corrupt_create_btn))
                    }
                }
                QuickCategoryDestinationField(
                    value = destinationPath,
                    onValueChange = { onDestinationPathChange(it); createResult = null },
                    onOpenSystemPicker = onOpenSystemPicker,
                    isError = createResult == QuickCategoryAddResult.EMPTY_DESTINATION ||
                        createResult == QuickCategoryAddResult.INVALID_DESTINATION,
                )
                createResult?.let { result ->
                    val errorRes = when (result) {
                        QuickCategoryAddResult.EMPTY_NAME -> R.string.quick_category_name_required
                        QuickCategoryAddResult.EMPTY_DESTINATION -> R.string.quick_category_destination_required
                        QuickCategoryAddResult.INVALID_DESTINATION -> R.string.err_invalid_category_destination
                        QuickCategoryAddResult.DUPLICATE -> R.string.quick_category_duplicate
                        QuickCategoryAddResult.ADDED -> null
                    }
                    if (errorRes != null) {
                        Text(
                            text = stringResource(errorRes),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            HorizontalDivider()

            if (categories.isEmpty()) {
                Text(
                    text = stringResource(R.string.corrupt_no_categories),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(categories, key = { it.path }) { cat ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectCategory(cat) }
                                .padding(vertical = 10.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CategoryAvatar(
                                categoryPath = cat.path,
                                name = cat.name,
                                avatarPath = avatars[cat.path],
                                size = 40.dp,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = cat.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = cat.path,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
fun CorruptMoveConfirmDialog(
    selectedCount: Int,
    targetCategory: Category,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.corrupt_confirm_title)) },
        text = {
            Text(
                stringResource(
                    R.string.corrupt_confirm_body,
                    selectedCount,
                    targetCategory.name,
                ),
            )
        },
        confirmButton = {
            Button(onClick = onConfirm) {
                Text(stringResource(R.string.corrupt_confirm_move_btn))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        },
    )
}
