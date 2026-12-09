package com.nexlauncher.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nexlauncher.core.Nex
import com.nexlauncher.data.Account
import com.nexlauncher.data.DeviceCodeInfo
import com.nexlauncher.ui.theme.NexColors
import kotlinx.coroutines.launch

@Composable
fun AccountsScreen() {
    val accounts by Nex.accounts.accounts.collectAsState()
    val active by Nex.accounts.active.collectAsState()
    val progress by Nex.accounts.progress.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current

    var deviceCode by remember { mutableStateOf<DeviceCodeInfo?>(null) }
    var authBusy by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }
    var showOffline by remember { mutableStateOf(false) }
    var offlineName by remember { mutableStateOf("") }
    var offlineError by remember { mutableStateOf<String?>(null) }

    fun startMicrosoft() {
        authBusy = true
        authError = null
        scope.launch {
            val begin = Nex.accounts.beginMicrosoftLogin()
            begin.onFailure { authError = it.message; authBusy = false }
            begin.onSuccess { info ->
                deviceCode = info
                val result = Nex.accounts.awaitMicrosoftLogin(info)
                deviceCode = null
                authBusy = false
                result.onFailure { authError = it.message ?: "Sign-in failed" }
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            ScreenHeader(
                eyebrow = "Identity",
                title = "Accounts",
                subtitle = "Microsoft sign-in uses the official OAuth device-code flow. Your password is never seen by NexLauncher.",
                trailing = {
                    Avatar(
                        name = active?.username ?: "?",
                        skinUrl = active?.skinUrl,
                        size = 44.dp
                    )
                }
            )
        }

        if (accounts.isEmpty()) {
            item {
                EmptyState(
                    icon = Icons.Default.AccountCircle,
                    title = "No accounts yet",
                    subtitle = "Sign in with Microsoft to play online, or create an offline profile for single player."
                )
            }
        }

        items(accounts, key = { it.id }) { account ->
            AccountCard(
                account = account,
                isActive = active?.id == account.id,
                onSelect = { Nex.accounts.switchTo(account.id) },
                onRemove = { Nex.accounts.remove(account.id) }
            )
        }

        if (authBusy) {
            item {
                NexCard(contentPadding = 14.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            progress.message.ifBlank { "Waiting for Microsoft..." },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        if (authError != null) {
            item { InlineNotice(authError!!, tint = NexColors.Red) }
        }

        item {
            PrimaryAction(
                text = "Sign in with Microsoft",
                icon = Icons.Default.ExitToApp,
                modifier = Modifier.fillMaxWidth(),
                loading = authBusy,
                onClick = { startMicrosoft() }
            )
        }
        item {
            GhostAction(
                text = "Add offline profile",
                icon = Icons.Default.AccountCircle,
                modifier = Modifier.fillMaxWidth(),
                onClick = { showOffline = true }
            )
        }
        item {
            Spacer(Modifier.height(4.dp))
            InlineNotice(
                "Microsoft sign-in requires an account that owns Minecraft: Java Edition. Tokens are kept in " +
                    "this app's private storage and refreshed automatically; passwords are never stored.",
                tint = NexColors.Blue
            )
        }
    }

    val code = deviceCode
    if (code != null) {
        AlertDialog(
            onDismissRequest = { /* keep polling; the window can be hidden */ },
            shape = RoundedCornerShape(26.dp),
            title = {
                Column {
                    Text(
                        "FINISH SIGNING IN",
                        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.5.sp),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.height(4.dp))
                    Text("Enter this code", style = MaterialTheme.typography.headlineSmall)
                }
            },
            text = {
                Column {
                    Text("1. Open this page on any device:", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(4.dp))
                    Text(code.verificationUri, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(12.dp))
                    Text("2. Enter the code:", style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
                            .padding(16.dp)
                    ) {
                        Text(
                            code.userCode,
                            style = MaterialTheme.typography.headlineMedium.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "This window closes automatically once Microsoft confirms the sign-in.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Row {
                    TextButton(onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Minecraft sign-in code", code.userCode))
                    }) { Text("Copy code") }
                    TextButton(onClick = { runCatching { uriHandler.openUri(code.verificationUri) } }) {
                        Text("Open page")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { deviceCode = null }) { Text("Hide") }
            }
        )
    }

    if (showOffline) {
        AlertDialog(
            onDismissRequest = { showOffline = false },
            shape = RoundedCornerShape(26.dp),
            title = { Text("Offline profile") },
            text = {
                Column {
                    Text(
                        "Offline profiles work for single player and LAN. Servers with online-mode=true will reject them.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = offlineName,
                        onValueChange = { offlineName = it; offlineError = null },
                        label = { Text("Username") },
                        singleLine = true,
                        isError = offlineError != null,
                        shape = RoundedCornerShape(14.dp)
                    )
                    if (offlineError != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(offlineError!!, color = NexColors.Red, style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val result = Nex.accounts.createOfflineProfile(offlineName)
                    result.onSuccess {
                        showOffline = false
                        offlineName = ""
                    }.onFailure { offlineError = it.message }
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showOffline = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun AccountCard(account: Account, isActive: Boolean, onSelect: () -> Unit, onRemove: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        if (isActive) accent.copy(alpha = 0.18f) else Color.White.copy(alpha = 0.045f),
                        NexColors.Card.copy(alpha = 0.95f)
                    )
                )
            )
            .padding(15.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(account.username, account.skinUrl, size = 46.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    account.username,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    if (account.isMicrosoft) "Microsoft account" else "Offline profile",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (account.uuid.isNotBlank()) {
                    Text(
                        account.uuid,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (isActive) {
                StatusBadge("Active", NexColors.Emerald, Icons.Default.Check)
            } else {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent.copy(alpha = 0.14f))
                        .clickable(onClick = onSelect)
                        .padding(horizontal = 12.dp, vertical = 7.dp)
                ) {
                    Text("Use", color = accent, style = MaterialTheme.typography.labelLarge)
                }
            }
            IconButton(onClick = onRemove) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "Remove",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}
