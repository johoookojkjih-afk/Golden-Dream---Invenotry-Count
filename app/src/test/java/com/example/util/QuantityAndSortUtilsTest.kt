package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QuantityAndSortUtilsTest {

    @Test
    fun naturalSkuComparator_ordersSequentialAlphanumericSkusNaturally() {
        val raw = listOf("AER00010", "AER00002", "PKG-12", "AER00001", "PKG-2", "CHM-100", "CHM-20", "")
        val sorted = raw.sortedWith { a, b -> QuantityAndSortUtils.compareNaturalSku(a, b) }
        assertEquals(
            listOf("AER00001", "AER00002", "AER00010", "CHM-20", "CHM-100", "PKG-2", "PKG-12", ""),
            sorted,
        )
    }

    @Test
    fun formatQty_and_formatSignedQty_stripTrailingZerosAndRespectThreeDecimals() {
        assertEquals("0", QuantityAndSortUtils.formatQty(0.0))
        assertEquals("0", QuantityAndSortUtils.formatQty(-0.0))
        assertEquals("1000", QuantityAndSortUtils.formatQty(1000.000))
        assertEquals("45.55", QuantityAndSortUtils.formatQty(45.550))
        assertEquals("12.375", QuantityAndSortUtils.formatQty(12.3754))
        assertEquals("0.001", QuantityAndSortUtils.formatQty(0.001))

        assertEquals("—", QuantityAndSortUtils.formatSignedQty(null))
        assertEquals("0", QuantityAndSortUtils.formatSignedQty(0.0001))
        assertEquals("+5.55", QuantityAndSortUtils.formatSignedQty(5.55))
        assertEquals("-2.375", QuantityAndSortUtils.formatSignedQty(-2.375))
        assertTrue(QuantityAndSortUtils.isZeroQty(-0.0004))
    }

    @Test
    fun formatDisplayQty_and_formatSignedDisplayQty_groupThousandsAndKeepThreeDecimals() {
        assertEquals("0", QuantityAndSortUtils.formatDisplayQty(0.0))
        assertEquals("23,423,081", QuantityAndSortUtils.formatDisplayQty(23423081.0))
        assertEquals("1,250.375", QuantityAndSortUtils.formatDisplayQty(1250.375))
        assertEquals("45.55", QuantityAndSortUtils.formatDisplayQty(45.550))
        assertEquals("0.001", QuantityAndSortUtils.formatDisplayQty(0.001))

        assertEquals("—", QuantityAndSortUtils.formatSignedDisplayQty(null))
        assertEquals("0", QuantityAndSortUtils.formatSignedDisplayQty(-0.0002))
        assertEquals("+1,250.5", QuantityAndSortUtils.formatSignedDisplayQty(1250.5))
        assertEquals("-10,500.375", QuantityAndSortUtils.formatSignedDisplayQty(-10500.375))
    }

    @Test
    fun sanitizeDecimalInput_and_parseDecimalOrNull_enforceThreeDecimalPrecision() {
        assertEquals("45.55", QuantityAndSortUtils.sanitizeDecimalInput("45.55"))
        assertEquals("12.375", QuantityAndSortUtils.sanitizeDecimalInput("12.375"))
        assertEquals("0.", QuantityAndSortUtils.sanitizeDecimalInput("."))
        assertNull(QuantityAndSortUtils.sanitizeDecimalInput("12.3754"))
        assertNull(QuantityAndSortUtils.sanitizeDecimalInput("12..5"))
        assertNull(QuantityAndSortUtils.sanitizeDecimalInput("12a"))

        assertEquals(45.55, QuantityAndSortUtils.parseDecimalOrNull("45.55") ?: -1.0, 0.0001)
        assertEquals(12.375, QuantityAndSortUtils.parseDecimalOrNull("12.375") ?: -1.0, 0.0001)
        assertNull(QuantityAndSortUtils.parseDecimalOrNull("."))
        assertNull(QuantityAndSortUtils.parseDecimalOrNull(""))
    }

    @Test
    fun isValidIsoDate_validatesStrictCalendarDates() {
        assertTrue(QuantityAndSortUtils.isValidIsoDate("2026-05-14"))
        assertTrue(QuantityAndSortUtils.isValidIsoDate("2024-02-29"))
        assertFalse(QuantityAndSortUtils.isValidIsoDate("2025-02-29"))
        assertFalse(QuantityAndSortUtils.isValidIsoDate("2026-02-30"))
        assertFalse(QuantityAndSortUtils.isValidIsoDate("2026-13-01"))
        assertFalse(QuantityAndSortUtils.isValidIsoDate("2026-5-4"))
        assertFalse(QuantityAndSortUtils.isValidIsoDate(""))
        assertFalse(QuantityAndSortUtils.isValidIsoDate("invalid-date"))
    }

    @Test
    fun isoDateToUtcMillis_and_utcMillisToIsoDate_roundTripCleanly() {
        val millis = QuantityAndSortUtils.isoDateToUtcMillis("2026-11-27")
        assertTrue(millis != null)
        assertEquals("2026-11-27", QuantityAndSortUtils.utcMillisToIsoDate(millis!!))

        val leapMillis = QuantityAndSortUtils.isoDateToUtcMillis("2024-02-29")
        assertTrue(leapMillis != null)
        assertEquals("2024-02-29", QuantityAndSortUtils.utcMillisToIsoDate(leapMillis!!))

        assertNull(QuantityAndSortUtils.isoDateToUtcMillis("2026-02-30"))
        assertNull(QuantityAndSortUtils.isoDateToUtcMillis(""))
    }

    @Test
    fun packageMultiplierHelpers_computeTotalsAndFormatSummaries() {
        assertEquals("Ctn", QuantityAndSortUtils.defaultPackageTypeForUom("pcs", 300.0))
        assertEquals("Pcs", QuantityAndSortUtils.defaultPackageTypeForUom("pcs", 1.0))
        assertEquals("Drum", QuantityAndSortUtils.defaultPackageTypeForUom("drum", 200.0))
        assertEquals("Bag", QuantityAndSortUtils.defaultPackageTypeForUom("kg", 25.0))
        assertEquals("Bundle", QuantityAndSortUtils.defaultPackageTypeForUom("bundle", 10.0))

        // 300 × 2 Ctn = 600 Pcs
        val cartonTotal = QuantityAndSortUtils.calculatePackageTotal(300.0, 2.0, 0.0)
        assertEquals(600.0, cartonTotal, 0.0001)
        assertEquals(
            "300 × 2 Ctn = 600 Pcs",
            QuantityAndSortUtils.formatPackageFormulaBanner(300.0, 2.0, "Ctn", 0.0, "pcs", cartonTotal),
        )
        assertEquals(
            "2 Ctn × 300 = 600 pcs",
            QuantityAndSortUtils.formatPackageBreakdownSummary(2.0, "Ctn", 300.0, 0.0, "pcs", cartonTotal),
        )

        // 25.5 × 4 Drums + 10 = 112 Kg
        val drumTotal = QuantityAndSortUtils.calculatePackageTotal(25.5, 4.0, 10.0)
        assertEquals(112.0, drumTotal, 0.0001)
        assertEquals(
            "25.5 × 4 Drums + 10 = 112 Kg",
            QuantityAndSortUtils.formatPackageFormulaBanner(25.5, 4.0, "Drum", 10.0, "kg", drumTotal),
        )
        assertEquals(
            "4 Drum × 25.5 + 10 = 112 kg",
            QuantityAndSortUtils.formatPackageBreakdownSummary(4.0, "Drum", 25.5, 10.0, "kg", drumTotal),
        )

        // 3-decimal precision with loose qty
        val decimalTotal = QuantityAndSortUtils.calculatePackageTotal(12.375, 2.5, 1.125)
        assertEquals(32.063, decimalTotal, 0.0001)
    }

    @Test
    fun multiLinePackageMultiplier_sumsAndFormatsWithinBounds() {
        val lines = listOf(
            QuantityAndSortUtils.PackageLineInput(pkgType = "Ctn", unitsPerPkg = 300.0, pkgCount = 2.0),
            QuantityAndSortUtils.PackageLineInput(pkgType = "Ctn", unitsPerPkg = 150.0, pkgCount = 1.0),
            QuantityAndSortUtils.PackageLineInput(pkgType = "Loose", unitsPerPkg = 25.0, pkgCount = 1.0),
        )
        assertEquals(775.0, QuantityAndSortUtils.calculateMultiLinePackageTotal(lines), 0.0001)

        val summary = QuantityAndSortUtils.formatMultiLinePackageBreakdownSummary(lines, uom = "pcs")
        assertTrue(summary.contains("300 × 2 Ctn = 600"))
        assertTrue(summary.contains("150 × 1 Ctn = 150"))
        assertTrue(summary.contains("25 × 1 Loose = 25"))
        assertTrue(summary.endsWith("=> Total 775 pcs"))
        assertTrue(summary.length <= 160)

        // Many lines preserve Grand Total within strict 160-char Firestore batch/location limit
        val manyLines = (1..12).map { i ->
            QuantityAndSortUtils.PackageLineInput(
                pkgType = "Drum",
                unitsPerPkg = 25.125,
                pkgCount = i.toDouble(),
            )
        }
        val expectedSum = QuantityAndSortUtils.calculateMultiLinePackageTotal(manyLines)
        val bounded160 = QuantityAndSortUtils.formatMultiLinePackageBreakdownSummary(
            lines = manyLines,
            uom = "kg",
            maxChars = 160,
        )
        assertTrue(bounded160.length <= 160)
        assertTrue(bounded160.endsWith("=> Total ${QuantityAndSortUtils.formatQty(expectedSum)} kg"))
    }

    @Test
    fun mergeFacilityLocations_preservesExact25LocationsAndDeduplicatesCaseInsensitively() {
        assertEquals(25, QuantityAndSortUtils.PREDEFINED_FACILITY_LOCATIONS.size)
        assertEquals("Dock", QuantityAndSortUtils.PREDEFINED_FACILITY_LOCATIONS.first())
        assertEquals("Insect factory", QuantityAndSortUtils.PREDEFINED_FACILITY_LOCATIONS.last())

        val merged = QuantityAndSortUtils.mergeFacilityLocations(
            listOf("  dock ", "g-1", "Insect Factory", "", "Z-Bay", "Overflow-2", "Z-BAY"),
        )

        assertEquals(27, merged.size)
        assertEquals(QuantityAndSortUtils.PREDEFINED_FACILITY_LOCATIONS, merged.take(25))
        assertEquals(listOf("Overflow-2", "Z-Bay"), merged.drop(25))
    }

    @Test
    fun reverseAverageWeightCalculator_computesExact3DecimalAverageAndMixedMultiLineSummaries() {
        // 487.55 kg ÷ 20 ctns = 24.3775 -> rounds Half-Up to 24.378
        val avg = QuantityAndSortUtils.calculateAverageWeightPerPkg(487.55, 20.0)
        assertEquals(24.378, avg ?: -1.0, 0.0001)

        // Dividing by zero or missing count returns null without breaking lineTotal
        assertNull(QuantityAndSortUtils.calculateAverageWeightPerPkg(487.55, 0.0))
        assertNull(QuantityAndSortUtils.calculateAverageWeightPerPkg(0.0, 20.0))

        val singleReverseLine = QuantityAndSortUtils.PackageLineInput(
            pkgType = "Ctn",
            pkgCount = 20.0,
            mode = QuantityAndSortUtils.PackageCalcMode.BY_TOTAL_WEIGHT,
            totalWeightQty = 487.55,
        )
        assertTrue(singleReverseLine.isActive)
        assertEquals(487.55, singleReverseLine.lineTotal, 0.0001)
        assertEquals(24.378, singleReverseLine.averagePerPkg ?: -1.0, 0.0001)

        assertEquals(
            "487.55 kg / 20 Ctn (Avg 24.378)",
            QuantityAndSortUtils.formatMultiLinePackageBreakdownSummary(
                lines = listOf(singleReverseLine),
                uom = "kg",
            ),
        )
        assertEquals(
            "487.55 Kg ÷ 20 Ctn = Avg 24.378 / Ctn",
            QuantityAndSortUtils.formatReverseWeightFormulaBanner(
                totalWeightQty = 487.55,
                pkgCount = 20.0,
                pkgType = "Ctn",
                uom = "kg",
            ),
        )

        // Mix Reverse Weight line + Standard Carton line
        val standardLine = QuantityAndSortUtils.PackageLineInput(
            pkgType = "Ctn",
            unitsPerPkg = 25.0,
            pkgCount = 4.0,
            mode = QuantityAndSortUtils.PackageCalcMode.BY_UNIT_WEIGHT,
        )
        val mixedLines = listOf(singleReverseLine, standardLine)
        assertEquals(587.55, QuantityAndSortUtils.calculateMultiLinePackageTotal(mixedLines), 0.0001)

        val mixedSummary = QuantityAndSortUtils.formatMultiLinePackageBreakdownSummary(
            lines = mixedLines,
            uom = "kg",
            maxChars = 160,
        )
        assertTrue(mixedSummary.contains("487.55 / 20 Ctn (Avg 24.378)"))
        assertTrue(mixedSummary.contains("25 × 4 Ctn = 100"))
        assertTrue(mixedSummary.endsWith("=> Total 587.55 kg"))
        assertTrue(mixedSummary.length <= 160)

        // Many reverse-weight lines stay bounded within 160 chars while preserving Grand Total
        val manyMixed = (1..10).map { i ->
            QuantityAndSortUtils.PackageLineInput(
                pkgType = "Drum",
                pkgCount = i.toDouble(),
                mode = QuantityAndSortUtils.PackageCalcMode.BY_TOTAL_WEIGHT,
                totalWeightQty = 100.125 + i,
            )
        }
        val expectedTotal = QuantityAndSortUtils.calculateMultiLinePackageTotal(manyMixed)
        val bounded160 = QuantityAndSortUtils.formatMultiLinePackageBreakdownSummary(
            lines = manyMixed,
            uom = "kg",
            maxChars = 160,
        )
        assertTrue(bounded160.length <= 160)
        assertTrue(bounded160.endsWith("=> Total ${QuantityAndSortUtils.formatQty(expectedTotal)} kg"))
    }

    @Test
    fun extractPackageCountAndType_parsesStandardReverseAndMultiLineFormats() {
        assertNull(QuantityAndSortUtils.extractPackageCountAndType(""))
        assertNull(QuantityAndSortUtils.extractPackageCountAndType("15 kg (Loose)"))
        assertNull(QuantityAndSortUtils.extractPackageCountAndType("10×2Ctn=20 + 5×3Ctn=15 … => Total 35 kg"))

        val reverse = QuantityAndSortUtils.extractPackageCountAndType("487.55 kg / 20 Ctn (Avg 24.378)")
        assertEquals(20.0, reverse?.pkgCount ?: -1.0, 0.0001)
        assertEquals("Ctn", reverse?.pkgType)

        val standard = QuantityAndSortUtils.extractPackageCountAndType("4 Drums × 25.5 + 10 = 112 kg")
        assertEquals(4.0, standard?.pkgCount ?: -1.0, 0.0001)
        assertEquals("Drums", standard?.pkgType)

        val multiMixed = QuantityAndSortUtils.extractPackageCountAndType(
            "487.55 kg / 20 Ctn (Avg 24.378) | 300 × 2 Ctn = 600 | 10 Loose = 10 => Total 1097.55 kg",
        )
        assertEquals(22.0, multiMixed?.pkgCount ?: -1.0, 0.0001)
        assertEquals("Ctn", multiMixed?.pkgType)

        val compactMulti = QuantityAndSortUtils.extractPackageCountAndType(
            "487.55/20Ctn(Avg24.378) + 25×4Ctn+10=110 => Total 597.55 kg",
        )
        assertEquals(24.0, compactMulti?.pkgCount ?: -1.0, 0.0001)
        assertEquals("Ctn", compactMulti?.pkgType)
    }

    @Test
    fun computeAggregateAverageSummary_calculatesPerLocationAndCombinedPackageAverages() {
        val empty = QuantityAndSortUtils.computeAggregateAverageSummary(emptyList())
        assertEquals(0, empty.entryCount)
        assertEquals(0.0, empty.totalQty, 0.0001)
        assertNull(empty.avgPerEntry)
        assertNull(empty.avgWeightPerPkg)

        // Three locations: 100 + 100 + 100 = 300 ctn -> Avg / Bin = 100 ctn
        val threePlainLocations = QuantityAndSortUtils.computeAggregateAverageSummary(
            listOf(
                100.0 to "",
                100.0 to "",
                100.0 to "",
            ),
        )
        assertEquals(3, threePlainLocations.entryCount)
        assertEquals(300.0, threePlainLocations.totalQty, 0.0001)
        assertEquals(100.0, threePlainLocations.avgPerEntry ?: -1.0, 0.0001)
        assertEquals(0.0, threePlainLocations.totalPkgCount, 0.0001)
        assertNull(threePlainLocations.avgWeightPerPkg)

        // Three locations with carton counts: 100/4 Ctn + 100/4 Ctn + 100/4 Ctn = 300 kg / 12 Ctn -> Avg 25 / Ctn
        val threePackagedLocations = QuantityAndSortUtils.computeAggregateAverageSummary(
            listOf(
                100.0 to "100 kg / 4 Ctn (Avg 25)",
                100.0 to "4 Ctn × 25 = 100 kg",
                100.0 to "100 kg / 4 Ctn (Avg 25)",
            ),
        )
        assertEquals(3, threePackagedLocations.entryCount)
        assertEquals(300.0, threePackagedLocations.totalQty, 0.0001)
        assertEquals(100.0, threePackagedLocations.avgPerEntry ?: -1.0, 0.0001)
        assertEquals(12.0, threePackagedLocations.totalPkgCount, 0.0001)
        assertEquals("Ctn", threePackagedLocations.pkgTypeLabel)
        assertEquals(25.0, threePackagedLocations.avgWeightPerPkg ?: -1.0, 0.0001)

        // Three batches totaling 487.55 kg across 20 Ctn + 1 loose batch -> 487.55 / 20 = 24.378 Half-Up;
        // total sum 507.55 / 4 lots = 126.888 Avg/Lot
        val mixedBatches = QuantityAndSortUtils.computeAggregateAverageSummary(
            listOf(
                150.0 to "150 kg / 6 Ctn (Avg 25)",
                200.0 to "200 kg / 8 Ctn (Avg 25)",
                137.55 to "137.55 kg / 6 Ctn (Avg 22.925)",
                20.0 to "20 kg (Loose)",
            ),
        )
        assertEquals(4, mixedBatches.entryCount)
        assertEquals(507.55, mixedBatches.totalQty, 0.0001)
        assertEquals(126.888, mixedBatches.avgPerEntry ?: -1.0, 0.0001)
        assertEquals(20.0, mixedBatches.totalPkgCount, 0.0001)
        assertEquals(487.55, mixedBatches.packagedQtyTotal, 0.0001)
        assertEquals(24.378, mixedBatches.avgWeightPerPkg ?: -1.0, 0.0001)
    }
}
