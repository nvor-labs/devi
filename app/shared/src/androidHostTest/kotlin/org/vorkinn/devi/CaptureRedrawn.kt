package org.vorkinn.devi

import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage

/**
 * The pixels of what the node looks like.
 *
 * Robolectric now and then renders an empty window although Compose has drawn it, and keeps doing so until the window
 * is drawn again. [captureToImage] has it drawn again first, but not on Robolectric.
 */
fun SemanticsNodeInteraction.captureRedrawn(): PixelMap {
    (fetchSemanticsNode().root as ViewRootForTest).view.rootView.invalidate()
    return captureToImage().toPixelMap()
}
