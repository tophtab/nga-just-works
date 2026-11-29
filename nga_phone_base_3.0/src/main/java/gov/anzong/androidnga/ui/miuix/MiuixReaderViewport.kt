package gov.anzong.androidnga.ui.miuix

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds

/**
 * AndroidView deliberately does not clip its native draw. Bound the whole reader
 * viewport, not each potentially very tall WebView, so Chromium image invalidations
 * cannot repaint the toolbar/next page through the Compose backdrop recording.
 * Keeps hardware rendering, the existing DOM, image requests and recycle ownership.
 */
internal fun Modifier.readerContentViewport(): Modifier = clipToBounds()
