package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentScanImageProcessorTest {

    @Test
    fun normalizeQuarterTurns_wrapsNegativeAndOverflowTurns() {
        assertEquals(0, DocumentScanImageProcessor.normalizeQuarterTurns(0))
        assertEquals(3, DocumentScanImageProcessor.normalizeQuarterTurns(-1))
        assertEquals(2, DocumentScanImageProcessor.normalizeQuarterTurns(-2))
        assertEquals(0, DocumentScanImageProcessor.normalizeQuarterTurns(4))
        assertEquals(1, DocumentScanImageProcessor.normalizeQuarterTurns(5))
    }

    @Test
    fun normalizedCropRect_clampsOutOfBoundsAndEnforcesMinSize() {
        val clamped = NormalizedCropRect(
            left = -0.25f,
            top = 0.95f,
            right = 0.05f,
            bottom = 1.4f,
        ).normalized()

        assertEquals(0f, clamped.left, 0.0001f)
        assertEquals(1f - NormalizedCropRect.MIN_CROP_FRACTION, clamped.top, 0.0001f)
        assertTrue(clamped.right - clamped.left >= NormalizedCropRect.MIN_CROP_FRACTION - 0.0001f)
        assertEquals(1f, clamped.bottom, 0.0001f)
    }

    @Test
    fun normalizedCropRect_toPixelRectProducesValidBoundedPixels() {
        val rect = NormalizedCropRect(0.1f, 0.2f, 0.6f, 0.7f).toPixelRect(1000, 2000)
        assertEquals(100, rect.left)
        assertEquals(400, rect.top)
        assertEquals(500, rect.width)
        assertEquals(1000, rect.height)
    }

    @Test
    fun normalizedCropRect_isFullFrameDetectsFullVsCropped() {
        assertTrue(NormalizedCropRect.FULL.isFullFrame())
        assertFalse(NormalizedCropRect(0.1f, 0f, 1f, 1f).isFullFrame())
    }

    @Test
    fun scanFilterMode_fromCodeHandlesCaseAndUnknownValues() {
        assertEquals(ScanFilterMode.MAGIC_COLOR, ScanFilterMode.fromCode("magic_color"))
        assertEquals(ScanFilterMode.BW_DOCUMENT, ScanFilterMode.fromCode("BW_DOCUMENT"))
        assertEquals(ScanFilterMode.ORIGINAL, ScanFilterMode.fromCode("unknown"))
        assertEquals(ScanFilterMode.ORIGINAL, ScanFilterMode.fromCode(null))
    }

    @Test
    fun bwDocumentAndMagicColorFilters_preserveAlphaAndSeparateInkFromPaper() {
        val w = 32
        val h = 32
        val paperPixel = (0xFF shl 24) or (210 shl 16) or (208 shl 8) or 200
        val inkPixel = (0xFF shl 24) or (28 shl 16) or (30 shl 8) or 32

        val bwPixels = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if (x in 10..14 && y in 10..14) inkPixel else paperPixel
        }
        DocumentScanImageProcessor.applyBwDocumentInPlace(bwPixels, w, h)
        val centerBw = bwPixels[12 * w + 12]
        val cornerBw = bwPixels[0]
        assertEquals(0xFF, (centerBw ushr 24) and 0xFF)
        assertEquals(0xFF, (cornerBw ushr 24) and 0xFF)
        assertTrue((centerBw and 0xFF) < 60)
        assertTrue((cornerBw and 0xFF) >= 245)

        val magicPixels = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            if (x in 10..14 && y in 10..14) inkPixel else paperPixel
        }
        DocumentScanImageProcessor.applyMagicColorInPlace(magicPixels, w, h)
        val centerMagic = magicPixels[12 * w + 12]
        val cornerMagic = magicPixels[0]
        assertTrue((centerMagic and 0xFF) < (cornerMagic and 0xFF))
        assertTrue((cornerMagic and 0xFF) >= 240)
    }
}
