package com.egerony.app.core.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.egerony.app.core.theme.EgGoldBorder
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.data.profile.AccountHit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** True when the text looks like a KoobKit ID being typed (digits only, 3+). */
fun looksLikeKoobId(q: String): Boolean = q.trim().let { it.length >= 3 && it.all { c -> c.isDigit() } }

/**
 * Finds a person by KoobKit ID (890xxxxxxx) or @username while the user types.
 * Exact hit -> one card (name, @username, ID) with [actionLabel] (or tap = [onPick] when actionLabel is null).
 * No hit -> [notFound] and, when [showSuggestions], up to 5 nearest accounts.
 * [showMiss] = false keeps the "not found" part hidden (e.g. Home search also shows tournaments).
 */
@Composable
fun AccountLookup(
    query: String,
    find: suspend (String) -> List<AccountHit>,
    onPick: (AccountHit) -> Unit,
    modifier: Modifier = Modifier,
    notFound: String = "Akoon kaas ma jiro.",
    actionLabel: String? = null,
    showMiss: Boolean = true
) {
    var hits by remember { mutableStateOf<List<AccountHit>>(emptyList()) }
    var done by remember { mutableStateOf(false) }
    LaunchedEffect(query) {
        done = false
        hits = emptyList()
        if (query.trim().length < 3) return@LaunchedEffect
        delay(350)
        try {
            hits = find(query)
            done = true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            done = false
        }
    }
    if (!done) return
    val exact = hits.firstOrNull { it.exact }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (exact != null) {
            AccountRow(exact, actionLabel, onPick)
        } else if (showMiss) {
            Text(notFound, color = EgTextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            if (hits.isNotEmpty()) {
                Text("Ma ula jeeday kuwan?", color = EgTextMuted, fontSize = 13.sp)
                hits.forEach { AccountRow(it, null, onPick) }
            }
        }
    }
}

@Composable
private fun AccountRow(hit: AccountHit, actionLabel: String?, onPick: (AccountHit) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, EgGoldBorder, RoundedCornerShape(14.dp))
            .clickable { onPick(hit) }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AvatarImage(url = hit.avatarUrl, name = hit.displayName, size = 46.dp)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(hit.displayName, color = EgTextPrimary, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text("@${hit.username}  ·  ${hit.koobId}", color = EgTextMuted, fontSize = 13.sp, maxLines = 1)
        }
        if (actionLabel != null) {
            GoldButton(actionLabel, onClick = { onPick(hit) }, modifier = Modifier.width(96.dp), height = 40.dp)
        }
    }
}
