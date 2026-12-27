package com.egerony.app.core.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import com.egerony.app.core.theme.EgAccent
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.data.model.Tournament

/** Z7: one search field for Home, Tournaments and Live. */
@Composable
fun SearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        placeholder = { Text(placeholder, color = EgTextMuted) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = EgTextMuted) },
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(Icons.Filled.Close, contentDescription = "Tirtir", tint = EgTextMuted)
                }
            }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        shape = RoundedCornerShape(18.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = EgAccent,
            unfocusedBorderColor = EgOutline,
            focusedContainerColor = EgSurface,
            unfocusedContainerColor = EgSurface,
            focusedTextColor = EgTextPrimary,
            unfocusedTextColor = EgTextPrimary,
            cursorColor = EgAccent
        ),
        modifier = modifier.fillMaxWidth()
    )
}

/** Matches the tournament name, or the name / username of the person who made it. */
fun Tournament.matchesQuery(query: String): Boolean {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return true
    return name.lowercase().contains(q) ||
        (organizerName?.lowercase()?.contains(q) == true) ||
        (organizerUsername?.lowercase()?.contains(q) == true)
}
