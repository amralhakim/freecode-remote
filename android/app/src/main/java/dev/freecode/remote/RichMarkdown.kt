package dev.freecode.remote

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class Bullet(val text: String) : MdBlock
    data class Numbered(val index: String, val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Code(val lang: String, val code: String) : MdBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MdBlock
    data object Rule : MdBlock
}

fun parseMarkdownBlocks(raw: String): List<MdBlock> {
    val lines = raw.replace("\r\n", "\n").split("\n")
    val out = mutableListOf<MdBlock>()
    var i = 0
    while (i < lines.size) {
        val line = lines[i]
        val trimmed = line.trim()
        when {
            trimmed.isEmpty() -> i++
            trimmed.startsWith("```") -> {
                val lang = trimmed.removePrefix("```").trim()
                val buf = mutableListOf<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    buf += lines[i++]
                }
                if (i < lines.size) i++
                out += MdBlock.Code(lang, buf.joinToString("\n"))
            }
            trimmed == "---" || trimmed == "***" -> {
                out += MdBlock.Rule
                i++
            }
            trimmed.startsWith("|") &&
                i + 1 < lines.size &&
                lines[i + 1].trim().matches(Regex("""^\|?[\s:\-|]+\|?$""")) &&
                lines[i + 1].contains("-") -> {
                fun splitRow(s: String) = s.trim().trim('|').split('|').map { it.trim() }
                val headers = splitRow(trimmed)
                i += 2
                val rows = mutableListOf<List<String>>()
                while (i < lines.size && lines[i].trim().startsWith("|")) {
                    rows += splitRow(lines[i++])
                }
                out += MdBlock.Table(headers, rows)
            }
            trimmed.startsWith("### ") -> {
                out += MdBlock.Heading(3, trimmed.removePrefix("### "))
                i++
            }
            trimmed.startsWith("## ") -> {
                out += MdBlock.Heading(2, trimmed.removePrefix("## "))
                i++
            }
            trimmed.startsWith("# ") -> {
                out += MdBlock.Heading(1, trimmed.removePrefix("# "))
                i++
            }
            trimmed.startsWith("> ") -> {
                out += MdBlock.Quote(trimmed.removePrefix("> "))
                i++
            }
            trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                out += MdBlock.Bullet(trimmed.drop(2))
                i++
            }
            Regex("""^(\d+)\.\s+(.*)$""").matches(trimmed) -> {
                val m = Regex("""^(\d+)\.\s+(.*)$""").find(trimmed)!!
                out += MdBlock.Numbered(m.groupValues[1], m.groupValues[2])
                i++
            }
            else -> {
                val para = mutableListOf(trimmed)
                i++
                while (i < lines.size) {
                    val nxt = lines[i].trim()
                    if (
                        nxt.isEmpty() ||
                            nxt.startsWith("```") ||
                            nxt.startsWith("#") ||
                            nxt.startsWith("- ") ||
                            nxt.startsWith("* ") ||
                            nxt.startsWith("> ") ||
                            nxt.startsWith("|") ||
                            nxt == "---" ||
                            Regex("""^\d+\.\s+""").containsMatchIn(nxt)
                    ) break
                    para += nxt
                    i++
                }
                out += MdBlock.Paragraph(para.joinToString(" "))
            }
        }
    }
    return out
}

fun formatInlineRich(raw: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < raw.length) {
        when {
            raw.startsWith("**", i) -> {
                val end = raw.indexOf("**", i + 2)
                if (end > i + 2 && !raw.substring(i + 2, end).contains('\n')) {
                    withStyle(SpanStyle(fontWeight = FontWeight.SemiBold, color = AppColors.Text)) {
                        append(raw.substring(i + 2, end))
                    }
                    i = end + 2
                } else append(raw[i++])
            }
            raw[i] == '`' -> {
                val end = raw.indexOf('`', i + 1)
                val inner = if (end > i + 1) raw.substring(i + 1, end) else ""
                if (
                    end > i + 1 &&
                        !inner.contains('\n') &&
                        inner.length <= 96 &&
                        !inner.startsWith(" ") &&
                        !inner.endsWith(" ")
                ) {
                    withStyle(
                        SpanStyle(
                            fontFamily = AppType.Mono,
                            fontSize = 14.sp,
                            background = AppColors.Raised,
                            color = AppColors.Text,
                        )
                    ) {
                        append(inner)
                    }
                    i = end + 1
                } else append(raw[i++])
            }
            raw[i] == '*' && i + 1 < raw.length && raw[i + 1] != ' ' -> {
                val end = raw.indexOf('*', i + 1)
                if (
                    end > i + 1 &&
                        !raw.substring(i + 1, end).contains('\n') &&
                        !raw[end - 1].isWhitespace()
                ) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = AppColors.Text)) {
                        append(raw.substring(i + 1, end))
                    }
                    i = end + 1
                } else append(raw[i++])
            }
            else -> append(raw[i++])
        }
    }
}

@Composable
fun RichMarkdown(text: String, onCopy: (String) -> Unit) {
    val blocks = remember(text) { parseMarkdownBlocks(text) }
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.Md)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    Text(
                        text = formatInlineRich(block.text),
                        fontSize =
                            when (block.level) {
                                1 -> 20.sp
                                2 -> 18.sp
                                else -> 16.sp
                            },
                        fontWeight = FontWeight.SemiBold,
                        color = AppColors.Text,
                        lineHeight = 26.sp,
                        modifier = Modifier.padding(top = Spacing.Sm),
                    )
                }
                is MdBlock.Paragraph -> {
                    Text(
                        text = formatInlineRich(block.text),
                        style = AppType.Body,
                    )
                }
                is MdBlock.Bullet -> {
                    Row(
                        Modifier.fillMaxWidth().padding(start = Spacing.Sm),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
                    ) {
                        Text(
                            text = "•",
                            color = AppColors.Muted,
                            fontSize = 16.sp,
                            lineHeight = 24.sp,
                        )
                        Text(
                            text = formatInlineRich(block.text),
                            style = AppType.Body,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                is MdBlock.Numbered -> {
                    Row(
                        Modifier.fillMaxWidth().padding(start = Spacing.Xs),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                    ) {
                        Text(
                            text = "${block.index}.",
                            fontSize = 15.sp,
                            fontFamily = AppType.Mono,
                            color = AppColors.Muted,
                            lineHeight = 24.sp,
                        )
                        Text(
                            text = formatInlineRich(block.text),
                            style = AppType.Body,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                is MdBlock.Quote -> {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = Spacing.Xs),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.Md),
                    ) {
                        Box(
                            Modifier
                                .width(3.dp)
                                .heightIn(min = 24.dp)
                                .background(AppColors.Border)
                        )
                        Text(
                            text = formatInlineRich(block.text),
                            style = AppType.BodySecondary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                is MdBlock.Rule -> {
                    HorizontalDivider(
                        color = AppColors.Border,
                        thickness = 1.dp,
                        modifier = Modifier.padding(vertical = Spacing.Xs),
                    )
                }
                is MdBlock.Code -> {
                    var copied by remember { mutableStateOf(false) }
                    val scope = rememberCoroutineScope()
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(ControlShape)
                            .background(AppColors.Surface),
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .background(AppColors.Raised)
                                .padding(start = Spacing.Lg, end = Spacing.Sm),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = block.lang.ifBlank { "code" },
                                style = AppType.CodeSmall,
                                color = AppColors.Muted,
                                modifier = Modifier.weight(1f),
                            )
                            Row(
                                Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(ControlShape)
                                    .clickable(role = Role.Button) {
                                        onCopy(block.code)
                                        copied = true
                                        scope.launch {
                                            delay(1500)
                                            copied = false
                                        }
                                    }
                                    .padding(horizontal = Spacing.Md),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.Sm),
                            ) {
                                Icon(
                                    imageVector = if (copied) UiIcons.Check else UiIcons.Copy,
                                    contentDescription = "Copy code",
                                    tint = if (copied) AppColors.Accent else AppColors.Muted,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = if (copied) "Copied" else "Copy",
                                    style = AppType.Caption,
                                    color = if (copied) AppColors.Accent else AppColors.Muted,
                                )
                            }
                        }
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(Spacing.Lg)
                        ) {
                            Text(
                                text = block.code,
                                style = AppType.Code,
                            )
                        }
                    }
                }
                is MdBlock.Table -> {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(ControlShape)
                            .background(AppColors.Surface)
                            .horizontalScroll(rememberScrollState()),
                    ) {
                        Row(
                            Modifier
                                .background(AppColors.Raised)
                                .padding(vertical = Spacing.Md, horizontal = Spacing.Md),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.Lg),
                        ) {
                            block.headers.forEach { h ->
                                Text(
                                    text = formatInlineRich(h),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = AppColors.Muted,
                                    modifier = Modifier.widthIn(min = 96.dp, max = 220.dp),
                                )
                            }
                        }
                        HorizontalDivider(color = AppColors.Border, thickness = 1.dp)
                        block.rows.forEachIndexed { idx, row ->
                            Row(
                                Modifier.padding(vertical = Spacing.Md, horizontal = Spacing.Md),
                                horizontalArrangement = Arrangement.spacedBy(Spacing.Lg),
                            ) {
                                row.forEach { cell ->
                                    Text(
                                        text = formatInlineRich(cell),
                                        fontSize = 14.sp,
                                        color = AppColors.Text,
                                        lineHeight = 20.sp,
                                        modifier = Modifier.widthIn(min = 96.dp, max = 220.dp),
                                    )
                                }
                            }
                            if (idx < block.rows.lastIndex) {
                                HorizontalDivider(color = AppColors.Border, thickness = 1.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}
