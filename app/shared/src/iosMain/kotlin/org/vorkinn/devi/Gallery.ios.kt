package org.vorkinn.devi

import androidx.compose.runtime.Composable

/** iOS would have to ask for permission first, which the app doesn't yet. */
@Composable internal actual fun rememberGallery(): Gallery? = null
