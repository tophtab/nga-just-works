package gov.anzong.androidnga.gallery

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.justwen.androidnga.ui.compose.miuix.MiuixConfirmationDialog
import com.justwen.androidnga.ui.compose.miuix.MiuixLoading
import com.justwen.androidnga.ui.compose.miuix.MiuixPageBox
import com.justwen.androidnga.ui.compose.miuix.MiuixPageContent
import gov.anzong.androidnga.R

@Composable
fun MiuixImageZoomScreen(
    page: MiuixPageContent,
    uiState: ImageZoomUiState,
    initialIndex: Int,
    onPageSelected: (Int) -> Unit,
    onImageSettled: () -> Unit,
    onConfirmDownloadAll: () -> Unit,
    onDismissDownloadAll: () -> Unit,
) {
    MiuixConfirmationDialog(
        show = uiState.showDownloadAllDialog,
        title = null,
        message = stringResource(R.string.miuix_remaining_download_all_question),
        confirmText = stringResource(android.R.string.ok),
        cancelText = stringResource(android.R.string.cancel),
        onConfirm = onConfirmDownloadAll,
        onNegative = onDismissDownloadAll,
        onCancel = onDismissDownloadAll,
        emphasizeMessage = true,
    )

    MiuixPageBox(page.padding) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (uiState.urls.isNotEmpty()) {
                ImageZoomPager(
                    urls = uiState.urls,
                    initialIndex = initialIndex,
                    onPageSelected = onPageSelected,
                    onImageSettled = onImageSettled,
                )
            }
            if (uiState.isLoading) {
                MiuixLoading(modifier = Modifier.align(Alignment.Center))
            }
        }
    }
}
