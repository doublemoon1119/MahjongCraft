package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.game.debug.autotest

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import net.minecraft.core.BlockPos

/**
 * 伺服器自動測試情境的定義，讀自 [RESOURCE]。遊戲內的測試程式照它擺桌、指派用途與執行步驟。
 *
 * - 加一條規則：在 [tables] 加一張桌，並把 [version] 加 1。
 * - 改步驟、用途或每場打法時同樣把 [version] 加 1；第二段只接手同一個情境與版本的第一段。
 *
 * @property scenario 情境名稱。
 * @property version 情境版本，寫進報告的執行身分。
 * @property tables 打牌用的牌桌，每條規則一張。
 * @property waitingSeat 第一段最後讓機器人坐在等待室的牌桌，以預設設定開房，不打牌。
 * @property idleGuests 加入負責無人操作結束的牌桌、和房主一起都不操作的機器人名稱，數量為那張牌桌的座位數減一。
 * @property roles 各種特殊用途由哪張牌桌負責，以牌桌名稱指定。
 * @property steps 兩段的步驟，依執行順序，各以 `<段>-shutdown` 結束。
 */
@Serializable
internal data class AutotestServerScenario(
    val scenario: String,
    val version: Int,
    val tables: List<Table>,
    val waitingSeat: WaitingSeat,
    val idleGuests: List<String>,
    val roles: Roles,
    val steps: Steps,
) {
    /**
     * 一張牌桌。
     *
     * @property name 牌桌名稱，在情境內唯一。
     * @property rule 規則模組識別碼。
     * @property seats 這條規則的座位數，與規則預設設定的人數相同。
     * @property bot 房主機器人的名稱。
     * @property position 牌桌控制方塊的位置，三個整數。
     * @property seeds 這張牌桌依序開的每一場對局的種子編號。
     */
    @Serializable
    data class Table(val name: String, val rule: String, val seats: Int, val bot: String, val position: List<Int>, val seeds: List<Int>) {
        /** @return 遊戲內使用的牌桌。 */
        fun toServerTable(): AutotestServerTable = AutotestServerTable(
            rule = rule,
            botName = bot,
            position = BlockPos(position[0], position[1], position[2]),
            seedNumbers = seeds,
        )
    }

    /**
     * 讓機器人坐在等待室的牌桌：以伺服器預設的房間設定開房，不開局，所以沒有規則、座位數與種子。
     *
     * @property name 牌桌名稱，在情境內唯一。
     * @property bot 房主機器人的名稱。
     * @property position 牌桌控制方塊的位置，三個整數。
     */
    @Serializable
    data class WaitingSeat(val name: String, val bot: String, val position: List<Int>) {
        /** @return 遊戲內使用的牌桌；規則只用在說明文字，不套用到房間。 */
        fun toServerTable(): AutotestServerTable = AutotestServerTable(
            rule = DEFAULT_ROOM,
            botName = bot,
            position = BlockPos(position[0], position[1], position[2]),
            seedNumbers = emptyList(),
        )
    }

    /**
     * 各種特殊用途由哪張牌桌負責。
     *
     * @property ownership 檢查等待室與對局管理的物件何時移除自己。
     * @property decisionTimer 關服前記下房主剩下的決策時間，重開後比對。
     * @property spectator 第二段旁觀的機器人站在它前方。
     * @property commands 檢查指令時以它的房主確認 AI 補全。
     * @property stopFlush 第一場最後一筆交易留到關服才寫入，第二段確認讀回後封存。
     * @property offlineTimeout 第三場以所有玩家離線過久中止。
     * @property inactiveEnd 第三場以連續無人操作結束；只支援三人立直麻將的規則設定。不能與 [offlineTimeout] 相同，兩者都是那張牌桌的第三場。
     */
    @Serializable
    data class Roles(
        val ownership: String,
        val decisionTimer: String,
        val spectator: String,
        val commands: String,
        val stopFlush: String,
        val offlineTimeout: String,
        val inactiveEnd: String,
    ) {
        /** @return 每種用途與負責的牌桌名稱。 */
        fun all(): Map<String, String> = mapOf(
            "ownership" to ownership,
            "decisionTimer" to decisionTimer,
            "spectator" to spectator,
            "commands" to commands,
            "stopFlush" to stopFlush,
            "offlineTimeout" to offlineTimeout,
            "inactiveEnd" to inactiveEnd,
        )
    }

    /**
     * 兩段的步驟。
     *
     * @property start 第一段。
     * @property resume 第二段。
     */
    @Serializable
    data class Steps(val start: List<String>, val resume: List<String>)

    /**
     * 名稱對應的打牌用牌桌。
     *
     * @param name 牌桌名稱。
     * @return 牌桌定義。
     */
    fun table(name: String): Table = tables.single { it.name == name }

    /**
     * 確認定義前後一致；不一致時拋出 [IllegalArgumentException]，說明哪裡不對。
     *
     * @param reservedBots 測試程式另外使用的機器人名稱，定義中的機器人不能與它們相同。
     * @return 這份定義。
     */
    fun validated(reservedBots: Set<String>): AutotestServerScenario = apply {
        require(scenario.isNotBlank() && version > 0) { "The scenario needs a name and a positive version: $scenario $version" }
        require(tables.isNotEmpty()) { "The scenario has no playing table" }
        val names = tables.map { it.name } + waitingSeat.name
        require(names.toSet().size == names.size) { "Table names repeat: $names" }
        require(tables.map { it.rule }.toSet().size == tables.size) { "Each playing table needs its own rule: ${tables.map { it.rule }}" }
        val bots = tables.map { it.bot } + waitingSeat.bot + idleGuests
        require(bots.toSet().size == bots.size) { "Bot names repeat: $bots" }
        require(bots.none(reservedBots::contains)) { "Bot names ${bots.filter(reservedBots::contains)} are used by the test itself" }
        val positions = tables.map { it.position } + listOf(waitingSeat.position)
        require(positions.toSet().size == positions.size) { "Table positions repeat: $positions" }
        require(positions.all { it.size == POSITION_SIZE }) { "Each position needs three integers: $positions" }
        for (table in tables) {
            require(table.seats >= MIN_SEATS) { "Table ${table.name} has ${table.seats} seats" }
            require(table.seeds.size >= MATCHES_PER_TABLE) { "Table ${table.name} needs a seed for each of its $MATCHES_PER_TABLE matches: ${table.seeds}" }
        }
        roles.all().forEach { (role, table) -> require(tables.any { it.name == table }) { "Role $role names no playing table: $table" } }
        require(roles.offlineTimeout != roles.inactiveEnd) { "The offline timeout and the idle end both play the third match of ${roles.inactiveEnd}" }
        val idleSeats = table(roles.inactiveEnd).seats
        require(idleGuests.size == idleSeats - 1) { "The idle match needs ${idleSeats - 1} guests: $idleGuests" }
        listOf(PHASE_START to steps.start, PHASE_RESUME to steps.resume).forEach { (phase, ids) ->
            require(ids.toSet().size == ids.size) { "The $phase steps repeat: $ids" }
            require(ids.size >= 2 && ids.last() == shutdownStep(phase)) { "The $phase steps must have a step before ending with ${shutdownStep(phase)}: $ids" }
        }
        require((steps.start.toSet() intersect steps.resume.toSet()).isEmpty()) { "A step id is used in both phases" }
    }

    /** 讀定義檔與相關常數。 */
    companion object {
        /** 定義檔在類別路徑上的位置。 */
        const val RESOURCE: String = "mahjongcraft/autotest/server-matches.json"

        /** 第一段。 */
        const val PHASE_START: String = "start"

        /** 第二段。 */
        const val PHASE_RESUME: String = "resume"

        /** 每張打牌用的牌桌最多開的對局數：第一場、重開前後的第二場，以及部分牌桌的第三場。 */
        const val MATCHES_PER_TABLE: Int = 3

        /** 位置的座標數。 */
        private const val POSITION_SIZE = 3

        /** 最少的座位數。 */
        private const val MIN_SEATS = 2

        /** 等待室牌桌的說明文字中代替規則的名稱。 */
        private const val DEFAULT_ROOM = "default room"

        /** 讀定義檔，忽略不認得的欄位會讓拼錯的欄位被漏掉，所以不忽略。 */
        private val json = Json { ignoreUnknownKeys = false }

        /**
         * 一段結束時的關服步驟。
         *
         * @param phase 哪一段。
         * @return 步驟識別碼。
         */
        fun shutdownStep(phase: String): String = "$phase-shutdown"

        /**
         * 讀並驗證定義檔的內容。
         *
         * @param text 定義檔的 JSON。
         * @param reservedBots 測試程式另外使用的機器人名稱。
         * @return 定義。
         */
        fun parse(text: String, reservedBots: Set<String>): AutotestServerScenario = json.decodeFromString(serializer(), text).validated(reservedBots)

        /**
         * 從類別路徑讀定義檔。
         *
         * @param reservedBots 測試程式另外使用的機器人名稱。
         * @return 定義。
         * @throws IllegalStateException 找不到定義檔時拋出。
         */
        fun load(reservedBots: Set<String>): AutotestServerScenario {
            val stream = checkNotNull(AutotestServerScenario::class.java.classLoader.getResourceAsStream(RESOURCE)) { "Missing $RESOURCE" }
            return parse(stream.use { it.readBytes().decodeToString() }, reservedBots)
        }
    }
}
