package com.doublemoon1119.mahjongcraft.format.persistence.history.replay

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** 驗證 Replay 讀取資源記帳與限制檢查。 */
class ReplayReadBudgetTest {
    /** JSON 測試解析器。 */
    private val json = Json

    /** 預設限制應提供穩定的安全邊界。 */
    @Test
    fun `default limits expose the replay read contract`() {
        val limits = ReplayReadLimits()
        assertEquals(64, limits.maxDepth)
        assertEquals(1_000_000L, limits.maxInputNodes)
        assertEquals(1_000_000L, limits.maxProjectionNodes)
        assertEquals(32L * 1024L * 1024L, limits.maxExpandedStringBytes)
        assertEquals(8_000_000L, limits.maxWorkUnits)
        assertEquals(256L, limits.cancellationInterval)
    }

    /** 輸入節點與深度限制應拒絕超出上限的文件。 */
    @Test
    fun `input inspection enforces node and depth limits`() {
        val nodeBudget = ReplayReadBudget(ReplayReadLimits(maxInputNodes = 2), {})
        assertFailsWith<ReplayReadException> { nodeBudget.inspectInput(json.parseToJsonElement("[1,2]")) }

        val depthBudget = ReplayReadBudget(ReplayReadLimits(maxDepth = 2), {})
        assertFailsWith<ReplayReadException> { depthBudget.inspectInput(json.parseToJsonElement("[[1]]")) }
    }

    /** 投影節點與字串大小限制應拒絕超出上限的展開。 */
    @Test
    fun `projection inspection enforces live nodes and expanded strings`() {
        val nodeBudget = ReplayReadBudget(ReplayReadLimits(maxProjectionNodes = 1), {})
        assertFailsWith<ReplayReadException> { nodeBudget.inspectProjection(json.parseToJsonElement("[1]")) }

        val stringBudget = ReplayReadBudget(ReplayReadLimits(maxExpandedStringBytes = 3), {})
        stringBudget.expandedString("四")
        assertFailsWith<ReplayReadException> { stringBudget.expandedString("a") }
    }

    /** 工作單位應安全拒絕溢出並依間隔觸發取消檢查。 */
    @Test
    fun `charging checks cancellation and work limit`() {
        var checks = 0
        val budget = ReplayReadBudget(ReplayReadLimits(maxWorkUnits = 3, cancellationInterval = 2)) { checks++ }
        budget.charge(3)
        assertEquals(2, checks)
        assertFailsWith<ReplayReadException> { budget.charge(1) }
    }

    /** 診斷資料應累積節點、字串與交易統計。 */
    @Test
    fun `diagnostics report cumulative accounting`() {
        val budget = ReplayReadBudget(ReplayReadLimits(), {})
        budget.inspectProjection(json.parseToJsonElement("{\"name\":\"ok\"}"))
        assertEquals(0L, budget.diagnostics().expandedNodes)
        budget.expandedNode()
        budget.expandedNode()
        budget.expandedString("ok")
        budget.transactionRebuilt()
        val diagnostics = budget.diagnostics()
        assertEquals(2L, diagnostics.expandedNodes)
        assertEquals(2L, diagnostics.expandedStringBytes)
        assertEquals(1, diagnostics.transactionsRebuilt)
    }

    /** 有界套用與完整 decoder 使用同一套路徑規則（陣列索引以數字字串表示），結果相同。 */
    @Test
    fun `bounded patch shares the numeric string path grammar`() {
        val before = json.parseToJsonElement("{\"players\":[{\"score\":1}]}")
        val path = listOf(JsonPrimitive("players"), JsonPrimitive("0"), JsonPrimitive("score"))
        val operations = JsonArray(listOf(JsonArray(listOf(JsonPrimitive(0), JsonPrimitive(0), JsonPrimitive(20)))))
        assertEquals(FlatPatchCodec.apply(before, operations, listOf(path)), FlatPatchCodec.applyBounded(before, operations, listOf(path), ReplayReadBudget(ReplayReadLimits()) {}))
    }

    /** 加入原本不存在的欄位也須在配置前計入新節點，不能少算一個基底節點。 */
    @Test
    fun `patch rejects growth before replacing missing leaf`() {
        val before = JsonObject(emptyMap())
        val path = listOf(JsonPrimitive("added"))
        val operations = JsonArray(listOf(JsonArray(listOf(JsonPrimitive(0), JsonPrimitive(0), JsonArray(listOf(JsonPrimitive(1)))))))
        val failure = assertFailsWith<ReplayReadException> { FlatPatchCodec.applyBounded(before, operations, listOf(path), ReplayReadBudget(ReplayReadLimits(maxProjectionNodes = 2)) {}) }
        assertEquals(ReplayReadError.LIMIT_EXCEEDED, failure.error)
        assertEquals(JsonObject(emptyMap()), before)
    }

    /**
     * 各種操作混用後，存活節點數仍與實際結果相同：上限等於過程中最大的節點數時可以套用，少一個就拒絕。
     *
     * 操作依序是取代值、加入新欄位、附加一項、換掉中間一段、移除第一項、清空列表、刪除欄位，最後再加入一個欄位。
     * 節點最多的時候是最後一步，因此前面任何一步算錯都會改變這個界線。
     */
    @Test
    fun `live nodes stay exact across every operation`() {
        val before = json.parseToJsonElement("""{"list":[1,[2,3],4],"gone":{"a":[1,2]},"cleared":[5,[6]],"value":[7]}""")
        val paths = listOf("list", "gone", "cleared", "value", "added").map { listOf(JsonPrimitive(it)) }
        val operations = json.parseToJsonElement(
            string = """[[3,0,8],[4,0,{"x":[9]}],[0,4,3,[10,11]],[0,2,1,1,[12,[13]],2],[0,3,4],[2,5,2],[1,1],[4,0,[1,2,3,4,5,6,7,8,9,10,11,12]]]""",
        ) as JsonArray
        val after = FlatPatchCodec.apply(before, operations, paths)
        assertEquals(json.parseToJsonElement("""{"list":[12,[13],4,[10,11]],"cleared":[],"value":8,"added":[1,2,3,4,5,6,7,8,9,10,11,12]}"""), after)

        val largest = nodesOf(after)
        assertTrue(largest > nodesOf(before))
        assertEquals(after, FlatPatchCodec.applyBounded(before, operations, paths, ReplayReadBudget(ReplayReadLimits(maxProjectionNodes = largest)) {}))
        val failure = assertFailsWith<ReplayReadException> {
            FlatPatchCodec.applyBounded(before, operations, paths, ReplayReadBudget(ReplayReadLimits(maxProjectionNodes = largest - 1)) {})
        }
        assertEquals(ReplayReadError.LIMIT_EXCEEDED, failure.error)
    }

    /** 加入的內容放到所在位置後超過深度上限時拒絕，不必等到重新走訪整份投影。 */
    @Test
    fun `patch rejects content that becomes too deep in place`() {
        val before = json.parseToJsonElement("""{"list":[]}""")
        val paths = listOf(listOf(JsonPrimitive("list")))
        val operations = json.parseToJsonElement("[[0,4,0,[1]]]") as JsonArray
        FlatPatchCodec.applyBounded(before, operations, paths, ReplayReadBudget(ReplayReadLimits(maxDepth = 4)) {})
        val failure = assertFailsWith<ReplayReadException> {
            FlatPatchCodec.applyBounded(before, operations, paths, ReplayReadBudget(ReplayReadLimits(maxDepth = 3)) {})
        }
        assertEquals(ReplayReadError.LIMIT_EXCEEDED, failure.error)
    }

    /** 一筆交易的多個小操作只走訪一次整份投影，每個操作的工作量與投影大小無關。 */
    @Test
    fun `small operations do not walk the whole projection again`() {
        val untouched = JsonArray(List(UNTOUCHED_NODES) { JsonPrimitive(it) })
        val before = JsonObject(mapOf("untouched" to untouched, "score" to JsonPrimitive(0)))
        val operation = JsonArray(listOf(JsonPrimitive(0), JsonPrimitive(0), JsonPrimitive(1)))
        val budget = ReplayReadBudget(ReplayReadLimits()) {}
        FlatPatchCodec.applyBounded(before, JsonArray(List(REPEATED_OPERATIONS) { operation }), listOf(listOf(JsonPrimitive("score"))), budget)
        assertTrue(budget.diagnostics().workUnits < UNTOUCHED_NODES * 2L)
    }

    /** 字典展開而非重新檢查既有投影時，才累積展開節點與字串位元組。 */
    @Test
    fun `dictionary expansion accounts restored strings and nodes`() {
        val budget = ReplayReadBudget(ReplayReadLimits()) {}
        val encoded = CompactReplayDictionary.encode(json.parseToJsonElement("{\"name\":\"ok\"}"))
        val view = CompactReplayDictionary.open(encoded, budget)
        view.expand(view.data)
        assertEquals(2L, budget.diagnostics().expandedNodes)
        assertEquals(6L, budget.diagnostics().expandedStringBytes)
    }

    /**
     * 計算整棵樹的節點數。
     *
     * @param element 樹的根節點。
     * @return 包含根節點的節點總數。
     */
    private fun nodesOf(element: JsonElement): Long = 1L + when (element) {
        is JsonObject -> element.values.sumOf(::nodesOf)
        is JsonArray -> element.sumOf(::nodesOf)
        is JsonPrimitive -> 0L
    }

    private companion object {
        /** 操作不會碰到的節點數，遠大於一個操作本身的工作量。 */
        const val UNTOUCHED_NODES = 10_000

        /** 重複套用的操作數。 */
        const val REPEATED_OPERATIONS = 100
    }
}
