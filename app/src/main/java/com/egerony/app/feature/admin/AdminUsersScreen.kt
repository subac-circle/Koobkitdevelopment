package com.egerony.app.feature.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import com.egerony.app.core.i18n.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.EgCard
import com.egerony.app.core.ui.EgTextField
import com.egerony.app.core.ui.EmptyHint
import com.egerony.app.core.ui.FormMessage
import com.egerony.app.core.ui.LoadingOrError
import com.egerony.app.core.ui.MainTopBar
import com.egerony.app.core.ui.StatusChip
import com.egerony.app.data.model.AdminUser
import com.egerony.app.data.profile.AppRole

private fun roleLabel(role: AppRole) = when (role) {
    AppRole.OWNER -> "Admin"
    AppRole.REFEREE -> "Referee"
    AppRole.USER -> "Ciyaartoy"
}

@Composable
fun AdminUsersScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: AdminUsersViewModel = viewModel(factory = AdminUsersViewModel.Factory)
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<AdminUser?>(null) }
    var banTarget by remember { mutableStateOf<AdminUser?>(null) }
    var banReason by remember { mutableStateOf("") }
    // 0 = dhammaan, 1 = referees, 2 = la xiray
    var filter by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(Unit) { viewModel.refresh() }

    val data = state.data
    val all = data.orEmpty()
    val refereeCount = all.count { it.role == AppRole.REFEREE }
    val bannedCount = all.count { it.bannedAt != null }
    val shown = all.filter {
        (query.isBlank() ||
            it.name.contains(query, ignoreCase = true) ||
            (it.email ?: "").contains(query, ignoreCase = true)) &&
            when (filter) {
                1 -> it.role == AppRole.REFEREE
                2 -> it.bannedAt != null
                else -> true
            }
    }

    Column(modifier = modifier.fillMaxSize()) {
        MainTopBar(title = "Users & roles", onBack = onBack)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { UserActivitySection() }
            item { EgTextField(value = query, onValueChange = { query = it }, label = "Raadi magac ama email") }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(
                        "Dhammaan (${all.size})",
                        "Referees ($refereeCount)",
                        "La xiray ($bannedCount)"
                    ).forEachIndexed { i, label ->
                        TextButton(onClick = { filter = i }) {
                            Text(label, color = if (filter == i) EgGreen else EgTextMuted)
                        }
                    }
                }
            }
            if (filter == 1) {
                item {
                    Text(
                        text = "Si aad referee ugu darto: raadi qofka, taabo, kadibna dooro Referee.",
                        style = MaterialTheme.typography.bodySmall,
                        color = EgTextMuted
                    )
                }
            }
            item { FormMessage(null, message) }
            if (data == null) {
                item { LoadingOrError(state.loading, state.error, onRetry = viewModel::refresh) }
            } else if (shown.isEmpty()) {
                item { EmptyHint("Qof lama helin.") }
            } else {
                items(shown, key = { u -> u.id }) { user ->
                    EgCard(modifier = Modifier.fillMaxWidth(), onClick = { selected = user }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(user.name, style = MaterialTheme.typography.titleMedium, color = EgTextPrimary)
                                Text(user.email.orEmpty(), style = MaterialTheme.typography.bodySmall, color = EgTextMuted)
                                if (user.bannedAt != null && !user.banReason.isNullOrBlank()) {
                                    Text(
                                        text = "Sabab: ${user.banReason}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = EgLiveRed
                                    )
                                }
                            }
                            if (user.bannedAt != null) {
                                StatusChip(text = "La xiray", background = EgLiveRed)
                            } else StatusChip(
                                text = roleLabel(user.role),
                                background = when (user.role) {
                                    AppRole.OWNER -> Color(0xFFD99A12)
                                    AppRole.REFEREE -> Color(0xFF2F5BFF)
                                    AppRole.USER -> EgOutline
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    val user = selected
    if (user != null) {
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(user.name) },
            text = {
                Column {
                    AppRole.entries.forEach { role ->
                        TextButton(
                            onClick = {
                                viewModel.setRole(user, role)
                                selected = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = roleLabel(role) + if (role == user.role) "  \u2713" else "",
                                color = if (role == user.role) EgGreen else EgTextPrimary
                            )
                        }
                    }
                    if (user.role != AppRole.OWNER) {
                        Spacer(Modifier.height(8.dp))
                        TextButton(
                            onClick = {
                                banTarget = user
                                banReason = ""
                                selected = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (user.bannedAt != null) "Fur akoonka (unban)" else "Xir akoonka (ban)",
                                color = if (user.bannedAt != null) EgGreen else EgLiveRed
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { selected = null }) { Text("Jooji") } }
        )
    }

    val target = banTarget
    if (target != null) {
        val unban = target.bannedAt != null
        AlertDialog(
            onDismissRequest = { banTarget = null },
            title = { Text(if (unban) "Fur ${target.name}?" else "Xir ${target.name}?") },
            text = {
                Column {
                    Text(
                        text = if (unban) {
                            "Akoonka mar kale ayuu u shaqeynayaa, qofkuna wuxuu helayaa ogeysiis."
                        } else {
                            "Qofkan ma geli karo app-ka, wuxuuna helayaa ogeysiis. Waad ku soo celin kartaa mar kasta."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = EgTextMuted
                    )
                    if (!unban) {
                        Spacer(Modifier.height(10.dp))
                        EgTextField(
                            value = banReason,
                            onValueChange = { if (it.length <= 200) banReason = it },
                            label = "Sabab (ikhtiyaari)"
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setBan(target, !unban, banReason)
                    banTarget = null
                }) { Text(if (unban) "Fur" else "Xir", color = if (unban) EgGreen else EgLiveRed) }
            },
            dismissButton = { TextButton(onClick = { banTarget = null }) { Text("Jooji") } }
        )
    }
}
