package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AdminConfig
import com.example.data.model.UsageLog
import com.example.data.model.UserProfile
import com.example.ui.theme.BrandGold
import com.example.ui.theme.BrandNavy
import com.example.ui.theme.BrandOrange
import com.example.ui.theme.BrandWhite
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusSuccess

@Composable
fun AdminAndSettingsScreen(
    userProfile: UserProfile?,
    adminConfig: AdminConfig,
    darkMode: Boolean,
    userUsageLogs: List<UsageLog>,
    adminUsers: List<UserProfile>,
    adminUsageLogs: List<UsageLog>,
    onToggleTheme: () -> Unit,
    onSaveAdminConfig: (AdminConfig) -> Unit,
    onUpdateUserByAdmin: (String, Long, String, Boolean) -> Unit,
    onSignOut: () -> Unit
) {
    val isAdmin = userProfile?.isAdminRole == true

    var dailyLimitInput by remember(adminConfig) { mutableStateOf(adminConfig.dailyVideoLimit.toString()) }
    var costPerMinInput by remember(adminConfig) { mutableStateOf(adminConfig.costPerMinuteCredits.toString()) }
    var starterCreditsInput by remember(adminConfig) { mutableStateOf(adminConfig.defaultStarterCredits.toString()) }
    var textModelInput by remember(adminConfig) { mutableStateOf(adminConfig.activeTextModel) }
    var imageModelInput by remember(adminConfig) { mutableStateOf(adminConfig.activeImageModel) }

    var img2Vid by remember(adminConfig) { mutableStateOf(adminConfig.imageToVideoEnabled) }
    var txt2Vid by remember(adminConfig) { mutableStateOf(adminConfig.textToVideoEnabled) }
    var q2Vid by remember(adminConfig) { mutableStateOf(adminConfig.questionToVideoEnabled) }
    var longVid by remember(adminConfig) { mutableStateOf(adminConfig.textToLongVideoEnabled) }
    var aiImg by remember(adminConfig) { mutableStateOf(adminConfig.aiImageGenEnabled) }
    var maintenance by remember(adminConfig) { mutableStateOf(adminConfig.maintenanceMode) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // User Profile & Preferences
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = BrandNavy),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                userProfile?.displayName ?: "StudyMitra Creator",
                                style = MaterialTheme.typography.titleLarge,
                                color = BrandWhite,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                userProfile?.email.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = BrandWhite.copy(alpha = 0.78f)
                            )
                        }
                        Surface(color = BrandGold.copy(alpha = 0.2f), shape = RoundedCornerShape(50)) {
                            Text(
                                if (isAdmin) "ADMIN" else "CREATOR",
                                color = BrandGold,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Dark Studio Theme", color = BrandWhite, style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = darkMode, onCheckedChange = { onToggleTheme() })
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onSignOut,
                        modifier = Modifier.testTag("sign_out_button")
                    ) {
                        Icon(Icons.Default.Logout, contentDescription = null, tint = BrandWhite)
                        Spacer(Modifier.width(8.dp))
                        Text("Sign Out", color = BrandWhite)
                    }
                }
            }
        }

        if (isAdmin) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AdminPanelSettings, contentDescription = null, tint = BrandOrange)
                    Spacer(Modifier.width(8.dp))
                    Text("Admin Control Center", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                }
            }

            // Platform Monitoring Summary
            item {
                val totalCostUsd = adminUsageLogs.sumOf { it.estimatedCostUsd }
                val failedCount = adminUsageLogs.count { it.status == "FAILED" }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AdminMetricCard(Modifier.weight(1f), "Users", "${adminUsers.size}")
                    AdminMetricCard(Modifier.weight(1f), "Jobs", "${adminUsageLogs.size}")
                    AdminMetricCard(Modifier.weight(1f), "Failed", "$failedCount")
                    AdminMetricCard(Modifier.weight(1f), "Est. Cost", "$${String.format(java.util.Locale.US, "%.2f", totalCostUsd)}")
                }
            }

            // API Provider & Limits Configuration
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("API Models, Limits & Feature Flags", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        OutlinedTextField(value = textModelInput, onValueChange = { textModelInput = it }, label = { Text("Active Text/Script Model") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(value = imageModelInput, onValueChange = { imageModelInput = it }, label = { Text("Active Image Model") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(value = dailyLimitInput, onValueChange = { dailyLimitInput = it }, label = { Text("Daily Limit") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = costPerMinInput, onValueChange = { costPerMinInput = it }, label = { Text("Credits/Min") }, singleLine = true, modifier = Modifier.weight(1f))
                            OutlinedTextField(value = starterCreditsInput, onValueChange = { starterCreditsInput = it }, label = { Text("Starter Cr") }, singleLine = true, modifier = Modifier.weight(1f))
                        }
                        FeatureSwitchRow("Image to Video", img2Vid) { img2Vid = it }
                        FeatureSwitchRow("Text to Video", txt2Vid) { txt2Vid = it }
                        FeatureSwitchRow("Question to Video", q2Vid) { q2Vid = it }
                        FeatureSwitchRow("Text to Long Video", longVid) { longVid = it }
                        FeatureSwitchRow("AI Image / Thumbnail Gen", aiImg) { aiImg = it }
                        FeatureSwitchRow("Maintenance Mode", maintenance) { maintenance = it }

                        Button(
                            onClick = {
                                onSaveAdminConfig(
                                    adminConfig.copy(
                                        dailyVideoLimit = dailyLimitInput.toLongOrNull() ?: adminConfig.dailyVideoLimit,
                                        costPerMinuteCredits = costPerMinInput.toLongOrNull() ?: adminConfig.costPerMinuteCredits,
                                        defaultStarterCredits = starterCreditsInput.toLongOrNull() ?: adminConfig.defaultStarterCredits,
                                        activeTextModel = textModelInput,
                                        activeImageModel = imageModelInput,
                                        imageToVideoEnabled = img2Vid,
                                        textToVideoEnabled = txt2Vid,
                                        questionToVideoEnabled = q2Vid,
                                        textToLongVideoEnabled = longVid,
                                        aiImageGenEnabled = aiImg,
                                        maintenanceMode = maintenance
                                    )
                                )
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = BrandOrange, contentColor = BrandWhite),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Save Admin Configuration")
                        }
                    }
                }
            }

            // User Management
            item {
                Text("User & Credit Management", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            items(adminUsers, key = { it.userId }) { u ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(u.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${u.email} • ${u.credits} cr • ${u.role}", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = {
                            onUpdateUserByAdmin(u.userId, u.credits + 50L, u.role, u.banned)
                        }) {
                            Text("+50 cr")
                        }
                        TextButton(onClick = {
                            onUpdateUserByAdmin(u.userId, u.credits, u.role, !u.banned)
                        }) {
                            Text(if (u.banned) "Unban" else "Ban", color = if (u.banned) StatusSuccess else StatusError)
                        }
                    }
                }
            }
        }

        // Usage & Failed Job Reports
        val logsToShow = if (isAdmin) adminUsageLogs else userUsageLogs
        item {
            Text(
                if (isAdmin) "Global Usage & Failed Job Reports" else "My Usage & Generation History",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
        items(logsToShow.take(20), key = { it.id.ifBlank { "${it.userId}_${it.projectTitle}_${it.createdAt}" } }) { log ->
            val ok = log.status == "COMPLETED"
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(log.projectTitle, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            log.status,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (ok) StatusSuccess else StatusError
                        )
                    }
                    Text(
                        "${log.mode} • ${log.modelUsed} • ${log.creditsCharged} cr • $${String.format(java.util.Locale.US, "%.3f", log.estimatedCostUsd)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                    )
                    if (!log.errorMessage.isNullOrBlank()) {
                        Text(log.errorMessage, style = MaterialTheme.typography.bodySmall, color = StatusError)
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminMetricCard(modifier: Modifier = Modifier, label: String, value: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = BrandOrange)
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun FeatureSwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
