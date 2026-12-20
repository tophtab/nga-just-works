package gov.anzong.androidnga.activity.compose.drawer

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import gov.anzong.androidnga.R
import gov.anzong.androidnga.Utils
import gov.anzong.androidnga.core.ast.ForumAstParser
import gov.anzong.androidnga.core.data.HtmlData
import gov.anzong.androidnga.ui.profile.rememberProfileSignatureCallbacks
import gov.anzong.androidnga.ui.reader.body.PostDocumentRenderer
import gov.anzong.androidnga.ui.reader.body.rememberMiuixPostBodyTokens
import sp.phone.common.PhoneConfiguration
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun MiuixMyProfileSignature(signature: String, canNavigate: () -> Boolean) {
    val displaySignature = signature.takeIf { it.isNotBlank() && it != "N/A" } ?: "无签名"
    val document = remember(displaySignature) {
        val htmlData = runCatching { HtmlData.create(displaySignature, Utils.getNGAHost()) }.getOrNull()
        ForumAstParser.parse(displaySignature, htmlData = htmlData)
    }
    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val tokens = rememberMiuixPostBodyTokens(fontSizeSp = 14f, isDark = isDark)
    val showImages = remember {
        runCatching { PhoneConfiguration.getInstance().isImageLoadEnabled() }.getOrDefault(true)
    }
    val callbacks = rememberProfileSignatureCallbacks(canNavigate)
    val borderColor = colorResource(R.color.miuix_divider_line)

    key(displaySignature) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                .padding(8.dp),
        ) {
            PostDocumentRenderer(
                document = document,
                tokens = tokens,
                showImages = showImages,
                callbacks = callbacks,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
