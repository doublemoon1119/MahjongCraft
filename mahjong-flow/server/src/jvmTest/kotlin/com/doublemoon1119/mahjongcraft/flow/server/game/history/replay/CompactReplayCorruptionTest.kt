package com.doublemoon1119.mahjongcraft.flow.server.game.history.replay

import com.doublemoon1119.mahjongcraft.flow.common.error.platform.ExtensionFailurePolicy
import com.doublemoon1119.mahjongcraft.flow.common.game.history.platform.HistoryOutboxEvent
import com.doublemoon1119.mahjongcraft.flow.common.game.history.replay.HistoryRoundPosition
import com.doublemoon1119.mahjongcraft.flow.server.game.automation.AiDecisionExecutor
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessFlowHistoryRuntime
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.HeadlessHistoryMatchRunner
import com.doublemoon1119.mahjongcraft.flow.server.game.history.generation.TestHeadlessHistoryScenarios
import com.doublemoon1119.mahjongcraft.format.persistence.history.HistoryRecordingPersistenceMapper
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayCodec
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayDictionary
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.CompactReplayRoundReader
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayPresentationNotes
import com.doublemoon1119.mahjongcraft.format.persistence.history.replay.ReplayReadResult
import com.doublemoon1119.mahjongcraft.rules.testing.bundledPersistenceRegistries
import com.doublemoon1119.mahjongcraft.rules.testing.seededRandomMoveHeadlessFlowRegistries
import com.doublemoon1119.mahjongcraft.testing.flow.common.game.testMatchSeed
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

/**
 * 把一份正式編碼的牌譜（只留第一局，讓測試跑得快）逐欄位弄壞，確認讀取端不會讀出錯誤內容，也不會讓意料外的例外中斷伺服器。
 *
 * - 每種欄位位置（同一位置在不同交易中重複出現時只取第一次）都試過刪除、改成空值、清單少一項或多一項、數字超出範圍等損壞。
 *   這些損壞可能讓牌譜仍然合法但內容不同，所以只要求讀取端回報讀得到或讀不到，不得丟出其他例外。
 * - 欄位的結構換成另一種（物件變清單、清單變物件、單一值包成清單、容器換成文字），以及指向不存在字典項目的字串引用：
 *   讀取端必須拒絕，或讀出和原本完全相同的內容（讀取端不使用的欄位）。
 * - 字典封套本身的欄位字典、字串字典與資料樹也照同樣方式損壞。
 */
class CompactReplayCorruptionTest {
    /** 牌譜內容的每種欄位損壞後都會被拒絕，或讀出和原本相同的內容。 */
    @Test
    fun `damaged replay content is refused or reads the same`() = runTest(timeout = 5.minutes) {
        val replay = playedReplay()
        val content = CompactReplayDictionary.decode(replay.document.getValue(PAYLOAD).jsonObject)
        val problems = mutableListOf<String>()

        representativeNodes(content).forEach { node ->
            mutations(node, encodedLayer = false).forEach { mutation ->
                val damaged = replace(content, node.path, mutation.replacement)
                val document = JsonObject(replay.document + (PAYLOAD to CompactReplayDictionary.encode(damaged)))
                check(replay, document, lastTransactionAffectedBy(node.path), mutation, node.path)?.let(problems::add)
            }
        }

        assertTrue(problems.isEmpty(), problems.joinToString(separator = "\n"))
    }

    /** 字典封套的欄位字典、字串字典與資料樹損壞後都會被拒絕，或讀出和原本相同的內容。 */
    @Test
    fun `damaged dictionary envelope is refused or reads the same`() = runTest(timeout = 5.minutes) {
        val replay = playedReplay()
        val problems = mutableListOf<String>()

        representativeNodes(replay.document).filter { it.path.size <= ENVELOPE_DEPTH }.forEach { node ->
            mutations(node, encodedLayer = true).forEach { mutation ->
                val damaged = replace(replay.document, node.path, mutation.replacement)
                if (damaged !is JsonObject) return@forEach
                check(replay, damaged, null, mutation, node.path)?.let(problems::add)
            }
        }
        renamedKeyDocuments(replay.document).forEach { (description, document) ->
            check(replay, document, null, Mutation(description, JsonNull, strict = true), emptyList())?.let(problems::add)
        }

        assertTrue(problems.isEmpty(), problems.joinToString(separator = "\n"))
    }

    /**
     * 讀取弄壞的牌譜並和原本的內容比對。
     *
     * @param replay 原本的牌譜。
     * @param document 弄壞的牌譜。
     * @param through 讀到第幾筆交易為止；null 時讀完整局。
     * @param mutation 這次的損壞。
     * @param path 損壞的位置。
     * @return 不符合預期時的說明，符合時為 null。
     */
    private suspend fun check(replay: PlayedReplay, document: JsonObject, through: Int?, mutation: Mutation, path: List<Step>): String? {
        val label = "${mutation.description} at ${path.joinToString(separator = "/")}"
        val read = try {
            readContent(document, replay.matchId, replay.roundNumber, through)
        } catch (failure: IllegalArgumentException) {
            return "$label: reader threw $failure"
        } catch (failure: IllegalStateException) {
            return "$label: reader threw $failure"
        } catch (failure: IndexOutOfBoundsException) {
            return "$label: reader threw $failure"
        } catch (failure: ClassCastException) {
            return "$label: reader threw $failure"
        } catch (failure: NullPointerException) {
            return "$label: reader threw $failure"
        }
        headerFailure(document, replay.matchId)?.let { return "$label: $it" }
        return when {
            !mutation.strict -> null
            read == null -> null
            read != baseline(replay, through) -> "$label: damaged replay read back different content"
            else -> null
        }
    }

    /**
     * 讀取牌譜的 header 與局資料，確認只丟出讀取端會轉成「讀不到」的例外。
     *
     * @param document 牌譜。
     * @param matchId 對局識別碼。
     * @return 丟出其他例外時的說明，否則為 null。
     */
    private fun headerFailure(document: JsonObject, matchId: Uuid): String? = try {
        CompactReplayCodec.decodeHeader(document, matchId)
        CompactReplayCodec.decodeCompact(document)
        null
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: IllegalStateException) {
        null
    } catch (_: NoSuchElementException) {
        null
    } catch (_: ArithmeticException) {
        null
    } catch (failure: IndexOutOfBoundsException) {
        "codec threw $failure"
    } catch (failure: ClassCastException) {
        "codec threw $failure"
    } catch (failure: NullPointerException) {
        "codec threw $failure"
    }

    /**
     * 讀出一局的交易與每個位置的桌況（包括中間段落），讀到指定的交易為止。
     *
     * @param document 牌譜。
     * @param matchId 對局識別碼。
     * @param round 局序號。
     * @param through 讀到第幾筆交易為止；null 時讀完整局。
     * @return 讀到的內容；任一讀取失敗時為 null。
     */
    private suspend fun readContent(document: JsonObject, matchId: Uuid, round: Int, through: Int?): List<Any>? {
        val reader = CompactReplayRoundReader(bundledPersistenceRegistries().componentViews)
        val content = mutableListOf<Any>()
        var start: Int? = 0
        var transactionCount = 0
        while (start != null && (through == null || start <= through)) {
            val page = reader.readEvents(document, matchId, round, start, PAGE_SIZE) as? ReplayReadResult.Success ?: return null
            content.add(page.value)
            transactionCount = page.value.transactionCount
            start = page.value.nextTransactionIndex
        }
        val positions = (if (through == null) transactionCount else minOf(transactionCount, through + 1)) + 1
        val states = reader.readStates(document, matchId, round, HistoryRoundPosition.Initial, positions, includeStepFrames = true)
        content.addAll((states as? ReplayReadResult.Success ?: return null).value)
        return content
    }

    /**
     * 跑一場固定種子的對局並編碼成牌譜。
     *
     * @return 只留第一局的牌譜。
     */
    private suspend fun playedReplay(): PlayedReplay {
        val runtime = HeadlessFlowHistoryRuntime.create(
            scenario = TestHeadlessHistoryScenarios.RIICHI_EAST,
            registries = seededRandomMoveHeadlessFlowRegistries(SEED),
            decisionExecutor = AiDecisionExecutor.direct(failurePolicy = ExtensionFailurePolicy.Default),
            matchSeed = testMatchSeed(SEED),
        )
        val events = mutableListOf<HistoryOutboxEvent>()
        HeadlessHistoryMatchRunner(runtime).events().collect { progress ->
            events += progress.events
            runtime.store.acknowledgeHistoryEvents(progress.events.map { it.matchId to it.sequence }.toSet())
        }
        val registries = bundledPersistenceRegistries()
        val full = CompactReplayCodec.encodeCompact(events, HistoryRecordingPersistenceMapper(registries), registries, ReplayPresentationNotes.NONE)
        val fullContent = CompactReplayDictionary.decode(full.getValue(PAYLOAD).jsonObject).jsonObject
        val firstRound = JsonObject(fullContent + (ROUNDS to JsonArray(fullContent.getValue(ROUNDS).jsonArray.take(1))))
        val document = JsonObject(full + (PAYLOAD to CompactReplayDictionary.encode(firstRound)))
        val matchId = events.first().matchId
        return PlayedReplay(document, matchId, CompactReplayCodec.decodeRounds(document).single().number)
    }

    /**
     * 列出每種欄位位置第一次出現的節點。位置以欄位名稱與「清單中的某一項」表示，所以不同局、不同交易中的同一種欄位只取一次。
     *
     * @param root 要走訪的 JSON。
     * @return 代表節點，依走訪順序。
     */
    private fun representativeNodes(root: JsonElement): List<Node> {
        val seen = mutableSetOf<List<String>>()
        val nodes = mutableListOf<Node>()
        fun visit(element: JsonElement, path: List<Step>, parentIsObject: Boolean) {
            val shape = path.map { step -> if (step is Step.Index) "*" else (step as Step.Key).name }
            if (path.isNotEmpty() && seen.add(shape)) nodes += Node(path, element, parentIsObject)
            when (element) {
                is JsonObject -> element.forEach { (key, child) -> visit(child, path + Step.Key(key), parentIsObject = true) }
                is JsonArray -> element.forEachIndexed { index, child -> visit(child, path + Step.Index(index), parentIsObject = false) }
                else -> Unit
            }
        }
        visit(root, emptyList(), parentIsObject = false)
        return nodes
    }

    /**
     * 為一個節點列出要試的損壞。
     *
     * @param node 節點。
     * @param encodedLayer 節點是否在字典封套中；封套中的字串可能是字典引用。
     * @return 損壞清單。
     */
    private fun mutations(node: Node, encodedLayer: Boolean): List<Mutation> = buildList {
        val element = node.element
        if (node.parentIsObject) add(Mutation("remove", null, strict = false))
        add(Mutation("null", JsonNull, strict = false))
        when (element) {
            is JsonObject -> {
                add(Mutation("object to array", JsonArray(emptyList()), strict = true))
                add(Mutation("object to text", JsonPrimitive("x"), strict = true))
            }
            is JsonArray -> {
                add(Mutation("array to object", JsonObject(emptyMap()), strict = true))
                add(Mutation("array to text", JsonPrimitive("x"), strict = true))
                if (element.isNotEmpty()) {
                    add(Mutation("drop last item", JsonArray(element.dropLast(1)), strict = false))
                    add(Mutation("repeat first item", JsonArray(element + element.first()), strict = false))
                }
            }
            is JsonPrimitive -> {
                add(Mutation("value to array", JsonArray(listOf(element)), strict = true))
                if (element.isString) {
                    add(Mutation("text to number", JsonPrimitive(7), strict = false))
                    if (encodedLayer && element.content.startsWith("~")) add(Mutation("unknown string reference", JsonPrimitive("~999999"), strict = true))
                } else if (element.longOrNull != null) {
                    add(Mutation("negative number", JsonPrimitive(-1), strict = false))
                    add(Mutation("number beyond Int", JsonPrimitive(Int.MAX_VALUE.toLong() + 1), strict = false))
                    add(Mutation("number to text", JsonPrimitive("x"), strict = false))
                }
            }
            JsonNull -> Unit
        }
    }

    /**
     * 把字典封套資料樹中第一個物件的第一個欄位名稱換成不存在或格式錯誤的字典索引。
     *
     * @param document 原本的牌譜。
     * @return 損壞說明與弄壞的牌譜。
     */
    private fun renamedKeyDocuments(document: JsonObject): List<Pair<String, JsonObject>> {
        val payload = document.getValue(PAYLOAD).jsonObject
        val data = payload.getValue(DATA).jsonObject
        val firstKey = data.keys.first()
        val keyCount = payload.getValue(KEY_DICTIONARY).jsonArray.size
        return listOf("$keyCount", "-1", "x", "").map { renamed ->
            val renamedData = JsonObject(data.entries.associate { (key, value) -> (if (key == firstKey) renamed else key) to value })
            "rename key $firstKey to '$renamed'" to JsonObject(document + (PAYLOAD to JsonObject(payload + (DATA to renamedData))))
        }
    }

    /**
     * 換掉或刪除指定位置的節點。
     *
     * @param root 原本的 JSON。
     * @param path 位置。
     * @param replacement 新節點；null 時刪除（只用於物件欄位）。
     * @return 換掉後的 JSON。
     */
    private fun replace(root: JsonElement, path: List<Step>, replacement: JsonElement?): JsonElement {
        if (path.isEmpty()) return replacement ?: JsonNull
        return when (val step = path.first()) {
            is Step.Key -> {
                val values = root.jsonObject.toMutableMap()
                if (path.size == 1 && replacement == null) values.remove(step.name) else values[step.name] = replace(values.getValue(step.name), path.drop(1), replacement)
                JsonObject(values)
            }
            is Step.Index -> {
                val values = root.jsonArray.toMutableList()
                values[step.index] = replace(values[step.index], path.drop(1), replacement)
                JsonArray(values)
            }
        }
    }

    /**
     * 找出要讀到第幾筆交易才看得到一個位置的損壞：交易內的損壞讀到那筆交易為止；
     * header 與開局資料在開局桌況和第一筆交易就會用到，讀到第一筆交易為止。
     *
     * @param path 牌譜內容中的位置。
     * @return 交易索引。
     */
    private fun lastTransactionAffectedBy(path: List<Step>): Int = if (path.size >= TRANSACTION_PATH_LENGTH && path[0] == Step.Key(ROUNDS) && path[2] == Step.Key(TRANSACTIONS)) (path[3] as Step.Index).index else 0

    /**
     * 原本的牌譜讀到指定交易為止的內容，同一個範圍只讀一次。
     *
     * @param replay 原本的牌譜。
     * @param through 讀到第幾筆交易為止；null 時讀完整局。
     * @return 原本的內容。
     */
    private suspend fun baseline(replay: PlayedReplay, through: Int?): List<Any> = replay.baselines[through] ?: checkNotNull(readContent(replay.document, replay.matchId, replay.roundNumber, through)).also { replay.baselines[through] = it }

    /** JSON 中的一步：物件欄位或清單項目。 */
    private sealed interface Step {
        /**
         * 物件欄位。
         *
         * @property name 欄位名稱。
         */
        data class Key(val name: String) : Step {
            override fun toString(): String = name
        }

        /**
         * 清單項目。
         *
         * @property index 項目索引。
         */
        data class Index(val index: Int) : Step {
            override fun toString(): String = "$index"
        }
    }

    /**
     * 要弄壞的節點。
     *
     * @property path 節點位置。
     * @property element 節點原本的值。
     * @property parentIsObject 節點是否為物件欄位（可以刪除）。
     */
    private data class Node(val path: List<Step>, val element: JsonElement, val parentIsObject: Boolean)

    /**
     * 一種損壞。
     *
     * @property description 損壞說明。
     * @property replacement 換上的值；null 表示刪除欄位。
     * @property strict 讀取成功時內容是否必須和原本相同。
     */
    private data class Mutation(val description: String, val replacement: JsonElement?, val strict: Boolean)

    /**
     * 只留第一局的正式牌譜。
     *
     * @property document 牌譜。
     * @property matchId 對局識別碼。
     * @property roundNumber 這一局的局序號。
     */
    private class PlayedReplay(val document: JsonObject, val matchId: Uuid, val roundNumber: Int) {
        /** 依讀取範圍（讀到第幾筆交易，null 為整局）記下的原本內容。 */
        val baselines: MutableMap<Int?, List<Any>> = mutableMapOf()
    }

    private companion object {

        /** 決定對局種子與 AI 選擇的數字。 */
        const val SEED = 5

        /** 一次讀取的交易數上限。 */
        const val PAGE_SIZE = 20

        /** 字典封套只弄壞到第幾層：欄位字典、字串字典的每一項與資料樹的前兩層。 */
        const val ENVELOPE_DEPTH = 4

        /** 牌譜文件中字典封套的欄位（牌譜格式檔記錄的名稱）。 */
        const val PAYLOAD = "payload"

        /** 字典封套中的資料樹欄位。 */
        const val DATA = "d"

        /** 字典封套中的欄位字典。 */
        const val KEY_DICTIONARY = "k"

        /** 牌譜內容中的局清單欄位。 */
        const val ROUNDS = "rounds"

        /** 局資料中的交易清單欄位。 */
        const val TRANSACTIONS = "transactions"

        /** 交易內位置至少的長度：局清單、局索引、交易清單、交易索引。 */
        const val TRANSACTION_PATH_LENGTH = 4
    }
}
