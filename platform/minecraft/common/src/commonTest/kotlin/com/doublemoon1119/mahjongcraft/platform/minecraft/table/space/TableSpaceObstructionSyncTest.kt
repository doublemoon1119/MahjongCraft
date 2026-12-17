package com.doublemoon1119.mahjongcraft.platform.minecraft.table.space

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

/** 驗證擺牌層標示送給誰、何時清除，以及只有成功排入的標示才記下。 */
class TableSpaceObstructionSyncTest {
    /** 從未擋住的桌子不送任何東西。 */
    @Test
    fun `unobstructed table sends nothing`() {
        val sync = TableSpaceObstructionSync<Uuid>()

        assertTrue(sync.plan(TABLE, payload(), setOf(ALICE), SOURCE).isEmpty())
    }

    /** 第一次擋住時送給所有成員。 */
    @Test
    fun `first obstruction reaches every recipient`() {
        val sync = TableSpaceObstructionSync<Uuid>()
        val blocked = payload(CELL_A)

        val deliveries = sync.plan(TABLE, blocked, setOf(ALICE, BOB), SOURCE)

        assertEquals(setOf(marker(ALICE, blocked), marker(BOB, blocked)), deliveries.toSet())
    }

    /** 內容不變時只送給新加入的成員，離開的成員收到清除。 */
    @Test
    fun `unchanged content only reaches new recipients and clears departed ones`() {
        val sync = TableSpaceObstructionSync<Uuid>()
        val blocked = payload(CELL_A)
        sync.deliverAll(sync.plan(TABLE, blocked, setOf(ALICE, BOB), SOURCE))

        val deliveries = sync.plan(TABLE, blocked, setOf(ALICE, CAROL), SOURCE)

        assertEquals(setOf(marker(BOB, payload()), marker(CAROL, blocked)), deliveries.toSet())
    }

    /** 被擋住的格子改變時重新送給所有成員。 */
    @Test
    fun `changed content reaches every recipient again`() {
        val sync = TableSpaceObstructionSync<Uuid>()
        sync.deliverAll(sync.plan(TABLE, payload(CELL_A), setOf(ALICE), SOURCE))
        val moved = payload(CELL_A, CELL_B)

        assertEquals(listOf(marker(ALICE, moved)), sync.plan(TABLE, moved, setOf(ALICE), SOURCE))
    }

    /** 東西移走後送出清除，送到之後不再重複送。 */
    @Test
    fun `cleared obstruction is sent once`() {
        val sync = TableSpaceObstructionSync<Uuid>()
        sync.deliverAll(sync.plan(TABLE, payload(CELL_A), setOf(ALICE), SOURCE))

        assertEquals(listOf(marker(ALICE, payload())), sync.deliverAll(sync.plan(TABLE, payload(), setOf(ALICE), SOURCE)))
        assertTrue(sync.plan(TABLE, payload(), setOf(ALICE), SOURCE).isEmpty())
    }

    /** 沒送到的標示不記下，下一次規劃照樣重送；只有送到的收件者不再重送。 */
    @Test
    fun `undelivered markers are planned again`() {
        val sync = TableSpaceObstructionSync<Uuid>()
        val blocked = payload(CELL_A)
        val first = sync.plan(TABLE, blocked, setOf(ALICE, BOB), SOURCE)

        sync.delivered(first.single { it.recipient == ALICE })

        assertEquals(listOf(marker(BOB, blocked)), sync.plan(TABLE, blocked, setOf(ALICE, BOB), SOURCE))
    }

    /** 沒送到的清除不忘記原來的標示，下一次規劃仍送清除。 */
    @Test
    fun `an undelivered clear is planned again`() {
        val sync = TableSpaceObstructionSync<Uuid>()
        sync.deliverAll(sync.plan(TABLE, payload(CELL_A), setOf(ALICE), SOURCE))

        sync.plan(TABLE, payload(), setOf(ALICE), SOURCE)

        assertEquals(listOf(marker(ALICE, payload())), sync.plan(TABLE, payload(), setOf(ALICE), SOURCE))
    }

    /** 已不在等待中的桌子對原本的成員送出清除；略過的桌子保持原紀錄。 */
    @Test
    fun `tables that stop waiting are cleared unless skipped`() {
        val sync = TableSpaceObstructionSync<Uuid>()
        sync.deliverAll(sync.plan(TABLE, payload(CELL_A), setOf(ALICE), SOURCE))

        assertTrue(sync.planRetain(emptySet(), skip = { it == TABLE }).isEmpty())
        assertEquals(listOf(marker(ALICE, payload())), sync.deliverAll(sync.planRetain(emptySet(), skip = { false })))
        assertTrue(sync.planRetain(emptySet(), skip = { false }).isEmpty())
    }

    /** 重設後忘記已送出的標示，下一次擋住會重新送出。 */
    @Test
    fun `reset forgets published obstructions`() {
        val sync = TableSpaceObstructionSync<Uuid>()
        val blocked = payload(CELL_A)
        sync.deliverAll(sync.plan(TABLE, blocked, setOf(ALICE), SOURCE))

        sync.reset()

        assertTrue(sync.planClear(TABLE).isEmpty())
        assertEquals(listOf(marker(ALICE, blocked)), sync.plan(TABLE, blocked, setOf(ALICE), SOURCE))
    }

    /** 忘記一張桌子後不再為它送清除，之後的標示從頭送出。 */
    @Test
    fun `a forgotten table is not cleared`() {
        val sync = TableSpaceObstructionSync<Uuid>()
        val blocked = payload(CELL_A)
        sync.deliverAll(sync.plan(TABLE, blocked, setOf(ALICE), SOURCE))

        sync.forgetTable(TABLE)

        assertTrue(sync.planClear(TABLE).isEmpty())
        assertTrue(sync.planRetain(emptySet(), skip = { false }).isEmpty())
        assertEquals(listOf(marker(ALICE, blocked, REPLACEMENT)), sync.plan(TABLE, blocked, setOf(ALICE), REPLACEMENT))
    }

    /** 不再有效的收件者被忘記，不送清除；同一位玩家的新收件者重新收到標示。 */
    @Test
    fun `retired recipients are forgotten without a clear`() {
        val sync = TableSpaceObstructionSync<Uuid>()
        val blocked = payload(CELL_A)
        sync.deliverAll(sync.plan(TABLE, blocked, setOf(ALICE, BOB), SOURCE))

        sync.retainRecipients { it != ALICE }

        assertEquals(listOf(marker(CAROL, blocked)), sync.plan(TABLE, blocked, setOf(BOB, CAROL), SOURCE))
        assertEquals(listOf(marker(BOB, payload())), sync.planClear(TABLE))
    }

    /** 同一張桌子換成另一個位置條目時，舊標示以舊條目清除，新條目從頭送出。 */
    @Test
    fun `replaced source clears the old marker with the old source`() {
        val sync = TableSpaceObstructionSync<Uuid>()
        val blocked = payload(CELL_A)
        sync.deliverAll(sync.plan(TABLE, blocked, setOf(ALICE), SOURCE))

        val deliveries = sync.plan(TABLE, blocked, setOf(ALICE), REPLACEMENT)

        assertEquals(listOf(marker(ALICE, payload()), marker(ALICE, blocked, REPLACEMENT)), deliveries)
        assertSame(SOURCE, deliveries.first().source)
        assertSame(REPLACEMENT, deliveries.last().source)
    }

    /** 換成另一個位置條目後沒有擋住時，只對舊收件玩家送出帶舊條目的清除。 */
    @Test
    fun `replaced source without obstruction only clears the old marker`() {
        val sync = TableSpaceObstructionSync<Uuid>()
        sync.deliverAll(sync.plan(TABLE, payload(CELL_A), setOf(ALICE), SOURCE))

        val deliveries = sync.deliverAll(sync.plan(TABLE, payload(), setOf(ALICE), REPLACEMENT))

        assertEquals(listOf(marker(ALICE, payload())), deliveries)
        assertSame(SOURCE, deliveries.single().source)
        assertTrue(sync.plan(TABLE, payload(), setOf(ALICE), REPLACEMENT).isEmpty())
    }

    /** 發現換了位置條目時就清除舊標示，之後新條目從頭檢查；同一個條目不清除。 */
    @Test
    fun `a replaced source is cleared before the new source is checked`() {
        val sync = TableSpaceObstructionSync<Uuid>()
        val blocked = payload(CELL_A)
        sync.deliverAll(sync.plan(TABLE, blocked, setOf(ALICE), SOURCE))

        assertTrue(sync.planReplaced(TABLE, SOURCE).isEmpty())
        val cleared = sync.deliverAll(sync.planReplaced(TABLE, REPLACEMENT))

        assertEquals(listOf(marker(ALICE, payload())), cleared)
        assertSame(SOURCE, cleared.single().source)
        assertTrue(sync.planReplaced(TABLE, REPLACEMENT).isEmpty())
        assertEquals(listOf(marker(ALICE, blocked, REPLACEMENT)), sync.plan(TABLE, blocked, setOf(ALICE), REPLACEMENT))
    }

    /** 舊條目的清除晚於新條目的標示送到時，不會忘記新條目的標示。 */
    @Test
    fun `a late clear of an old source keeps the newer marker`() {
        val sync = TableSpaceObstructionSync<Uuid>()
        val blocked = payload(CELL_A)
        sync.deliverAll(sync.plan(TABLE, blocked, setOf(ALICE), SOURCE))
        val oldClear = sync.planReplaced(TABLE, REPLACEMENT).single()
        sync.delivered(oldClear)
        sync.deliverAll(sync.plan(TABLE, blocked, setOf(ALICE), REPLACEMENT))

        sync.delivered(oldClear)

        assertEquals(listOf(marker(ALICE, payload(), REPLACEMENT)), sync.planClear(TABLE))
    }

    /**
     * 記下所有標示已送到。
     *
     * @param deliveries 要記下的標示。
     * @return [deliveries]。
     */
    private fun TableSpaceObstructionSync<Uuid>.deliverAll(deliveries: List<TableSpaceObstructionDelivery<Uuid>>): List<TableSpaceObstructionDelivery<Uuid>> = deliveries.onEach(::delivered)

    /**
     * 建立送給收件者的標示。
     *
     * @param recipient 收件者。
     * @param payload 標示內容。
     * @param source 產生標示的位置條目。
     * @return 標示。
     */
    private fun marker(recipient: Uuid, payload: TableSpaceObstructionPayloadDto, source: TableLocationEntry = SOURCE) = TableSpaceObstructionDelivery(TABLE, recipient, payload, source)

    /**
     * 建立測試桌子的標示。
     *
     * @param cells 被擋住的格子。
     * @return 測試桌子的標示。
     */
    private fun payload(vararg cells: TableSpaceCellDto): TableSpaceObstructionPayloadDto = TableSpaceObstructionPayloadDto(tableId = TABLE.toString(), dimensionId = DIMENSION, cells = cells.toList())

    /** 測試用的桌子、玩家與格子。 */
    private companion object {
        /** 測試桌子。 */
        val TABLE: Uuid = Uuid.parse("00000000-0000-0000-0000-000000000001")

        /** 測試玩家。 */
        val ALICE: Uuid = Uuid.parse("00000000-0000-0000-0000-00000000000a")

        /** 測試玩家。 */
        val BOB: Uuid = Uuid.parse("00000000-0000-0000-0000-00000000000b")

        /** 測試玩家。 */
        val CAROL: Uuid = Uuid.parse("00000000-0000-0000-0000-00000000000c")

        /** 測試維度。 */
        const val DIMENSION: String = "minecraft:overworld"

        /** 測試桌子的位置條目。 */
        val SOURCE = TableLocationEntry(TABLE, TableLocation(DIMENSION, 0, 64, 0), revision = 1L)

        /** 同一張桌子之後的另一個位置條目，內容與 [SOURCE] 相同但不是同一個物件。 */
        val REPLACEMENT = TableLocationEntry(TABLE, TableLocation(DIMENSION, 0, 64, 0), revision = 1L)

        /** 擺牌層的一格。 */
        val CELL_A = TableSpaceCellDto(0, 65, 0)

        /** 擺牌層的另一格。 */
        val CELL_B = TableSpaceCellDto(1, 65, 0)
    }
}
