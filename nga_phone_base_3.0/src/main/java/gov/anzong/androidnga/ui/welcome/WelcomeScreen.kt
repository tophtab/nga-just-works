package gov.anzong.androidnga.ui.welcome

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.justwen.androidnga.ui.compose.classic.ClassicTheme
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import com.justwen.androidnga.ui.compose.expressive.ExpressiveTheme
import com.justwen.androidnga.ui.compose.miuix.NgaMiuixTheme
import gov.anzong.androidnga.R
import gov.anzong.androidnga.ui.miuix.MiuixSizeSettingsContent
import gov.anzong.androidnga.ui.settings.ClassicSizeSettingsScreen
import gov.anzong.androidnga.ui.settings.DarkModeOption
import sp.phone.common.Constants
import sp.phone.common.PhoneConfiguration
import sp.phone.ui.fragment.sizeSettingsItems
import top.yukonga.miuix.kmp.basic.Scaffold

@Composable
internal fun WelcomeScreen(flow: WelcomeFlow) {
    val draft = flow.draft
    val page = flow.page
    val configuration = LocalConfiguration.current
    val dark = when (draft.mode) {
        DarkModeOption.DARK -> true
        DarkModeOption.LIGHT -> false
        else -> configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    }
    val view = LocalView.current
    val window = LocalActivity.current?.window
    LaunchedEffect(flow) { flow.markShown() }
    BackHandler(enabled = page > 0 || flow.saving) { flow.back() }
    WelcomePages(page, draft.motionStyle) { step, interactive ->
        WelcomePage(flow, step, dark, interactive)
    }
    // The destination owns the system bars, never whichever page happens to draw last.
    SideEffect {
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark && (page < 2 || draft.style != Constants.UI_STYLE_CLASSIC)
            controller.isAppearanceLightNavigationBars = !dark
        }
    }
}

@Composable
private fun WelcomePage(flow: WelcomeFlow, page: Int, dark: Boolean, interactive: Boolean) {
    val draft = flow.draft
    val style = if (page < 2) Constants.UI_STYLE_MIUIX else draft.style
    val classic = style == Constants.UI_STYLE_CLASSIC
    val miuix = style == Constants.UI_STYLE_MIUIX
    val body: @Composable () -> Unit = {
        val colors = MaterialTheme.colorScheme
        val background = if (classic) LocalClassicColors.current.windowBackground else colors.background
        val toolbar = if (classic) LocalClassicColors.current.primary else background
        val intro = Brush.verticalGradient(
            if (dark) listOf(Color(0xFF0F203B), Color(0xFF194885), Color(0xFF080D17))
            else listOf(Color(0xFFE7F3FF), Color(0xFFBCDEFF), Color(0xFFF8FBFF)),
        )
        val surface = if (page == 0) Modifier.background(intro) else Modifier.background(background)
        Box(Modifier.fillMaxSize().then(surface), contentAlignment = Alignment.TopCenter) {
            if (classic) Box(Modifier.fillMaxWidth().background(toolbar).windowInsetsPadding(WindowInsets.statusBars))
            Column(
                Modifier.windowInsetsPadding(WindowInsets.safeDrawing).widthIn(max = 560.dp)
                    .fillMaxSize().testTag("welcome_page_$page")
                    .then(if (interactive) Modifier else Modifier.clearAndSetSemantics {}),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (page != 0) {
                    val title = when (page) {
                        1 -> R.string.welcome_appearance
                        2 -> R.string.welcome_sizes
                        else -> R.string.welcome_habits
                    }
                    val backLabel = stringResource(R.string.welcome_back)
                    val ink = if (classic) Color.White else colors.onBackground
                    Row(Modifier.fillMaxWidth().background(toolbar).padding(start = 6.dp, end = 18.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { if (interactive && flow.page == page) flow.back() }, enabled = !flow.saving,
                            modifier = Modifier.semantics { contentDescription = backLabel }) {
                            Text("←", color = ink, fontSize = 25.sp)
                        }
                        Text(stringResource(title), color = ink, fontSize = if (classic) 20.sp else 23.sp,
                            fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f).padding(start = 3.dp))
                        ProgressDots(page, if (classic) Color.White else colors.primary, ink)
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (page) {
                        0 -> WelcomeIntro()
                        1 -> WelcomeAppearance(draft, dark)
                        2 -> WelcomeSizes(draft, miuix)
                        3 -> WelcomeHabits(flow, style)
                    }
                }
                if (page == 0) ProgressDots(0, colors.primary, colors.onBackground)
                Button(
                    onClick = {
                        if (interactive && flow.page == page) {
                            if (page == 3) flow.enter(false) else flow.next()
                        }
                    },
                    enabled = !flow.saving && !flow.entered,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = if (classic) 16.dp else 24.dp)
                        .padding(top = if (page == 0) 20.dp else 8.dp, bottom = if (page == 0) 2.dp else 10.dp)
                        .heightIn(min = 50.dp).testTag("welcome_primary"),
                    shape = if (classic) RoundedCornerShape(5.dp) else CircleShape,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                ) {
                    val label = when (page) {
                        0 -> R.string.welcome_start
                        3 -> R.string.welcome_enter
                        else -> R.string.welcome_continue
                    }
                    Text(stringResource(label), fontSize = 17.sp, fontWeight = FontWeight.Medium)
                    if (page == 0) Text("  →", fontSize = 20.sp)
                }
                if (page == 0) {
                    TextButton(onClick = { if (interactive && flow.page == 0) flow.enter(true) }, enabled = !flow.entered,
                        modifier = Modifier.padding(bottom = 8.dp).testTag("welcome_skip")) {
                        Text(stringResource(R.string.welcome_skip), color = colors.onSurfaceVariant, fontSize = 15.sp)
                    }
                }
            }
        }
    }
    when (style) {
        Constants.UI_STYLE_MIUIX -> NgaMiuixTheme(glassControls = draft.glass, previewDark = dark) {
            Scaffold { _ -> body() }
        }
        Constants.UI_STYLE_EXPRESSIVE -> ExpressiveTheme(
            previewDark = dark, presetKey = draft.preset, dynamicColor = draft.dynamic, content = body,
        )
        else -> ClassicTheme(darkTheme = dark, previewIndex = draft.color, content = body)
    }
}

@Composable
private fun ProgressDots(page: Int, active: Color, inactive: Color) {
    val label = stringResource(R.string.welcome_progress, page + 1)
    Row(Modifier.height(20.dp).semantics { contentDescription = label },
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(4) { index ->
            val selected = page == index
            Spacer(Modifier.size(if (selected) 21.dp else 6.dp, 6.dp)
                .background(if (selected) active else inactive.copy(alpha = 0.23f), CircleShape))
        }
    }
}

@Composable
private fun WelcomeIntro() {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Image(painterResource(R.drawable.welcome_hero), contentDescription = null,
            modifier = Modifier.widthIn(max = 350.dp).fillMaxWidth().aspectRatio(1080f / 1014f))
        Text(stringResource(R.string.welcome_title), color = colors.onBackground, fontSize = 22.sp)
        Text(stringResource(R.string.app_name), color = colors.onBackground,
            fontSize = 34.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 5.dp, bottom = 26.dp))
    }
}

@Composable
private fun WelcomeSizes(draft: WelcomeDraft, miuix: Boolean) {
    val context = LocalContext.current
    val items = remember(context, draft) {
        context.sizeSettingsItems(PhoneConfiguration.getInstance(), draft.sizes) { option, value ->
            draft.sizes[option] = value
        }
    }
    if (miuix) MiuixSizeSettingsContent(items, contentPadding = PaddingValues(bottom = 12.dp))
    else ClassicSizeSettingsScreen(items)
}
