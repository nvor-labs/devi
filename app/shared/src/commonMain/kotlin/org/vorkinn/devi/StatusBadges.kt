package org.vorkinn.devi

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

internal val GOOD_COLOR = Color(0xFF2DA44E)
internal val WARNING_COLOR = Color(0xFFD4A72C)
internal val BAD_COLOR = Color(0xFFCF222E)
internal val NEUTRAL_COLOR = Color(0xFF8C959F)

/** @param description what the colour means, for those who can't see it */
@Composable
internal fun StatusDot(color: Color, description: String, modifier: Modifier = Modifier) {
    Box(modifier.size(10.dp).background(color, CircleShape).semantics { contentDescription = description })
}

@Composable
internal fun Badge(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.labelMedium)
}

/** A badge which stands out from the others, for what needs a look. */
@Composable
internal fun AlertBadge(text: String, severe: Boolean, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier
            .background(if (severe) BAD_COLOR else WARNING_COLOR, CircleShape)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        color = if (severe) Color.White else Color.Black,
        style = MaterialTheme.typography.labelMedium,
    )
}
