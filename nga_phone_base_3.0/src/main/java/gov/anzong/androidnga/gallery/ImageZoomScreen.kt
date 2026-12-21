package gov.anzong.androidnga.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.justwen.androidnga.ui.compose.classic.ClassicAlertDialog
import com.justwen.androidnga.ui.compose.classic.ClassicDialogBodyText
import com.justwen.androidnga.ui.compose.classic.LocalClassicColors
import gov.anzong.androidnga.R

@Composable
fun ImageZoomScreen(
    uiState: ImageZoomUiState,
    initialIndex: Int,
    onPageSelected: (Int) -> Unit,
    onConfirmDownloadAll: () -> Unit,
    onDismissDownloadAll: () -> Unit,
) {
    if (uiState.showDownloadAllDialog) {
        ClassicAlertDialog(
            onDismissRequest = onDismissDownloadAll,
            confirmText = stringResource(android.R.string.ok),
            onConfirm = onConfirmDownloadAll,
            dismissText = stringResource(android.R.string.cancel),
            onDismiss = onDismissDownloadAll,
        ) {
            ClassicDialogBodyText(text = stringResource(R.string.miuix_remaining_download_all_question))
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(LocalClassicColors.current.windowBackground)) {
        if (uiState.urls.isNotEmpty()) {
            ImageZoomPager(
                urls = uiState.urls,
                initialIndex = initialIndex,
                onPageSelected = onPageSelected,
            )
        }
    }
}
