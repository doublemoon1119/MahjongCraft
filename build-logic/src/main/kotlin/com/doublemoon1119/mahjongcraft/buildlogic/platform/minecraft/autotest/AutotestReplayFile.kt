package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.security.MessageDigest

/**
 * 讀取並驗證自動測試寫進報告資料夾的整理後牌譜檔（整理格式 [NORMALIZATION] 版）。
 *
 * 能保證的範圍：
 * - 檔案的位元組完整：雜湊與交易數由這裡讀進的位元組重算，與報告記錄的值比較。
 * - 檔案放在報告中這個規則與場次的位置（檔名依寫出端的命名），內容的規則、座位數與最後一局的局號也與報告相符。
 * - 不能證明的：整理後的內容不含 runId 內的場次識別碼，所以同一條規則、最後一局相同的另一場牌譜，或少了最後幾筆交易而
 *   重算了雜湊與筆數的牌譜，放進這個位置時無法分辨；這一點信任寫出端在同一個報告資料夾內的登錄。
 *
 * 讀取有上限（[Limits]）：位元組數、解碼後的字元數、巢狀深度與值的個數；超過時不建立 JSON 樹。問題說明都截短，
 * 不會因為內容很大而佔用大量記憶體。
 */
internal object AutotestReplayFile {
    /** 支援的整理格式版本。 */
    const val NORMALIZATION: Long = 4L

    /** 寫出端允許的字元數（UTF-16 字元）上限。 */
    const val MAX_CHARS: Long = 32L * 1024 * 1024

    /** 讀取的位元組上限：UTF-8 每個 UTF-16 字元最多 3 位元組。 */
    const val MAX_BYTES: Long = MAX_CHARS * 3

    /** 巢狀深度上限，與寫出端讀取牌譜的深度上限相同。 */
    const val MAX_DEPTH: Int = 64

    /** 值的個數上限。 */
    const val MAX_VALUES: Long = 4_000_000L

    /** 差異說明中每個值最多的字數。 */
    private const val VALUE_PREVIEW = 200

    /** 問題說明最多的字數。 */
    private const val MESSAGE = 500

    /** 問題說明中每個欄位名稱最多的字數。 */
    private const val KEY_PREVIEW = 40

    /** 問題說明中最多列出的欄位或局號數。 */
    private const val LISTED = 5

    /** 可以直接以 `.名稱` 寫進位置的欄位名稱。 */
    private val PLAIN_KEY = Regex("[A-Za-z_][A-Za-z0-9_]*")

    /** JSON 的數字。 */
    private val NUMBER = Regex("-?(0|[1-9][0-9]*)(\\.[0-9]+)?([eE][+-]?[0-9]+)?")

    /** 牌譜檔所在的資料夾。 */
    private const val FOLDER = "replays"

    /** 頂層欄位。 */
    private val TOP_KEYS = setOf("flow", "normalization", "players", "rounds", "rule")

    /** 玩家欄位。 */
    private val PLAYER_KEYS = setOf("seat", "id", "ai")

    /** 規則欄位。 */
    private val RULE_KEYS = setOf("typeKey", "payload")

    /** 局的欄位。 */
    private val ROUND_KEYS = setOf("initial", "number", "tiles", "transactions")

    /** 交易的欄位。 */
    private val TRANSACTION_KEYS = setOf("actors", "facts", "frames", "newTiles", "opening", "projection")

    /**
     * 讀取的上限。
     *
     * @property bytes 位元組數。
     * @property chars 解碼後的字元數。
     * @property depth 巢狀深度。
     * @property values 值的個數，物件的欄位名稱不算。
     */
    data class Limits(val bytes: Long = MAX_BYTES, val chars: Long = MAX_CHARS, val depth: Int = MAX_DEPTH, val values: Long = MAX_VALUES)

    /**
     * 一份驗證過的牌譜檔。
     *
     * @property document 內容。
     * @property sha256 讀進的位元組的 SHA-256，十六進位小寫。
     * @property transactionCount 各局交易筆數的總和。
     * @property lastRound 最後一局的局號。
     */
    class Valid(val document: JsonObject, val sha256: String, val transactionCount: Long, val lastRound: Long)

    /**
     * 寫出端給這一場牌譜檔的相對路徑。
     *
     * @param rule 規則識別碼。
     * @param ordinal 這張牌桌的第幾場，從 0 起算。
     * @return 相對於報告資料夾的路徑。
     */
    fun fileName(rule: String, ordinal: Int): String = "$FOLDER/${rule.replace(':', '-').replace('/', '-')}-$ordinal.json"

    /**
     * 讀取並驗證一份牌譜檔。
     *
     * @param path 檔案。
     * @param rule 這一場的規則識別碼。
     * @param seats 這條規則的座位數。
     * @param limits 讀取的上限。
     * @return 驗證過的內容；內容不符合或讀取失敗時是說明問題的失敗，說明已截短。
     */
    fun read(path: Path, rule: String, seats: Int, limits: Limits = Limits()): Result<Valid> = try {
        Result.success(readOrThrow(path, rule, seats, limits))
    } catch (invalid: IllegalArgumentException) {
        Result.failure(IllegalArgumentException(bounded(invalid.message.orEmpty())))
    } catch (unreadable: IOException) {
        Result.failure(IOException(bounded(unreadable.toString())))
    }

    /**
     * 報告資料夾中一個牌譜檔的實際路徑。以實際路徑確認：連結到報告資料夾以外的檔案不算。
     *
     * @param folder 報告資料夾。
     * @param file 相對於報告資料夾的路徑。
     * @return 實際路徑；不存在、不是一般檔案或在報告資料夾以外時為 null。
     */
    fun resolveInside(folder: File, file: String): Path? = runCatching {
        folder.resolve(file).toPath().toRealPath().takeIf { it.startsWith(folder.toPath().toRealPath()) && Files.isRegularFile(it, LinkOption.NOFOLLOW_LINKS) }
    }.getOrNull()

    /**
     * 截短一段說明。
     *
     * @param text 說明。
     * @param limit 最多的字數。
     * @return 不超過 [limit] 字（加上省略號）的說明。
     */
    fun bounded(text: String, limit: Int = MESSAGE): String = if (text.length <= limit) text else text.take(limit) + "…"

    /**
     * 計算文字的巢狀深度與值的個數，不遞迴，也不建立 JSON 樹。超過上限時立刻停止。
     *
     * @param text 內容。
     * @param limits 上限。
     * @return 最大深度與值的個數（物件的欄位名稱不算）。
     * @throws IllegalArgumentException 超過上限時。
     */
    fun structure(text: String, limits: Limits = Limits()): Pair<Int, Long> {
        // 每一層是不是陣列；物件裡逗號之後是欄位名稱，陣列裡是值。
        val containers = ArrayDeque<Boolean>()
        var maxDepth = 0
        var values = 0L
        var expectValue = true
        var inString = false
        var escaped = false
        for (char in text) {
            if (inString) {
                when {
                    escaped -> escaped = false
                    char == '\\' -> escaped = true
                    char == '"' -> inString = false
                }
                continue
            }
            when (char) {
                ' ', '\t', '\n', '\r' -> Unit
                ':' -> expectValue = true
                ',' -> expectValue = containers.lastOrNull() == true
                '}', ']' -> {
                    containers.removeLastOrNull()
                    expectValue = false
                }
                else -> {
                    if (expectValue) {
                        values++
                        require(values <= limits.values) { "The replay file has more than ${limits.values} values" }
                    }
                    when (char) {
                        '{', '[' -> {
                            require(containers.size < limits.depth) { "The replay file nests deeper than ${limits.depth} levels" }
                            containers.addLast(char == '[')
                            maxDepth = maxOf(maxDepth, containers.size)
                            expectValue = char == '['
                        }
                        '"' -> {
                            inString = true
                            expectValue = false
                        }
                        else -> expectValue = false
                    }
                }
            }
        }
        return maxDepth to values
    }

    /**
     * 找出兩份內容第一個不同的地方：先比標頭（`flow`、`players`、`rule`），再逐局比共同的前段（每局依序比 `initial`、
     * `number`、`tiles` 與交易），最後才看哪一邊多出局或交易。位置以陣列索引（從 0 起算）寫出，另註明記錄的局號。
     *
     * @param a A 邊，已通過驗證。
     * @param b B 邊，已通過驗證。
     * @return 說明；內容相同時為 null。
     */
    fun firstDifference(a: JsonObject, b: JsonObject): String? {
        for (key in listOf("flow", "players", "rule")) {
            difference(key, a[key], b[key])?.let { (path, detail) -> return "$path: $detail" }
        }
        val roundsA = a.getValue("rounds") as JsonArray
        val roundsB = b.getValue("rounds") as JsonArray
        for (index in 0 until minOf(roundsA.size, roundsB.size)) {
            val roundA = roundsA[index] as JsonObject
            val roundB = roundsB[index] as JsonObject
            val note = if (roundA["number"] == roundB["number"]) {
                " (round number ${roundA["number"]})"
            } else {
                " (round numbers A ${roundA["number"]}, B ${roundB["number"]})"
            }
            for (key in listOf("initial", "number", "tiles")) {
                difference("rounds[$index].$key", roundA[key], roundB[key])?.let { (path, detail) -> return "$path$note: $detail" }
            }
            val transactionsA = roundA.getValue("transactions") as JsonArray
            val transactionsB = roundB.getValue("transactions") as JsonArray
            difference("rounds[$index].transactions", transactionsA, transactionsB, unit = "transactions")
                ?.let { (path, detail) -> return "$path$note: $detail" }
        }
        if (roundsA.size != roundsB.size) {
            val longer = if (roundsA.size > roundsB.size) roundsA else roundsB
            val numbers = longer.drop(minOf(roundsA.size, roundsB.size)).map { (it as JsonObject)["number"] }
            return "rounds: ${extra(roundsA.size, roundsB.size, "rounds")}; their round numbers are " +
                numbers.take(LISTED).joinToString() + if (numbers.size > LISTED) ", …" else ""
        }
        return null
    }

    /**
     * 讀取並驗證，問題以例外拋出。
     *
     * @param path 檔案。
     * @param rule 這一場的規則識別碼。
     * @param seats 這條規則的座位數。
     * @param limits 讀取的上限。
     * @return 驗證過的內容。
     * @throws IllegalArgumentException 內容不符合時。
     * @throws IOException 讀取失敗時。
     */
    private fun readOrThrow(path: Path, rule: String, seats: Int, limits: Limits): Valid {
        val bytes = Files.newInputStream(path).use { it.readNBytes((limits.bytes + 1).toInt()) }
        require(bytes.size <= limits.bytes) { "The replay file is larger than ${limits.bytes} bytes" }
        val text = try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (malformed: CharacterCodingException) {
            throw IllegalArgumentException("The replay file is not valid UTF-8: $malformed", malformed)
        }
        require(text.length <= limits.chars) { "The replay file has more than ${limits.chars} characters" }
        structure(text, limits)
        val document = try {
            Json.parseToJsonElement(text)
        } catch (malformed: IllegalArgumentException) {
            throw IllegalArgumentException("The replay file is not JSON: ${malformed.message}", malformed)
        } as? JsonObject ?: throw IllegalArgumentException("The replay file is not a JSON object")
        // 解析器會把沒有引號的字當成值收下，正規序列化也會原樣寫回，所以另外檢查每個不是字串的值都合乎 JSON。
        checkLiterals(document)
        require(canonical(document) == text) { "The replay file is not in its normalized form (sorted keys, no whitespace)" }
        val (transactions, lastRound) = checkSchema(document, rule, seats)
        val sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        return Valid(document, sha256, transactions, lastRound)
    }

    /**
     * 確認每個不是字串的值都是 JSON 的數字、`true`、`false` 或 `null`。深度已由 [structure] 限制。
     *
     * @param element 內容。
     * @throws IllegalArgumentException 有不合法的值時。
     */
    private fun checkLiterals(element: JsonElement) {
        when (element) {
            is JsonObject -> element.values.forEach(::checkLiterals)
            is JsonArray -> element.forEach(::checkLiterals)
            is JsonPrimitive -> if (!element.isString && element !is JsonNull) {
                val content = element.content
                require(content == "true" || content == "false" || NUMBER.matches(content)) { "The replay file has an invalid JSON value ${preview(element)}" }
            }
        }
    }

    /**
     * 依寫出端的格式驗證內容。
     *
     * @param document 內容。
     * @param rule 這一場的規則識別碼。
     * @param seats 這條規則的座位數。
     * @return 交易總數與最後一局的局號。
     * @throws IllegalArgumentException 不符合時。
     */
    private fun checkSchema(document: JsonObject, rule: String, seats: Int): Pair<Long, Long> {
        requireKeys("The replay file", document, TOP_KEYS)
        require(document["flow"] is JsonObject) { "flow is not an object" }
        require(document["normalization"].long() == NORMALIZATION) { "Unsupported normalization ${document["normalization"]}" }
        val players = document["players"] as? JsonArray ?: throw IllegalArgumentException("players is not an array")
        require(players.size == seats) { "The replay has ${players.size} players; the rule has $seats seats" }
        players.forEachIndexed { seat, element ->
            val player = element as? JsonObject ?: throw IllegalArgumentException("players[$seat] is not an object")
            requireKeys("players[$seat]", player, PLAYER_KEYS)
            require(player["seat"].long() == seat.toLong()) { "players[$seat].seat is ${player["seat"]}" }
            require(player["id"].isString()) { "players[$seat].id is not a string" }
            require(player["ai"] == JsonNull || player["ai"].isString()) { "players[$seat].ai is not a string or null" }
        }
        val ruleObject = document["rule"] as? JsonObject ?: throw IllegalArgumentException("rule is not an object")
        requireKeys("rule", ruleObject, RULE_KEYS)
        val typeKey = (ruleObject["typeKey"] as? JsonPrimitive)?.takeIf { it.isString }?.content
        require(typeKey == "$rule/rule_config") { "The replay is for rule type $typeKey; expected $rule/rule_config" }
        require(ruleObject["payload"] is JsonObject) { "rule.payload is not an object" }
        val rounds = document["rounds"] as? JsonArray ?: throw IllegalArgumentException("rounds is not an array")
        require(rounds.isNotEmpty()) { "The replay has no rounds" }
        var transactions = 0L
        var lastRound = 0L
        rounds.forEachIndexed { index, element ->
            val round = element as? JsonObject ?: throw IllegalArgumentException("rounds[$index] is not an object")
            requireKeys("rounds[$index]", round, ROUND_KEYS)
            require(round["initial"] is JsonObject) { "rounds[$index].initial is not an object" }
            lastRound = round["number"].long()?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }
                ?: throw IllegalArgumentException("rounds[$index].number is not a 32-bit integer")
            require(round["tiles"] is JsonArray) { "rounds[$index].tiles is not an array" }
            val list = round["transactions"] as? JsonArray ?: throw IllegalArgumentException("rounds[$index].transactions is not an array")
            require(list.isNotEmpty()) { "rounds[$index] has no transactions" }
            list.forEachIndexed { position, item -> checkTransaction("rounds[$index].transactions[$position]", item, opening = position == 0, seats = seats) }
            transactions += list.size
        }
        return transactions to lastRound
    }

    /**
     * 驗證一筆交易。
     *
     * @param path 位置，寫進問題說明。
     * @param element 交易。
     * @param opening 這筆是否應開啟該局。
     * @param seats 座位數；動作者是座位索引。
     * @throws IllegalArgumentException 不符合時。
     */
    private fun checkTransaction(path: String, element: JsonElement, opening: Boolean, seats: Int) {
        val transaction = element as? JsonObject ?: throw IllegalArgumentException("$path is not an object")
        requireKeys(path, transaction, TRANSACTION_KEYS)
        val actors = transaction["actors"] as? JsonArray ?: throw IllegalArgumentException("$path.actors is not an array")
        require(actors.all { it == JsonNull || it.long() in 0L until seats }) { "$path.actors has a value that is not a seat index or null" }
        val facts = transaction["facts"] as? JsonArray ?: throw IllegalArgumentException("$path.facts is not an array")
        require(facts.all { it is JsonObject }) { "$path.facts has a value that is not an object" }
        require(actors.size == facts.size) { "$path has ${actors.size} actors for ${facts.size} facts" }
        val frames = transaction["frames"] as? JsonArray ?: throw IllegalArgumentException("$path.frames is not an array")
        require(frames.all { it is JsonObject }) { "$path.frames has a value that is not an object" }
        require(transaction["newTiles"] is JsonArray) { "$path.newTiles is not an array" }
        require((transaction["opening"] as? JsonPrimitive)?.takeIf { !it.isString }?.booleanOrNull == opening) { "$path.opening should be $opening" }
        require(transaction["projection"] is JsonObject) { "$path.projection is not an object" }
    }

    /**
     * 確認物件恰有這些欄位。
     *
     * @param what 物件的說明。
     * @param value 物件。
     * @param keys 應有的欄位。
     * @throws IllegalArgumentException 不符合時。
     */
    private fun requireKeys(what: String, value: JsonObject, keys: Set<String>) {
        if (value.keys == keys) return
        val describe = { names: Collection<String> -> names.sorted().take(LISTED).joinToString { shortKey(it) } + if (names.size > LISTED) ", …" else "" }
        throw IllegalArgumentException("$what has unexpected fields [${describe(value.keys - keys)}] and lacks [${describe(keys - value.keys)}]")
    }

    /**
     * 問題說明中的欄位名稱。
     *
     * @param key 欄位名稱。
     * @return 截短並加上引號的名稱。
     */
    private fun shortKey(key: String): String = JsonPrimitive(if (key.length <= KEY_PREVIEW) key else key.take(KEY_PREVIEW) + "…").toString()

    /**
     * 寫出端的正規序列化：物件欄位依名稱排序、陣列保持順序、不排版。
     *
     * @param element 內容。
     * @return 序列化的文字。
     */
    private fun canonical(element: JsonElement): String = buildString { appendCanonical(element, limit = Long.MAX_VALUE) }

    /**
     * 把內容依正規序列化寫進這個字串；長度超過 [limit] 後不再寫。
     *
     * @receiver 寫入的字串。
     * @param element 內容。
     * @param limit 寫到這個長度就停止。
     */
    private fun StringBuilder.appendCanonical(element: JsonElement, limit: Long) {
        if (length > limit) return
        when (element) {
            is JsonObject -> {
                append('{')
                element.entries.sortedBy { it.key }.forEachIndexed { index, (key, value) ->
                    if (length > limit) return
                    if (index > 0) append(',')
                    append(JsonPrimitive(key).toString()).append(':')
                    appendCanonical(value, limit)
                }
                append('}')
            }
            is JsonArray -> {
                append('[')
                element.forEachIndexed { index, value ->
                    if (length > limit) return
                    if (index > 0) append(',')
                    appendCanonical(value, limit)
                }
                append(']')
            }
            is JsonPrimitive -> append(element.toString())
        }
    }

    /**
     * 兩個值第一個不同的葉節點：物件依欄位名稱順序、陣列依順序深入，陣列先比共同的前段。
     *
     * @param path 目前的位置。
     * @param a A 邊的值；不存在時為 null。
     * @param b B 邊的值；不存在時為 null。
     * @param unit 陣列長度不同時，說明中項目的名稱。
     * @return 不同的位置與說明；相同時為 null。
     */
    private fun difference(path: String, a: JsonElement?, b: JsonElement?, unit: String = "items"): Pair<String, String>? = when {
        a is JsonObject && b is JsonObject -> (a.keys + b.keys).sorted().firstNotNullOfOrNull { key -> difference(path + segment(key), a[key], b[key]) }
        a is JsonArray && b is JsonArray -> (0 until minOf(a.size, b.size)).firstNotNullOfOrNull { index -> difference("$path[$index]", a[index], b[index]) }
            ?: if (a.size != b.size) path to extra(a.size, b.size, unit) else null
        a == b -> null
        else -> path to "A ${preview(a)}, B ${preview(b)}"
    }

    /**
     * 位置中的一個欄位：一般名稱寫成 `.名稱`，含標點等的名稱寫成 `["名稱"]`，避免與巢狀位置混淆。
     *
     * @param key 欄位名稱。
     * @return 位置片段。
     */
    private fun segment(key: String): String = if (PLAIN_KEY.matches(key) && key.length <= KEY_PREVIEW) ".$key" else "[${shortKey(key)}]"

    /**
     * 共同前段相同、一邊較長時的說明。
     *
     * @param sizeA A 邊的項目數。
     * @param sizeB B 邊的項目數。
     * @param unit 項目的名稱。
     * @return 說明，寫明哪一邊從哪個索引起多出來。
     */
    private fun extra(sizeA: Int, sizeB: Int, unit: String): String {
        val common = minOf(sizeA, sizeB)
        val side = if (sizeA > sizeB) "A" else "B"
        return "A has $sizeA $unit, B has $sizeB; the first $common are the same and $side has extra $unit from index $common"
    }

    /**
     * 差異說明中的值。
     *
     * @param value 值；不存在時為 null。
     * @return 截短的文字。
     */
    private fun preview(value: JsonElement?): String {
        val text = value?.let { buildString { appendCanonical(it, limit = VALUE_PREVIEW.toLong()) } } ?: "(missing)"
        return if (text.length <= VALUE_PREVIEW) text else text.take(VALUE_PREVIEW) + "…"
    }

    /**
     * 整數值。
     *
     * @receiver JSON 值。
     * @return 整數；不是整數時為 null。
     */
    private fun JsonElement?.long(): Long? = (this as? JsonPrimitive)?.takeIf { !it.isString && it !is JsonNull }?.longOrNull

    /**
     * 是否為字串。
     *
     * @receiver JSON 值。
     * @return 是字串時為 true。
     */
    private fun JsonElement?.isString(): Boolean = (this as? JsonPrimitive)?.isString == true
}
