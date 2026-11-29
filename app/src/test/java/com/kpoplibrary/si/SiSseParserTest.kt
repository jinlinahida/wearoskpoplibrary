package com.kpoplibrary.si

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class SiSseParserTest {
    @Test
    fun `parses data events and ignores comments`() = runBlocking {
        val input = """
            : keep-alive
            data: first

            data: second
            data: line

            data: [DONE]

        """.trimIndent().byteInputStream()

        assertEquals(listOf("first", "second\nline", "[DONE]"), SiSseParser.parse(input).toList())
    }

    @Test
    fun `emits trailing data without blank line`() = runBlocking {
        val input = "data: tail".byteInputStream()
        assertEquals(listOf("tail"), SiSseParser.parse(input).toList())
    }
}
