package com.egerony.app.core.ui

import com.egerony.app.core.i18n.t
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgLiveRed
import com.egerony.app.core.theme.EgOnGreen
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary

@Composable
fun EgTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    isPassword: Boolean = false,
    enabled: Boolean = true,
    onImeDone: (() -> Unit)? = null,
    singleLine: Boolean = true,
    minLines: Int = 1
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label.t()) },
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = singleLine,
        minLines = if (singleLine) 1 else minLines,
        shape = RoundedCornerShape(12.dp),
        visualTransformation = if (isPassword && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (isPassword) KeyboardType.Password else keyboardType,
            imeAction = imeAction
        ),
        keyboardActions = KeyboardActions(onDone = { onImeDone?.invoke() }),
        trailingIcon = if (isPassword) {
            {
                Text(
                    text = if (visible) "Qari" else "Muuji",
                    style = MaterialTheme.typography.labelLarge,
                    color = EgGreen,
                    modifier = Modifier
                        .clickable { visible = !visible }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        } else null,
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = EgTextPrimary,
            unfocusedTextColor = EgTextPrimary,
            disabledTextColor = EgTextMuted,
            focusedBorderColor = EgGreen,
            unfocusedBorderColor = EgOutline,
            focusedLabelColor = EgGreen,
            unfocusedLabelColor = EgTextMuted,
            cursorColor = EgGreen,
            focusedContainerColor = EgSurface,
            unfocusedContainerColor = EgSurface
        )
    )
}

@Composable
fun WideButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    enabled: Boolean = true
) {
    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = EgGreen,
            contentColor = EgOnGreen,
            disabledContainerColor = EgGreen.copy(alpha = 0.5f),
            disabledContentColor = EgOnGreen
        )
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = EgOnGreen
            )
        } else {
            Text(text = text.t(), style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
fun WideOutlinedButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentColor: Color = EgTextPrimary
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp),
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = contentColor)
    ) {
        Text(text = text.t(), style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun LinkText(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text = text.t(),
        style = MaterialTheme.typography.labelLarge,
        color = EgGreen,
        modifier = modifier
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp)
    )
}

@Composable
fun FormMessage(error: String?, info: String?, modifier: Modifier = Modifier) {
    if (error != null) {
        Text(
            text = error,
            style = MaterialTheme.typography.bodyMedium,
            color = EgLiveRed,
            textAlign = TextAlign.Center,
            modifier = modifier.fillMaxWidth()
        )
    }
    if (info != null) {
        Text(
            text = info,
            style = MaterialTheme.typography.bodyMedium,
            color = EgGreen,
            textAlign = TextAlign.Center,
            modifier = modifier.fillMaxWidth()
        )
    }
}
