package org.vorkinn.devi

import androidx.compose.runtime.Composable

/** Does nothing, as iOS doesn't let one app have another connect without switching to it. */
@Composable internal actual fun rememberTailnet(): Tailnet = Tailnet {}
