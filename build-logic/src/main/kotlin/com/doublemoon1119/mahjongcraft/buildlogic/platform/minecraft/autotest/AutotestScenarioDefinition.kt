package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * 伺服器自動測試情境定義檔（`server-matches.json`）中報告比對需要的部分：情境名稱與版本、打牌用的牌桌、特殊用途與兩段的步驟。
 *
 * 遊戲內的測試程式讀同一份檔案並完整驗證它；這裡只確認比對需要的欄位前後一致。從這些欄位推出每段報告應有的每場證據
 * （[inventory]）。
 *
 * @property scenario 情境名稱。
 * @property version 情境版本。
 * @property tables 打牌用的牌桌，每條規則一張。
 * @property roles 特殊用途由哪張牌桌負責。
 * @property steps 兩段的步驟，依執行順序。
 */
@Serializable
internal data class AutotestScenarioDefinition(
    val scenario: String,
    val version: Int,
    val tables: List<Table>,
    val roles: Roles,
    val steps: Steps,
) {
    /**
     * 一張打牌用的牌桌。
     *
     * @property name 牌桌名稱。
     * @property rule 規則模組識別碼。
     * @property seats 座位數。
     */
    @Serializable
    data class Table(val name: String, val rule: String, val seats: Int)

    /**
     * 影響報告內容的特殊用途。
     *
     * @property stopFlush 第一場的最後一筆交易留到關服才寫入，牌譜在第二段的 [STOP_FLUSH] 步驟記錄。
     * @property offlineTimeout 第三場以所有玩家離線中止，只留下終局，在 [OFFLINE_TIMEOUT] 步驟記錄。
     * @property inactiveEnd 第三場以連續無人操作結束，證據在 [INACTIVE_END] 步驟記錄。
     */
    @Serializable
    data class Roles(val stopFlush: String, val offlineTimeout: String, val inactiveEnd: String)

    /**
     * 兩段的步驟。
     *
     * @property start 第一段，以 `start-shutdown` 結束。
     * @property resume 第二段，以 `resume-shutdown` 結束。
     */
    @Serializable
    data class Steps(val start: List<String>, val resume: List<String>)

    /**
     * 一段報告應有的每場證據，以（規則、第幾場）標示場次。
     *
     * @property outcomes 終局：場次與記錄的步驟。
     * @property aiSegments AI 區段：（場次、區段）與記錄的步驟。
     * @property windows 等待回到房間的窗口：步驟與成員。
     * @property replays 牌譜：場次與記錄的步驟。
     * @property ends 每場終局應有的完成方式與原因；原因為 null 時不限。
     */
    class Inventory(
        val outcomes: Map<Pair<String, Int>, String>,
        val aiSegments: Map<Pair<Pair<String, Int>, String>, String>,
        val windows: Map<String, Set<Pair<String, Int>>>,
        val replays: Map<Pair<String, Int>, String>,
        val ends: Map<Pair<String, Int>, Pair<String, String?>>,
    )

    /** 各規則的座位數。 */
    val seats: Map<String, Int> get() = tables.associate { it.rule to it.seats }

    /**
     * 一段報告應有的每場證據。
     *
     * - 第一段：每張桌第 0 場的終局、整場 AI 與窗口成員在 [FIRST_MATCH]；第 1 場重開前的 AI 在第一段的關服步驟；第 0 場的牌譜在
     *   [FIRST_MATCH]，負責關服寫入的牌桌除外。
     * - 第二段：負責關服寫入的牌桌第 0 場的牌譜在 [STOP_FLUSH]；每張桌第 1 場的終局、重開後的 AI、窗口成員與牌譜在 [FINISH]；
     *   負責無人操作結束的牌桌第 2 場的終局、整場 AI、窗口成員與牌譜在 [INACTIVE_END]；負責離線中止的牌桌第 2 場只有終局，在
     *   [OFFLINE_TIMEOUT]。
     * - 終局：離線中止的那一場以 [OFFLINE_REASON] 中止，無人操作的那一場以 [INACTIVE_REASON] 完成，其他場都完成。
     *
     * @param phase [PHASE_START] 或 [PHASE_RESUME]。
     * @return 應有的每場證據。
     */
    fun inventory(phase: String): Inventory {
        val rules = tables.map { it.rule }
        val stopFlushRule = table(roles.stopFlush).rule
        val idle = table(roles.inactiveEnd).rule to 2
        val offline = table(roles.offlineTimeout).rule to 2
        return if (phase == PHASE_START) {
            Inventory(
                outcomes = rules.associate { (it to 0) to FIRST_MATCH },
                ends = rules.associate { (it to 0) to (COMPLETED to null) },
                aiSegments = rules.flatMap { listOf(((it to 0) to WHOLE) to FIRST_MATCH, ((it to 1) to BEFORE_RESTART) to shutdownStep(PHASE_START)) }.toMap(),
                windows = mapOf(FIRST_MATCH to rules.map { it to 0 }.toSet()),
                replays = (rules - stopFlushRule).associate { (it to 0) to FIRST_MATCH },
            )
        } else {
            Inventory(
                outcomes = rules.associate { (it to 1) to FINISH } + (idle to INACTIVE_END) + (offline to OFFLINE_TIMEOUT),
                ends = rules.associate { (it to 1) to (COMPLETED to null) } + (idle to (COMPLETED to INACTIVE_REASON)) + (offline to (ABORTED to OFFLINE_REASON)),
                aiSegments = rules.associate { ((it to 1) to AFTER_RESTART) to FINISH } + ((idle to WHOLE) to INACTIVE_END),
                windows = mapOf(FINISH to rules.map { it to 1 }.toSet(), INACTIVE_END to setOf(idle)),
                replays = mapOf((stopFlushRule to 0) to STOP_FLUSH) + rules.associate { (it to 1) to FINISH } + (idle to INACTIVE_END),
            )
        }
    }

    /**
     * 名稱對應的牌桌。
     *
     * @param name 牌桌名稱。
     * @return 牌桌。
     */
    private fun table(name: String): Table = tables.single { it.name == name }

    /**
     * 確認比對需要的欄位前後一致；不一致時拋出 [IllegalArgumentException]。
     *
     * @return 這份定義。
     */
    fun validated(): AutotestScenarioDefinition = apply {
        require(scenario == SUPPORTED_SCENARIO) { "Only the $SUPPORTED_SCENARIO scenario can be compared, not $scenario" }
        require(version > 0 && tables.isNotEmpty()) { "The scenario needs a positive version and a playing table" }
        require(tables.map { it.name }.toSet().size == tables.size && tables.map { it.rule }.toSet().size == tables.size) { "Table names or rules repeat: $tables" }
        require(tables.all { it.seats > 0 }) { "A table has no seats: $tables" }
        listOf(roles.stopFlush, roles.offlineTimeout, roles.inactiveEnd).forEach { name -> require(tables.any { it.name == name }) { "A role names no playing table: $name" } }
        require(roles.offlineTimeout != roles.inactiveEnd) { "The offline timeout and the idle end share the third match of ${roles.inactiveEnd}" }
        require(steps.start.toSet().size == steps.start.size && steps.resume.toSet().size == steps.resume.size) { "Step ids repeat: $steps" }
        require((steps.start intersect steps.resume.toSet()).isEmpty()) { "A step id is used in both phases: $steps" }
        require(steps.start.lastOrNull() == shutdownStep(PHASE_START) && steps.resume.lastOrNull() == shutdownStep(PHASE_RESUME)) { "Each phase must end with its shutdown step: $steps" }
        require(FIRST_MATCH in steps.start) { "The start phase has no $FIRST_MATCH step" }
        val evidenceSteps = listOf(STOP_FLUSH, FINISH, OFFLINE_TIMEOUT, INACTIVE_END)
        require(evidenceSteps.all(steps.resume::contains)) { "The resume phase lacks one of $evidenceSteps" }
    }

    /** 讀定義檔與證據的步驟名稱。 */
    companion object {
        /** 支援比對的情境。 */
        const val SUPPORTED_SCENARIO: String = "server-matches"

        /** 第一段。 */
        const val PHASE_START: String = "start"

        /** 第二段。 */
        const val PHASE_RESUME: String = "resume"

        /** 每張牌桌最多的場數，場次從 0 起算。 */
        const val MATCHES_PER_TABLE: Int = 3

        /** 第一場打完的步驟。 */
        const val FIRST_MATCH: String = "first-match"

        /** 關服才寫入的那一場在第二段封存的步驟。 */
        const val STOP_FLUSH: String = "stop-flush"

        /** 重開後打完第二場的步驟。 */
        const val FINISH: String = "finish"

        /** 第三場以連續無人操作結束的步驟。 */
        const val INACTIVE_END: String = "inactive-end"

        /** 第三場以所有玩家離線中止的步驟。 */
        const val OFFLINE_TIMEOUT: String = "offline-timeout"

        /** 正常完成。 */
        const val COMPLETED: String = "COMPLETED"

        /** 中止。 */
        const val ABORTED: String = "ABORTED"

        /** 所有玩家離線過久的中止原因。 */
        const val OFFLINE_REASON: String = "mahjongcraft:players_offline"

        /** 連續無人操作的結束原因。 */
        const val INACTIVE_REASON: String = "mahjongcraft:players_inactive"

        /** 整場的 AI 區段。 */
        const val WHOLE: String = "whole"

        /** 重開前的 AI 區段。 */
        const val BEFORE_RESTART: String = "before-restart"

        /** 重開後的 AI 區段。 */
        const val AFTER_RESTART: String = "after-restart"

        /** 定義檔在專案中的位置，相對於根目錄。 */
        const val PATH: String = "platform/minecraft/mod-debug/src/main/resources/mahjongcraft/autotest/server-matches.json"

        /** 只讀比對需要的欄位，其他欄位由遊戲內的測試程式驗證。 */
        private val json = Json { ignoreUnknownKeys = true }

        /**
         * 一段結束時的關服步驟。
         *
         * @param phase 哪一段。
         * @return 步驟識別碼。
         */
        fun shutdownStep(phase: String): String = "$phase-shutdown"

        /**
         * 讀並驗證定義檔。
         *
         * @param file 定義檔。
         * @return 定義。
         */
        fun read(file: File): AutotestScenarioDefinition = json.decodeFromString(serializer(), file.readText()).validated()
    }
}
