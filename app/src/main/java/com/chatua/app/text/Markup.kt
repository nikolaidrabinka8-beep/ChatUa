package com.chatua.app.text

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle

/**
 * Лёгкая разметка в тексте сообщений (хранится обычным текстом, поэтому видна всем клиентам):
 * **жирный**, __курсив__, ~~зачёркнутый~~, `код`, ```блок кода``` и ссылки.
 */
object Markup {
    private val urlRegex = Regex("(?:https?://|www\\.)[^\\s<>\"]+", RegexOption.IGNORE_CASE)
    private val marks = listOf(
        "**" to SpanStyle(fontWeight = FontWeight.Bold),
        "__" to SpanStyle(fontStyle = FontStyle.Italic),
        "~~" to SpanStyle(textDecoration = TextDecoration.LineThrough),
    )

    /** Первая ссылка в тексте (для предпросмотра) или null. */
    fun firstUrl(text: String): String? = urlRegex.find(text)?.let { normalizeUrl(trimUrl(it.value)) }

    private fun trimUrl(raw: String): String = raw.trimEnd('.', ',', '!', '?', ')', ';', ':', '*', '_', '~')
    private fun normalizeUrl(u: String): String = if (u.startsWith("www.", true)) "https://$u" else u

    /** Текст без знаков разметки — для списка чатов и уведомлений. */
    fun strip(text: String): String = render(text, Color.Unspecified, Color.Unspecified).text

    private val mentionRegex = Regex("@[A-Za-z0-9_]{3,32}")

    fun render(text: String, linkColor: Color, codeBackground: Color): AnnotatedString {
        val code = SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground)
        val link = TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))
        val mention = SpanStyle(color = linkColor, fontWeight = FontWeight.SemiBold)
        return AnnotatedString.Builder().apply { build(this, text, code, link, mention) }.toAnnotatedString()
    }

    private fun build(b: AnnotatedString.Builder, s: String, code: SpanStyle, link: TextLinkStyles, mention: SpanStyle) {
        var i = 0
        outer@ while (i < s.length) {
            if (s.startsWith("```", i)) {
                val e = s.indexOf("```", i + 3)
                if (e > i + 3) {
                    b.withStyle(code) { append(s.substring(i + 3, e).trim('\n')) }
                    i = e + 3
                    continue
                }
            }
            if (s[i] == '`') {
                val e = s.indexOf('`', i + 1)
                if (e > i + 1) {
                    b.withStyle(code) { append(s.substring(i + 1, e)) }
                    i = e + 1
                    continue
                }
            }
            if (s[i] == '@' && (i == 0 || !s[i - 1].isLetterOrDigit())) {
                val m = mentionRegex.find(s, i)
                if (m != null && m.range.first == i) {
                    b.withStyle(mention) { append(m.value) }
                    i += m.value.length
                    continue
                }
            }
            if (s[i] == 'h' || s[i] == 'H' || s[i] == 'w' || s[i] == 'W') {
                val m = urlRegex.find(s, i)
                if (m != null && m.range.first == i) {
                    val shown = trimUrl(m.value)
                    if (shown.length > 4) {
                        b.withLink(LinkAnnotation.Url(normalizeUrl(shown), link)) { append(shown) }
                        i += shown.length
                        continue
                    }
                }
            }
            for ((marker, style) in marks) {
                if (s.startsWith(marker, i)) {
                    val e = s.indexOf(marker, i + 2)
                    if (e > i + 2) {
                        b.withStyle(style) { build(b, s.substring(i + 2, e), code, link, mention) }
                        i = e + 2
                        continue@outer
                    }
                }
            }
            b.append(s[i])
            i++
        }
    }
}
