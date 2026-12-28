package com.finmax.data

import com.finmax.data.NoteBlock.Kind.*
import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

class MarkdownTest {
    @Test fun `release notes lose their marks and keep their meaning`() {
        val notes = Markdown.parse(
            """
            Alpha release of finmax.

            ### What's new
            - **Motion:** pages grow out of the card
              you tapped
            - Turn on `Settings` or [read more](https://example.com/a_b)
            1. Numbered

            ```
            https://example.com/x.apk
            ```
            """.trimIndent(),
        )
        assertEquals(listOf(TEXT, HEADING, BULLET, BULLET, BULLET, CODE), notes.map { it.kind })
        assertEquals("What's new", notes[1].text)
        assertEquals(Span("Motion:", bold = true), notes[2].spans.first())
        assertEquals("Motion: pages grow out of the card you tapped", notes[2].text)
        assertEquals("Turn on Settings or read more", notes[3].text)
        assertEquals("https://example.com/x.apk", notes[5].text)
        assertTrue(notes.none { b -> listOf("#", "**", "](", "`").any { it in b.text } })
    }

    @Test fun `stars and underscores that aren't marks stay`() {
        assertEquals("2 * 3 * 4 and snake_case_name", Markdown.parse("2 * 3 * 4 and snake_case_name").single().text)
        assertEquals("soft words", Markdown.parse("*soft* words").single().text)
    }

    @Test fun `an unfinished code block still shows`() = assertEquals(listOf(CODE), Markdown.parse("```\nabc").map { it.kind })
    @Test fun `nothing gives nothing`() = assertEquals(emptyList<NoteBlock>(), Markdown.parse("\n\n"))
}
