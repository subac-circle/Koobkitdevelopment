package com.egerony.app.core.ui

import com.egerony.app.core.i18n.t
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.egerony.app.R
import com.egerony.app.core.theme.EgGoldBorder
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgSurface
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary

/** "Koob" in white + "Kit" in gold, next to the gold trophy (design reference logo). */
@Composable
fun KkLogoRow(modifier: Modifier = Modifier, tagline: String? = null, logoSize: Dp = 44.dp) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.Image(
            painter = painterResource(R.drawable.logo_koobkit),
            contentDescription = "KoobKit",
            modifier = Modifier.size(logoSize)
        )
        Spacer(Modifier.width(8.dp))
        Column {
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = EgTextPrimary)) { append("Koob") }
                    withStyle(SpanStyle(color = EgGreen)) { append("Kit") }
                },
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold
            )
            if (tagline != null) Text(text = tagline, color = EgTextMuted, fontSize = 13.sp)
        }
    }
}

/** Round dark button with a gold-grey ring (search, menu...). [badge] = small red dot. */
@Composable
fun KkCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: Boolean = false,
    size: Dp = 44.dp
) {
    Box(modifier = modifier.size(size + 6.dp)) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .size(size)
                .clip(CircleShape)
                .background(EgSurface)
                .border(1.dp, EgGoldBorder, CircleShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = contentDescription, tint = EgTextPrimary, modifier = Modifier.size(size * 0.5f))
        }
        if (badge) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFFF2D2D))
            )
        }
    }
}

/** Small gold-outlined info pill: "$100", "32 Players", "Ends: Dec 25"... */
@Composable
fun KkInfoPill(text: String, modifier: Modifier = Modifier, leading: String? = null) {
    Row(
        modifier = modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
            .background(Color.Black.copy(alpha = 0.45f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (leading != null) Text(leading, fontSize = 13.sp)
        Text(text, color = EgTextPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}


/** Back circle + title (+ optional trailing action): the top bar of the secondary screens. */
@Composable
fun KkTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        KkCircleButton(Icons.AutoMirrored.Filled.ArrowBack, "Dib", onClick = onBack)
        Spacer(Modifier.width(12.dp))
        Text(title.t(), color = EgTextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1)
        trailing?.invoke()
    }
}

