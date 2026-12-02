package com.command.accountability

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.command.R
import com.command.ui.CommandIcons
import kotlinx.coroutines.launch

object EvidenceTags {
    const val DIALOG = "evidence_dialog"
    const val OPTION_PHOTO = "evidence_option_photo"
    const val OPTION_STATEMENT = "evidence_option_statement"
    const val PHOTO_BUTTON = "evidence_photo_button"
    const val STATEMENT_INPUT = "evidence_statement_input"
    const val CONFIRM = "evidence_confirm_button"
    const val CANCEL = "evidence_cancel_button"
}

@Composable
fun EvidenceVerificationDialog(
    missionTitle: String,
    onConfirm: (VerifiableEvidence) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        modifier = Modifier.testTag(EvidenceTags.DIALOG),
        onDismissRequest = onDismiss,
        confirmButton = {},
        text = {
            EvidenceVerificationContent(
                missionTitle = missionTitle,
                onConfirm = onConfirm,
                onDismiss = onDismiss,
            )
        },
    )
}

@Composable
fun EvidenceVerificationContent(
    missionTitle: String,
    onConfirm: (VerifiableEvidence) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedType by remember { mutableStateOf(EvidenceType.PHOTO) }
    var photoUriString by remember { mutableStateOf<String?>(null) }
    var photoSaveError by remember { mutableStateOf(false) }
    var savingPhoto by remember { mutableStateOf(false) }
    var statementText by remember { mutableStateOf("") }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            photoUriString = uri.toString()
            photoSaveError = false
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.evidence_dialog_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.primary,
        )

        Text(
            stringResource(R.string.evidence_dialog_desc),
            style = MaterialTheme.typography.bodyMedium,
        )

        Column(
            modifier = Modifier.selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .selectable(
                        selected = selectedType == EvidenceType.PHOTO,
                        onClick = { selectedType = EvidenceType.PHOTO },
                        role = Role.RadioButton,
                    )
                    .testTag(EvidenceTags.OPTION_PHOTO),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = selectedType == EvidenceType.PHOTO, onClick = null)
                Text(
                    stringResource(R.string.evidence_type_photo),
                    modifier = Modifier.padding(start = 8.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .selectable(
                        selected = selectedType == EvidenceType.STATEMENT,
                        onClick = { selectedType = EvidenceType.STATEMENT },
                        role = Role.RadioButton,
                    )
                    .testTag(EvidenceTags.OPTION_STATEMENT),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = selectedType == EvidenceType.STATEMENT, onClick = null)
                Text(
                    stringResource(R.string.evidence_type_statement),
                    modifier = Modifier.padding(start = 8.dp),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }

        if (selectedType == EvidenceType.PHOTO) {
            OutlinedButton(
                onClick = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag(EvidenceTags.PHOTO_BUTTON),
            ) {
                Icon(CommandIcons.CameraAlt, contentDescription = null)
                Spacer(Modifier.padding(4.dp))
                Text(stringResource(R.string.evidence_btn_capture_photo))
            }

            if (photoUriString != null) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        stringResource(R.string.evidence_photo_selected),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (photoSaveError) {
                Text(
                    stringResource(R.string.evidence_photo_save_failed),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        } else {
            OutlinedTextField(
                value = statementText,
                onValueChange = { statementText = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(EvidenceTags.STATEMENT_INPUT),
                placeholder = { Text(stringResource(R.string.evidence_statement_hint)) },
                minLines = 3,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(EvidenceTags.CANCEL),
            ) {
                Text(stringResource(R.string.evidence_btn_cancel))
            }
            Spacer(Modifier.padding(4.dp))
            Button(
                enabled = !savingPhoto && if (selectedType == EvidenceType.PHOTO) photoUriString != null else statementText.isNotBlank(),
                onClick = {
                    if (selectedType == EvidenceType.PHOTO) {
                        val picked = photoUriString ?: return@Button
                        savingPhoto = true
                        photoSaveError = false
                        scope.launch {
                            val relPath = EvidencePhotoStore.savePickedPhoto(context, Uri.parse(picked))
                            savingPhoto = false
                            if (relPath == null) {
                                photoSaveError = true
                            } else {
                                onConfirm(
                                    VerifiableEvidence(
                                        type = EvidenceType.PHOTO,
                                        summary = "Photo saved locally: $relPath",
                                        timestampUtc = System.currentTimeMillis(),
                                    ),
                                )
                            }
                        }
                    } else {
                        onConfirm(
                            VerifiableEvidence(
                                type = EvidenceType.STATEMENT,
                                summary = statementText.trim().take(2000),
                                timestampUtc = System.currentTimeMillis(),
                            ),
                        )
                    }
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(EvidenceTags.CONFIRM),
            ) {
                Text(stringResource(R.string.evidence_btn_confirm))
            }
        }
    }
}
