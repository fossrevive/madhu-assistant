/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SuggestionsBoxSection() {
    val context = LocalContext.current
    val feedbackEmail = stringResource(R.string.feedback_email)
    var category by remember { mutableStateOf(FeedbackCategory.BUG) }
    var message by remember { mutableStateOf("") }
    var includeDeviceInfo by remember { mutableStateOf(true) }

    ElevatedCard(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = "In-App Suggestions Box",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = "Recipient: $feedbackEmail • Zero INTERNET permission",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FeedbackCategory.entries.forEach { entry ->
                    FilterChip(
                        selected = category == entry,
                        onClick = { category = entry },
                        label = { Text(entry.label, fontSize = 11.sp) },
                    )
                }
            }
            OutlinedTextField(
                value = message,
                onValueChange = { message = it },
                label = { Text("Suggestion or issue") },
                minLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Include non-PII device info", fontSize = 13.sp)
                Switch(checked = includeDeviceInfo, onCheckedChange = { includeDeviceInfo = it })
            }
            if (includeDeviceInfo) {
                Text(
                    text = FeedbackEmailTrigger.formatNonPiiDeviceInfo(),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        showResult(context, FeedbackEmailTrigger.launchEmail(context, category, message, includeDeviceInfo))
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Email")
                }
                OutlinedButton(
                    onClick = {
                        showResult(context, FeedbackEmailTrigger.launchTelegramHandoff(context, category, message, includeDeviceInfo))
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Telegram")
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { showResult(context, FeedbackEmailTrigger.launchGitHubIssues(context)) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("GitHub")
                }
                OutlinedButton(
                    onClick = {
                        val copied = FeedbackEmailTrigger.copySuggestionDraft(context, category, message, includeDeviceInfo)
                        Toast.makeText(context, if (copied) "Draft copied" else "Enter text first", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("Copy")
                }
            }
        }
    }
}

private fun showResult(context: Context, result: FeedbackLaunchResult) {
    val msg = when (result) {
        FeedbackLaunchResult.Launched -> return
        FeedbackLaunchResult.EmptyMessage -> "Please enter feedback text first"
        FeedbackLaunchResult.NoHandlerFound -> "No compatible email/browser app found; use Copy."
    }
    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
}
