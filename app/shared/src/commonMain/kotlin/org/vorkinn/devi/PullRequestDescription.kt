package org.vorkinn.devi

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mikepenz.markdown.compose.components.MarkdownComponentModel
import com.mikepenz.markdown.compose.components.markdownComponents
import com.mikepenz.markdown.compose.elements.MarkdownTable
import com.mikepenz.markdown.compose.elements.MarkdownTableHeader
import com.mikepenz.markdown.compose.elements.MarkdownTableRow
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.elements.MarkdownCheckBox
import com.mikepenz.markdown.m3.markdownTypography
import com.mikepenz.markdown.model.MarkdownTypography
import com.mikepenz.markdown.model.markdownAnnotator
import com.mikepenz.markdown.model.markdownAnnotatorConfig
import com.mikepenz.markdown.model.markdownPadding
import com.mikepenz.markdown.model.rememberMarkdownState
import com.mikepenz.markdown.utils.resolveImageAlt
import com.mikepenz.markdown.utils.resolveImageLink
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.ast.getTextInNode

private val HTML_COMMENT = Regex("<!--[\\s\\S]*?-->")
private val HTML_TAG = Regex("</?[a-zA-Z][^>]*>")

private val COMPONENTS =
    markdownComponents(
        checkbox = { MarkdownCheckBox(it.content, it.node, it.typography.text) },
        table = { WrappingTable(it) },
        custom = { type, model -> if (type == MarkdownElementTypes.HTML_BLOCK) HtmlText(model) },
    )

/** The description of a pull request, formatted from the Markdown in [body] as GitHub does. */
@Composable
internal fun PullRequestDescription(body: String, modifier: Modifier = Modifier) {
    val typography = descriptionTypography()
    Markdown(
        // Shows the old description until a changed one has been parsed.
        rememberMarkdownState(body, retainState = true),
        typography = typography,
        modifier = modifier.fillMaxWidth(),
        padding = markdownPadding(block = 4.dp),
        annotator = remember(typography.textLink) { descriptionAnnotator(typography.textLink) },
        components = COMPONENTS,
        error = { Text(body, it) },
    )
}

/** Text as large as the rest of the screen's, and headings smaller than the pull request's title. */
@Composable
private fun descriptionTypography(): MarkdownTypography {
    val text = MaterialTheme.typography.bodyMedium
    val heading = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
    return markdownTypography(
        h1 = heading.copy(fontSize = 20.sp),
        h2 = heading.copy(fontSize = 18.sp),
        h3 = heading,
        h4 = heading,
        h5 = heading,
        h6 = heading,
        text = text,
        paragraph = text,
        ordered = text,
        bullet = text,
        list = text,
        textLink =
            TextLinkStyles(
                SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline)
            ),
        alertTitle = text.copy(fontWeight = FontWeight.Bold),
    )
}

/** Breaks lines where the author did, and shows an image as its alt text, linked to the image. */
private fun descriptionAnnotator(linkStyles: TextLinkStyles) =
    markdownAnnotator(markdownAnnotatorConfig(eolAsNewLine = true)) { content, node ->
        if (node.type != MarkdownElementTypes.IMAGE) return@markdownAnnotator false
        val alt = node.resolveImageAlt(content) ?: "Image"
        val url = node.resolveImageLink(content, referenceLinkHandler = null)
        if (url == null || node.isInLink()) append(alt)
        else withLink(LinkAnnotation.Url(url, linkStyles)) { append(alt) }
        true
    }

private fun ASTNode.isInLink() =
    generateSequence(parent) { it.parent }.any { it.type == MarkdownElementTypes.LINK_TEXT }

/** A table whose cells wrap, as the library's own cuts them off after one line. */
@Composable
private fun WrappingTable(model: MarkdownComponentModel) {
    MarkdownTable(
        model.content,
        model.node,
        model.typography.table,
        headerBlock = { content, header, width, style ->
            MarkdownTableHeader(content, header, width, style, maxLines = Int.MAX_VALUE)
        },
        rowBlock = { content, row, width, style ->
            MarkdownTableRow(content, row, width, style, maxLines = Int.MAX_VALUE)
        },
    )
}

/** What a block of HTML says, without its tags and comments. The library leaves such blocks out altogether. */
@Composable
private fun HtmlText(model: MarkdownComponentModel) {
    val text =
        remember(model) {
            model.node
                .getTextInNode(model.content)
                .replace(HTML_COMMENT, "")
                .replace(HTML_TAG, "")
                .lines()
                .map(String::trim)
                .filter(String::isNotEmpty)
                .joinToString("\n")
        }
    if (text.isNotEmpty()) Text(text, style = model.typography.text)
}
