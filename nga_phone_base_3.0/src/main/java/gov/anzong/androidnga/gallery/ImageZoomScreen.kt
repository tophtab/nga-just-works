package gov.anzong.androidnga.gallery

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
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
        AlertDialog(
            onDismissRequest = onDismissDownloadAll,
            text = { Text(text = stringResource(R.string.miuix_remaining_download_all_question)) },
            confirmButton = {
                TextButton(onClick = onConfirmDownloadAll) {
                    Text(text = stringResource(android.R.string.ok))
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDownloadAll) {
                    Text(text = stringResource(android.R.string.cancel))
                }
            },
        )
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (uiState.urls.isNotEmpty()) {
            ImageZoomPager(
                urls = uiState.urls,
                initialIndex = initialIndex,
                onPageSelected = onPageSelected,
            )
        }
    }
}
