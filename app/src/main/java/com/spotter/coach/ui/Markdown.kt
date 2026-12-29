package com.spotter.coach.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp

/** The parts of a text that the coach writes: headings, lists, tables, code. */
sealed interface Md { data class Head(val text: String, val level: Int) : Md; data class Para(val text: String) : Md; data class Item(val text: String, val mark: String, val depth: Int) : Md; data class Code(val text: String) : Md; data class Quote(val text: String) : Md; data class Table(val rows: List<List<String>>) : Md; data object Rule : Md }

object Markdown {
    private val bullet = Regex("^(\\s*)[-*•]\\s+(.*)"); private val number = Regex("^(\\s*)(\\d{1,2})[.)]\\s+(.*)"); private val line = Regex("^\\s*\\|?\\s*:?-+:?\\s*(\\|\\s*:?-+:?\\s*)*\\|?\\s*$")
    fun parse(s: String): List<Md> {
        val out = ArrayList<Md>(); val l = s.replace("\r", "").split('\n'); val para = StringBuilder(); var i = 0
        fun flush() { if (para.isNotBlank()) out += Md.Para(para.toString().trim()); para.clear() }
        while (i < l.size) {
            val x = l[i]; val t = x.trim()
            when {
                t.startsWith("```") -> { flush(); val b = StringBuilder(); i++; while (i < l.size && !l[i].trim().startsWith("```")) { b.appendLine(l[i]); i++ }; out += Md.Code(b.toString().trimEnd()) }
                t.isEmpty() -> flush()
                t.startsWith("#") && t.trimStart('#').startsWith(" ") -> { flush(); out += Md.Head(t.trimStart('#').trim(), t.takeWhile { it == '#' }.length) }
                t.length >= 3 && t.all { it == '-' || it == '*' || it == '_' } -> { flush(); out += Md.Rule }
                t.startsWith(">") -> { flush(); out += Md.Quote(t.trimStart('>', ' ')) }
                t.startsWith("|") && i + 1 < l.size && line.matches(l[i + 1]) -> { flush(); val r = ArrayList<List<String>>(); r += cells(t); i += 2; while (i < l.size && l[i].trim().startsWith("|")) { r += cells(l[i].trim()); i++ }; i--; out += Md.Table(r) }
                bullet.matches(x) -> { flush(); val m = bullet.find(x)!!; out += Md.Item(m.groupValues[2], "•", m.groupValues[1].length / 2) }
                number.matches(x) -> { flush(); val m = number.find(x)!!; out += Md.Item(m.groupValues[3], m.groupValues[2] + ".", m.groupValues[1].length / 2) }
                else -> { if (para.isNotEmpty()) para.append('\n'); para.append(x.trimEnd()) }
            }; i++
        }; flush(); return out
    }
    private fun cells(s: String) = s.trim().trim('|').split('|').map { it.trim() }
    /** **bold**, *italic*, `code` and [links](https://...). Unfinished marks at the end of a live answer are hidden. */
    fun inline(s: String, ink: androidx.compose.ui.graphics.Color, code: androidx.compose.ui.graphics.Color): AnnotatedString = buildAnnotatedString {
        var i = 0
        while (i < s.length) {
            val c = s[i]
            fun span(mark: String, style: SpanStyle): Boolean { if (!s.startsWith(mark, i)) return false; val e = s.indexOf(mark, i + mark.length); if (e < 0) { if (mark == "**") { i += 2; return true }; return false }; if (e == i + mark.length || mark == "*" && s[i + 1] == ' ') return false; withStyle(style) { append(inline(s.substring(i + mark.length, e), ink, code)) }; i = e + mark.length; return true }
            if (c == '*' && (span("**", SpanStyle(fontWeight = FontWeight.Bold)) || span("*", SpanStyle(fontStyle = FontStyle.Italic)))) continue
            if (c == '_' && (i == 0 || !s[i - 1].isLetterOrDigit()) && span("_", SpanStyle(fontStyle = FontStyle.Italic))) continue
            if (c == '`') { val e = s.indexOf('`', i + 1); if (e > i) { withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = code)) { append(s.substring(i + 1, e)) }; i = e + 1; continue } }
            if (c == '[') { val e = s.indexOf("](", i); val f = if (e > 0) s.indexOf(')', e) else -1; if (e > i && f > e && s.startsWith("http", e + 2)) { withLink(LinkAnnotation.Url(s.substring(e + 2, f), TextLinkStyles(SpanStyle(color = ink, textDecoration = TextDecoration.Underline)))) { append(s.substring(i + 1, e)) }; i = f + 1; continue } }
            append(c); i++
        }
    }
}

@Composable fun MdText(text: String, modifier: Modifier = Modifier) {
    val parts = remember(text) { Markdown.parse(text) }; val ink = Ink; val chip = veil(.10f)
    SelectionContainer(modifier) { Column(verticalArrangement = Arrangement.spacedBy(9.dp)) { parts.forEach { p -> when (p) {
        is Md.Head -> Text(remember(p, ink) { Markdown.inline(p.text, ink, chip) }, Modifier.padding(top = 4.dp), ink, style = if (p.level <= 2) T.h else T.strong)
        is Md.Para -> Text(remember(p, ink) { Markdown.inline(p.text, ink, chip) }, color = ink, style = T.body)
        is Md.Item -> Row(Modifier.padding(start = (p.depth * 16).dp)) { Txt(p.mark, T.body, Soft, Modifier.widthIn(min = if (p.mark == "•") 16.dp else 24.dp)); Text(remember(p, ink) { Markdown.inline(p.text, ink, chip) }, Modifier.weight(1f), ink, style = T.body) }
        is Md.Quote -> Row(Modifier.height(IntrinsicSize.Min)) { Box(Modifier.width(3.dp).fillMaxHeight().clip(CircleShape).background(veil(.35f))); Spacer(Modifier.width(12.dp)); Text(remember(p, ink) { Markdown.inline(p.text, ink, chip) }, color = Soft, style = T.body) }
        is Md.Code -> Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(veil(.08f)).horizontalScroll(rememberScrollState()).padding(14.dp)) { Text(p.text, color = ink, style = T.code) }
        is Md.Table -> Grid(p.rows.first(), p.rows.drop(1))
        Md.Rule -> Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(veil(.14f)))
    } } } }
}

/** A quiet table. Wide tables can be moved sideways. */
@Composable fun Grid(head: List<String>, rows: List<List<String>>) {
    val n = maxOf(head.size, rows.maxOfOrNull { it.size } ?: 0); if (n == 0) return; val ink = Ink; val chip = veil(.10f); val w = List(n) { c -> (listOf(head.getOrElse(c) { "" }) + rows.map { it.getOrElse(c) { "" } }).maxOf { it.length }.coerceIn(4, 26) }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(veil(.05f)).then(if (w.sum() > 44) Modifier.horizontalScroll(rememberScrollState()).width((w.sum() * 9).dp) else Modifier)) {
        (listOf(head) + rows).forEachIndexed { i, r -> if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(veil(.08f))); Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) { for (c in 0 until n) Text(Markdown.inline(r.getOrElse(c) { "" }, ink, chip), Modifier.weight(w[c].toFloat()).padding(end = 8.dp), if (i == 0) Soft else ink, style = if (i == 0) T.tiny else T.small) } }
    }
}
