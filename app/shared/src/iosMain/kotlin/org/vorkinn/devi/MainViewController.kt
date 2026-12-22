package org.vorkinn.devi

import androidx.compose.ui.window.ComposeUIViewController

@Suppress("FunctionNaming") // Swift calls it, and it is named like the type it returns.
fun MainViewController() = ComposeUIViewController { App(DeviClient()) }
