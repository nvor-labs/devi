package org.vorkinn.devi

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.RowScope
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/**
 * A button for what matters less than a filled one. Material's own has a hairline of a border and a quiet label, which
 * on the canvas read as loose text, so this one has the outline's colour and the primary one.
 */
@Composable
internal fun DeviOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.primary),
        // Fainter while it is off, as its label is.
        border = BorderStroke(1.dp, if (enabled) colors.outline else colors.outlineVariant),
        content = content,
    )
}
