package com.egerony.app.feature.onboarding

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import com.egerony.app.core.i18n.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.egerony.app.R
import com.egerony.app.core.theme.EgBackground
import com.egerony.app.core.theme.EgGreen
import com.egerony.app.core.theme.EgOutline
import com.egerony.app.core.theme.EgTextMuted
import com.egerony.app.core.theme.EgTextPrimary
import com.egerony.app.core.ui.GoldButton
import kotlinx.coroutines.launch

/** Remembers on the phone that the 3 intro screens were seen (shown once, before the first login). */
object OnboardingState {
    private const val PREFS = "koobkit_onboarding"
    private const val KEY = "done"

    fun isDone(context: Context): Boolean =
        try {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)
        } catch (_: Exception) {
            true // never trap the user in the intro if storage fails
        }

    fun markDone(context: Context) {
        try {
            context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, true).apply()
        } catch (_: Exception) {
        }
    }
}

private data class OnboardingPage(val image: Int, val title: String, val body: String)

private val pages = listOf(
    OnboardingPage(
        R.drawable.tourn_hero_banner,
        "Tartan samee",
        "Abaabul tartan cusub daqiiqado gudahood, ku dar referee, oo la wadaag link ciyaartoyda."
    ),
    OnboardingPage(
        R.drawable.live_empty_hero,
        "LIVE daawo",
        "Daawo kulamada tartamada LIVE ah, oo ka soo qaybgal sheekada ciyaarta."
    ),
    OnboardingPage(
        R.drawable.history_empty_trophy,
        "Abaalmarin hel",
        "Ku guuleyso tartamada oo hel abaalmarinta abaabuluhu dhigay."
    )
)

/** 3 short screens (Tartan samee / LIVE daawo / Abaalmarin hel). [onFinish] = go to login. */
@Composable
fun OnboardingScreen(onFinish: () -> Unit, modifier: Modifier = Modifier) {
    val pager = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == pages.size - 1

    Column(modifier = modifier.fillMaxSize().background(EgBackground)) {
        Row(modifier = Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.End) {
            Text(
                "Ka bood",
                color = EgTextMuted,
                fontSize = 16.sp,
                modifier = Modifier.clickable(onClick = onFinish).padding(8.dp)
            )
        }
        HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth()) { index ->
            val page = pages[index]
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Image(
                    painter = painterResource(page.image),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height(300.dp)
                )
                Spacer(Modifier.height(24.dp))
                Text(page.title, color = EgGreen, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Text(page.body, color = EgTextPrimary, fontSize = 17.sp, textAlign = TextAlign.Center)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.Center
        ) {
            repeat(pages.size) { i ->
                Box(
                    modifier = Modifier
                        .padding(4.dp)
                        .size(if (i == pager.currentPage) 12.dp else 8.dp)
                        .clip(CircleShape)
                        .background(if (i == pager.currentPage) EgGreen else EgOutline)
                )
            }
        }
        GoldButton(
            text = if (last) "Bilow" else "Xiga",
            onClick = {
                if (last) onFinish() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) }
            },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp).padding(bottom = 16.dp),
            height = 56.dp
        )
    }
}
