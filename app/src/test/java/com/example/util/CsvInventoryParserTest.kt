package com.example.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CsvInventoryParserTest {

    @Test
    fun parse_withAllErpHeadersAndQuotedCommas_extractsAllFieldsWithoutPrices() {
        val csv = """
            name,sku,warehouse,category,subCategory,specifications,location,uom,qtyOfPkg,InStockQty,OnHoldQty,OrderedQty,CommittedQty,AllocatedQty,BackOrderQty,InTransitQty,DamagedQty,BlockedQty,SafetyStockQty,LeadTimeDays,SafetyStockDays,notes
            "Shipping Box, Heavy",BOX-900,Main Warehouse,Packaging,Corrugated,"18x12x12"" Heavy Duty",Rack A1,boxes,20,50,2,30,5,4,1,10,1,0,15,7,3,"Double wall ""export"" carton"
        """.trimIndent()

        val result = CsvInventoryParser.parse(csv)
        assertTrue(result.detectedHeader)
        assertTrue(result.skippedRows.isEmpty())
        assertEquals(1, result.items.size)

        val first = result.items[0]
        assertEquals("Shipping Box, Heavy", first.name)
        assertEquals("BOX-900", first.sku)
        assertEquals("Main Warehouse", first.warehouseName)
        assertEquals("Packaging", first.category)
        assertEquals("Corrugated", first.subCategory)
        assertEquals("18x12x12\" Heavy Duty", first.specifications)
        assertEquals("Rack A1", first.location)
        assertEquals("boxes", first.uom)
        assertEquals(20.0, first.qtyOfPkg, 0.0001)
        assertEquals(50.0, first.inStockQty, 0.0001)
        assertEquals(2.0, first.onHoldQty, 0.0001)
        assertEquals(30.0, first.orderedQty, 0.0001)
        assertEquals(5.0, first.committedQty, 0.0001)
        assertEquals(4.0, first.allocatedQty, 0.0001)
        assertEquals(1.0, first.backOrderQty, 0.0001)
        assertEquals(10.0, first.inTransitQty, 0.0001)
        assertEquals(1.0, first.damagedQty, 0.0001)
        assertEquals(0.0, first.blockedQty, 0.0001)
        assertEquals(15.0, first.safetyStockQty, 0.0001)
        assertEquals(7L, first.leadTimeDays)
        assertEquals(3L, first.safetyStockDays)
        assertEquals("Double wall \"export\" carton", first.notes)
    }

    @Test
    fun parse_withoutSku_generatesFallbackSkuSkipsBlankNamesAndIgnoresPriceColumn() {
        val csv = """
            item,qty,price
            Copper Pipe 15mm,18.375,14.00
            ,5,2.00
        """.trimIndent()

        val result = CsvInventoryParser.parse(csv)
        assertEquals(1, result.items.size)
        assertEquals(1, result.skippedRows.size)
        assertEquals("Copper Pipe 15mm", result.items[0].name)
        assertEquals("COPP-002", result.items[0].sku)
        assertEquals(18.375, result.items[0].inStockQty, 0.0001)
    }

    @Test
    fun parse_threeDecimalQuantities_preservesUpToThreeDecimals() {
        val csv = """
            name,sku,uom,qtyOfPkg,InStockQty,SafetyStockQty
            Resin A,AER00001,kg,25.5,45.55,12.375
        """.trimIndent()

        val result = CsvInventoryParser.parse(csv)
        assertEquals(1, result.items.size)
        val item = result.items[0]
        assertEquals(25.5, item.qtyOfPkg, 0.0001)
        assertEquals(45.55, item.inStockQty, 0.0001)
        assertEquals(12.375, item.safetyStockQty, 0.0001)
    }

    @Test
    fun parse_sampleCsv_succeedsWithThreeItems() {
        val result = CsvInventoryParser.parse(CsvInventoryParser.SAMPLE_CSV)
        assertEquals(3, result.items.size)
        assertTrue(result.skippedRows.isEmpty())
    }

    @Test
    fun decodeAndParse_chineseGbkCsvWithChineseHeaders_preservesChineseNames() {
        val gbkCsv = """
            品名,编码,仓库,分类,规格,单位,包装数量,库存数量,安全库存,备注
            不锈钢六角螺栓 M8,FAS-CN-01,主仓库,紧固件,304不锈钢 8x30mm,个,100,500,50,装配线常用
            热敏不干胶标签,,主仓库,包装耗材,100x150mm,卷,10,40,10,发货标签
        """.trimIndent()

        val gbkBytes = gbkCsv.toByteArray(java.nio.charset.Charset.forName("GB18030"))
        val decoded = CsvInventoryParser.decodeCsvBytes(gbkBytes)
        val result = CsvInventoryParser.parse(decoded)

        assertTrue(result.detectedHeader)
        assertTrue(result.skippedRows.isEmpty())
        assertEquals(2, result.items.size)
        assertEquals("不锈钢六角螺栓 M8", result.items[0].name)
        assertEquals("FAS-CN-01", result.items[0].sku)
        assertEquals("主仓库", result.items[0].warehouseName)
        assertEquals("紧固件", result.items[0].category)
        assertEquals("304不锈钢 8x30mm", result.items[0].specifications)
        assertEquals("个", result.items[0].uom)
        assertEquals(100.0, result.items[0].qtyOfPkg, 0.0001)
        assertEquals(500.0, result.items[0].inStockQty, 0.0001)

        assertEquals("热敏不干胶标签", result.items[1].name)
        assertEquals("ITEM-003", result.items[1].sku)
    }

    @Test
    fun decodeAndParse_chineseUtf16LeTabDelimitedCsv_preservesChineseNames() {
        val tsv = "name\tsku\tinStockQty\n防水伺服电机 24V\tMTR-CN-88\t25"
        val bom = byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        val bytes = bom + tsv.toByteArray(Charsets.UTF_16LE)

        val decoded = CsvInventoryParser.decodeCsvBytes(bytes)
        val result = CsvInventoryParser.parse(decoded)

        assertEquals(1, result.items.size)
        assertEquals("防水伺服电机 24V", result.items[0].name)
        assertEquals("MTR-CN-88", result.items[0].sku)
        assertEquals(25.0, result.items[0].inStockQty, 0.0001)
    }
}
