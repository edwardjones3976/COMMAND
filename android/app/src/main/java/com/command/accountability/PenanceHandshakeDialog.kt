package com.command.accountability

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.command.R
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

object PenanceTags {
    const val DIALOG = "penance_dialog"
    const val OPTION_PENANCE = "penance_option_challenge"
    const val OPTION_FORFEIT = "penance_option_forfeit"
    const val INPUT_PHRASE = "penance_input_phrase"
    const val AUTHENTICATE_BUTTON = "penance_authenticate_button"
    const val DISPATCH_BUTTON = "penance_dispatch_button"
    const val DISMISS_BUTTON = "penance_dismiss_button"
}

@Composable
fun PenanceHandshakeDialog(
    missionTitle: String,
    onPenanceCompleted: () -> Unit,
    onForfeitConfirmed: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        modifier = Modifier.testTag(PenanceTags.DIALOG),
        onDismissRequest = onDismiss,
        confirmButton = {},
        text = {
            PenanceHandshakeContent(
                missionTitle = missionTitle,
                onPenanceCompleted = onPenanceCompleted,
                onForfeitConfirmed = onForfeitConfirmed,
                onDismiss = onDismiss,
            )
        },
    )
}

@Composable
fun PenanceHandshakeContent(
    missionTitle: String,
    onPenanceCompleted: () -> Unit,
    onForfeitConfirmed: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var isChallenging by remember { mutableStateOf(false) }
    var typedPhrase by remember { mutableStateOf("") }
    var isForfeited by remember { mutableStateOf(false) }

    val targetPhrase = stringResource(R.string.penance_phrase_target)

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                Icons.Filled.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
            )
            Text(
                if (isChallenging) {
                    stringResource(R.string.penance_challenge_title)
                } else if (isForfeited) {
                    stringResource(R.string.penance_forfeit_dispatched)
                } else {
                    stringResource(R.string.penance_dialog_title)
                },
                style = MaterialTheme.typography.titleLarge,
                color = if (isForfeited) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
        }

        if (!isChallenging && !isForfeited) {
            Text(
                stringResource(R.string.penance_dialog_desc),
                style = MaterialTheme.typography.bodyMedium,
            )

            Button(
                onClick = { isChallenging = true },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag(PenanceTags.OPTION_PENANCE),
            ) {
                Text(stringResource(R.string.penance_option_challenge))
            }

            OutlinedButton(
                onClick = {
                    onForfeitConfirmed()
                },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag(PenanceTags.OPTION_FORFEIT),
            ) {
                Text(stringResource(R.string.penance_option_forfeit))
            }
        } else if (isChallenging) {
            Text(
                stringResource(R.string.penance_challenge_instructions),
                style = MaterialTheme.typography.bodyMedium,
            )

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    targetPhrase,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(12.dp),
                )
            }

            OutlinedTextField(
                value = typedPhrase,
                onValueChange = { typedPhrase = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(PenanceTags.INPUT_PHRASE),
                singleLine = true,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(PenanceTags.DISMISS_BUTTON),
                ) {
                    Text(stringResource(R.string.evidence_btn_cancel))
                }
                Spacer(Modifier.padding(4.dp))
                Button(
                    onClick = {
                        if (typedPhrase.trim().equals(targetPhrase.trim(), ignoreCase = true)) {
                            onPenanceCompleted()
                        }
                    },
                    enabled = typedPhrase.trim().equals(targetPhrase.trim(), ignoreCase = true),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag(PenanceTags.AUTHENTICATE_BUTTON),
                ) {
                    Text(stringResource(R.string.penance_btn_authenticate))
                }
            }
        }
    }
}
