package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanTextExtractorTest {

    @Test
    fun normalizeExtractedText_trimsTrailingSpacesAndCollapsesExcessBlankLines() {
        val raw = "  \r\nLine One   \r\n\r\n\r\n  Line Two\t \n\n\nLine Three  \n  "
        val normalized = ScanTextExtractor.normalizeExtractedText(raw)
        assertEquals(
            "Line One\n\n  Line Two\n\nLine Three",
            normalized,
        )
        assertEquals("", ScanTextExtractor.normalizeExtractedText("   \n\t\r\n  "))
    }

    @Test
    fun countNonEmptyLines_countsOnlyLinesWithContent() {
        assertEquals(0, ScanTextExtractor.countNonEmptyLines(""))
        assertEquals(0, ScanTextExtractor.countNonEmptyLines("  \n  "))
        assertEquals(3, ScanTextExtractor.countNonEmptyLines("Header\n\nItem A\nItem B\n"))
    }

    @Test
    fun extractMatchingSnippet_findsMatchingLineAndBoundsLongLines() {
        val text = "Header Info\nSKU-402 Titanium Oxide 25kg Bag\nFooter"
        assertEquals(
            "SKU-402 Titanium Oxide 25kg Bag",
            ScanTextExtractor.extractMatchingSnippet(text, "titanium"),
        )
        assertNull(ScanTextExtractor.extractMatchingSnippet(text, "missing-token"))

        val longLine = "Prefix ".repeat(10) + "INVOICE-778899" + " Suffix".repeat(10)
        val snippet = ScanTextExtractor.extractMatchingSnippet(longLine, "invoice-778899", maxChars = 40)
        assertTrue(snippet != null && snippet.contains("INVOICE-778899"))
        assertTrue(snippet!!.length <= 44)
    }
}
