package com.finmax.data

/** A stretch of text in one style. */
data class Span(val text: String, val bold: Boolean = false, val code: Boolean = false)

data class NoteBlock(val kind: Kind, val spans: List<Span>) {
    enum class Kind { HEADING, BULLET, TEXT, CODE }
    val text get() = spans.joinToString("") { it.text }
}

/** Reads the little Markdown that release notes use: headings, bullets, bold, code and links. */
object Markdown {
    private val heading = Regex("^#{1,6}\\s+(.*?)\\s*#*$")
    private val bullet = Regex("^(?:[-*+]|\\d+[.)])\\s+(.*)$")
    private val image = Regex("!\\[[^]]*]\\([^)]*\\)")
    private val link = Regex("\\[([^]]*)]\\([^)]*\\)")
    private val inline = Regex("\\*\\*(.+?)\\*\\*|__(.+?)__|`([^`]+)`|(?<![\\w*])\\*([^*\\s](?:[^*]*[^*\\s])?)\\*(?![\\w*])")

    fun parse(source: String): List<NoteBlock> {
        val out = mutableListOf<NoteBlock>()
        val lines = mutableListOf<String>()
        var kind = NoteBlock.Kind.TEXT
        fun flush() {
            if (lines.isNotEmpty()) spans(lines.joinToString(" ")).takeIf { it.isNotEmpty() }?.let { out += NoteBlock(kind, it) }
            lines.clear()
            kind = NoteBlock.Kind.TEXT
        }
        var code: MutableList<String>? = null
        for (raw in source.lines()) {
            val line = raw.trim()
            if (line.startsWith("```")) {
                val block = code
                if (block == null) { flush(); code = mutableListOf() } else {
                    if (block.isNotEmpty()) out += NoteBlock(NoteBlock.Kind.CODE, listOf(Span(block.joinToString("\n"), code = true)))
                    code = null
                }
                continue
            }
            code?.let { it += raw.trimEnd(); continue }
            val head = heading.find(line)
            val item = bullet.find(line)
            when {
                line.isEmpty() || line.all { it == '-' } || line.all { it == '*' } -> flush()
                head != null -> { flush(); kind = NoteBlock.Kind.HEADING; lines += head.groupValues[1]; flush() }
                item != null -> { flush(); kind = NoteBlock.Kind.BULLET; lines += item.groupValues[1] }
                else -> lines += line.removePrefix("> ")
            }
        }
        code?.takeIf { it.isNotEmpty() }?.let { out += NoteBlock(NoteBlock.Kind.CODE, listOf(Span(it.joinToString("\n"), code = true))) }
        flush()
        return out
    }

    private fun spans(source: String): List<Span> {
        val s = source.replace(image, "").replace(link, "$1").trim()
        val out = mutableListOf<Span>()
        var at = 0
        for (m in inline.findAll(s)) {
            if (m.range.first > at) out += Span(s.substring(at, m.range.first))
            val (bold, under, code, italic) = m.destructured
            out += if (code.isNotEmpty()) Span(code, code = true) else Span(bold + under + italic, bold = italic.isEmpty())
            at = m.range.last + 1
        }
        if (at < s.length) out += Span(s.substring(at))
        return out
    }
}
