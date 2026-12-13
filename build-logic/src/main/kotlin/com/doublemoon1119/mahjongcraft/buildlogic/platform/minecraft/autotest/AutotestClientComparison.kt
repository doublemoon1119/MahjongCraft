package com.doublemoon1119.mahjongcraft.buildlogic.platform.minecraft.autotest

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.File

/**
 * 比對兩邊的用戶端自動測試報告，例如原速與加速各一輪。
 *
 * - 先各自驗證兩邊：總報告與目標（[AutotestComparisonReports]）、報告的整體結果與步驟、執行身分、`play` 證據，以及這一邊的模式。
 *   任何一項不成立就記下問題。
 * - `play` 證據的驗證：
 *   - 固定開局屬於 [FIXTURE] 第 [FIXTURE_VERSION] 版；
 *   - 檢查點依序是開局持有、自動操作被接受、開局放開、本機玩家逐次打牌、局結算、整場結束、回到房間；
 *   - 牌譜檔存在於報告資料夾，內容與記錄的指紋相符；
 *   - 持有期間的稽核、被拒的輸入、AI 的異常結果、沒有送出或沒有對到的聲音都是零；
 *   - 自動操作的更新被接受（有授權的修訂號）；
 *   - 本機玩家至少打一張牌，每次都由自動摸切採用，每次各有一個聲音提示，每個提示恰好一個終點結果；
 *   - 原速的一輪沒有租約；加速的一輪租約改回成功、hook 都觸發過、沒有干擾，快刻只出現在閘門開著而且套用了的段落，
 *     至少一段兩邊都有完成的刻。
 * - 兩邊都沒有問題時，才逐個目標比較兩邊，並在每一邊比較各目標與第一個目標：固定開局、檢查點、牌譜指紋、結算、整場結果、
 *   AI 與打牌來源的計數，以及聲音提示的預期數都要相同。各階段的真實時間不比較。
 * - 只讀檔案，不執行遊戲或 Git。
 *
 * @property targets 每邊都必須各有一份報告的目標，例如 `minecraft_v1.21.1_fabric`。
 * @property revision 兩邊都必須測的完整提交；沒有時只要求兩邊相同。
 * @property catalog 目標目錄：識別碼對報告中的名稱，用來解讀分組資料夾的名稱。
 */
internal class AutotestClientComparison(
    private val targets: List<String>,
    private val revision: String? = null,
    private val catalog: Map<String, String> = emptyMap(),
) {
    /** 找出兩邊各輪的用戶端報告。 */
    private val reports = AutotestComparisonReports(targets, catalog, kind = "client")

    /**
     * 固定開局的身分。
     *
     * @property name 名稱。
     * @property version 版本。
     * @property rule 規則識別碼。
     * @property seats 座位數。
     * @property seed 種子標籤。
     * @property strategies 各 AI 座位的策略鍵。
     */
    private data class Fixture(val name: String, val version: Long, val rule: String, val seats: Int, val seed: String, val strategies: List<String>)

    /**
     * 一個檢查點。
     *
     * @property name 名稱。
     * @property round 局的序號；與局無關時為 null。
     * @property transaction 交易序號；不對應交易時為 null。
     */
    private data class Checkpoint(val name: String, val round: Long?, val transaction: Long?)

    /**
     * 兩邊與各目標之間必須相同的 `play` 內容。
     *
     * @property fixture 固定開局。
     * @property checkpoints 檢查點。
     * @property replay 牌譜的整理格式、交易數與指紋。
     * @property settlement 這一局的結算種類與分數。
     * @property matchResult 整場的結束原因與分數。
     * @property ai AI 的策略要求數、採用數與固定動作數。
     * @property discards 本機玩家打牌的來源計數。
     * @property expectedSounds 預期的聲音提示數。
     */
    private data class Play(
        val fixture: Fixture,
        val checkpoints: List<Checkpoint>,
        val replay: Triple<Long, Long, String>,
        val settlement: Pair<String, List<Long>>,
        val matchResult: Pair<String, List<Long>>,
        val ai: Triple<Long, Long, Long>,
        val discards: List<Long>,
        val expectedSounds: Long,
    )

    /**
     * 一個目標通過驗證的證據。
     *
     * @property revision 測試的提交。
     * @property play `play` 的內容。
     */
    private class TargetEvidence(val revision: String, val play: Play)

    /**
     * 比對兩邊。
     *
     * @param summaryRoot 用戶端總報告的根資料夾，例如 `build/reports/autotest-client`。
     * @param a A 邊。
     * @param b B 邊。
     * @return 結果。
     */
    fun compare(summaryRoot: File, a: AutotestComparisonSide, b: AutotestComparisonSide): AutotestComparisonResult {
        val findings = mutableListOf<AutotestComparisonFinding>()
        val global = AutotestComparisonScope(findings, side = null, target = null, source = summaryRoot.path)
        val all = a.runIds + b.runIds
        if (all.toSet().size != all.size) global.fail("A run id is listed twice or on both sides: $all")
        if (targets.isEmpty()) global.fail("No target is expected")
        val candidates = reports.candidates(summaryRoot, global)
        val sides = listOf(a, b).map { side ->
            side to reports.locate(summaryRoot, candidates, side, findings).mapNotNull { report ->
                val scope = AutotestComparisonScope(findings, side.name, report.target, report.folder.path)
                validateTarget(scope, report.folder, report.runId, side.mode)?.let { report.target to it }
            }.toMap()
        }
        val revisions = sides.flatMap { (_, evidence) -> evidence.values.map { it.revision } }.toSet()
        if (revisions.size > 1) global.fail("The reports test different revisions: $revisions")
        if (revision != null && revisions.any { it != revision }) global.fail("The reports test $revisions; expected the pinned revision $revision")
        if (findings.isNotEmpty()) return AutotestComparisonResult(findings, targets, emptyList())
        val (left, right) = sides.map { it.second }
        for (target in targets) {
            val scope = AutotestComparisonScope(findings, side = null, target = target, source = null)
            difference(left.getValue(target).play, right.getValue(target).play)?.let { scope.fail("The play evidence differs: $it") }
        }
        // 同一模式下各目標打出同樣的牌局：每一邊的其他目標都與第一個目標比對。
        for ((side, evidence) in sides) {
            val first = targets.first()
            for (target in targets.drop(1)) {
                val scope = AutotestComparisonScope(findings, side = side.name, target = target, source = null)
                difference(evidence.getValue(first).play, evidence.getValue(target).play)?.let { scope.fail("The play evidence differs from $first: $it") }
            }
        }
        return AutotestComparisonResult(findings, targets, if (findings.isEmpty()) targets else emptyList())
    }

    /**
     * 兩份 `play` 內容第一個不同的欄位。
     *
     * @param one 一份。
     * @param other 另一份。
     * @return 說明；相同時為 null。
     */
    private fun difference(one: Play, other: Play): String? = listOf(
        "fixture" to (one.fixture to other.fixture),
        "checkpoints" to (one.checkpoints to other.checkpoints),
        "replay" to (one.replay to other.replay),
        "settlement" to (one.settlement to other.settlement),
        "match result" to (one.matchResult to other.matchResult),
        "AI counts" to (one.ai to other.ai),
        "discard sources" to (one.discards to other.discards),
        "expected sounds" to (one.expectedSounds to other.expectedSounds),
    ).firstOrNull { (_, values) -> values.first != values.second }?.let { (name, values) -> "$name: ${values.first} versus ${values.second}" }

    /**
     * 驗證一個目標的報告與 `play` 證據。
     *
     * @param scope 記下問題的範圍。
     * @param folder 總報告中這個目標的報告資料夾。
     * @param runId 這一輪的識別碼。
     * @param mode 這一邊預期的刻模式。
     * @return 通過驗證的證據；有問題時為 null。
     */
    private fun validateTarget(scope: AutotestComparisonScope, folder: File, runId: String, mode: String): TargetEvidence? {
        val before = scope.count
        val file = folder.resolve("report.json")
        val report = readJsonObject(file) ?: return null.also { scope.at(file).fail("The report is missing or unreadable") }
        val reportScope = scope.at(file)
        checkSteps(reportScope, report)
        val revision = checkIdentity(reportScope, report, runId, mode)
        val client = report["client"] as? JsonObject ?: return null.also { reportScope.fail("The report has no client evidence") }
        if (client.longField("schema") != SCHEMA) reportScope.fail("Unsupported client evidence schema ${client["schema"]}")
        val play = client["play"] as? JsonObject ?: return null.also { reportScope.fail("The client evidence has no play evidence") }
        val parsed = parsePlay(reportScope, play, folder, mode)
        return if (scope.count == before && revision != null && parsed != null) TargetEvidence(revision, parsed) else null
    }

    /**
     * 確認報告通過，有 `play` 步驟，每個步驟都通過或略過；通過的步驟都有檢查，每項檢查都有名稱而且通過。
     *
     * @param scope 記下問題的範圍。
     * @param report 報告。
     */
    private fun checkSteps(scope: AutotestComparisonScope, report: JsonObject) {
        if (report.stringField("status") != "passed") scope.fail("The report status is ${report["status"]}; expected passed")
        val steps = (report["steps"] as? JsonArray)?.map { it as? JsonObject }
        if (steps == null || steps.any { it == null }) return scope.fail("The report has no readable steps")
        val ids = steps.map { checkNotNull(it).stringField("id") }
        if (ids.count { it == PLAY_STEP } != 1) scope.fail("The steps are $ids; expected exactly one $PLAY_STEP step")
        for (step in steps.filterNotNull()) {
            val id = step.stringField("id")
            val status = step.stringField("status")
            if (status == "skipped" && id != PLAY_STEP) continue
            if (status != "passed") scope.fail("The step is $status", id)
            val checks = (step["checks"] as? JsonArray)?.map { it as? JsonObject }
            when {
                checks == null || checks.any { it == null } -> scope.fail("The step has no readable checks", id)
                checks.isEmpty() -> scope.fail("The step has no checks", id)
                else -> for (check in checks.filterNotNull()) {
                    if (check.stringField("name").isNullOrEmpty()) scope.fail("A check has no name: $check", id)
                    if (check["passed"].booleanValue() != true) scope.fail("The check ${check["name"]} did not pass: ${check["passed"]}", id)
                }
            }
        }
    }

    /**
     * 確認報告頂層與執行身分屬於這一輪與這個目標、是用戶端的情境，版本完整、工作樹乾淨，模式符合這一邊。
     *
     * @param scope 記下問題的範圍。
     * @param report 報告。
     * @param runId 這一輪的識別碼。
     * @param mode 這一邊預期的刻模式。
     * @return 測試的提交；不完整時為 null。
     */
    private fun checkIdentity(scope: AutotestComparisonScope, report: JsonObject, runId: String, mode: String): String? {
        val target = scope.target
        if (report.stringField("runId") != runId || report.stringField("target") != target) scope.fail("The report belongs to ${report["runId"]} ${report["target"]}")
        val identity = report["identity"] as? JsonObject ?: return null.also { scope.fail("The report has no identity") }
        if (identity.longField("schema") != SCHEMA) scope.fail("Unsupported identity schema ${identity["schema"]}")
        if (identity.stringField("runId") != runId || identity.stringField("target") != target) scope.fail("The identity belongs to ${identity["runId"]} ${identity["target"]}")
        if (identity.stringField("scenario") != SCENARIO || identity.longField("scenarioVersion") != SCENARIO_VERSION) {
            scope.fail("The report ran ${identity["scenario"]} version ${identity["scenarioVersion"]}, not $SCENARIO version $SCENARIO_VERSION")
        }
        if (identity.stringField("phase") != PHASE) scope.fail("The identity phase is ${identity["phase"]}; expected $PHASE")
        if (identity.stringField("tickMode") != mode) scope.fail("The requested tick mode is ${identity["tickMode"]}; expected $mode")
        if (identity.stringField("worktree") != "clean") scope.fail("The worktree was ${identity["worktree"]}; expected clean")
        if (identity["handoffId"] !is JsonNull) scope.fail("The client identity has a handoff ${identity["handoffId"]}")
        return identity.stringField("revision")?.takeIf(AutotestComparisonInput.REVISION::matches)
            ?: null.also { scope.fail("The revision ${identity["revision"]} is not a full commit hash") }
    }

    /**
     * 驗證並讀出 `play` 證據。
     *
     * @param scope 記下問題的範圍。
     * @param play 證據。
     * @param folder 報告資料夾，牌譜檔在其中。
     * @param mode 這一邊預期的刻模式。
     * @return 比較用的內容；有問題時為 null。
     */
    private fun parsePlay(scope: AutotestComparisonScope, play: JsonObject, folder: File, mode: String): Play? {
        val before = scope.count
        val fixture = parseFixture(scope, play.obj("fixture", scope))
        if (play.stringField("matchId")?.let(UUID::matches) != true) scope.fail("The match id ${play["matchId"]} is not a UUID")
        val replay = fixture?.let { parseReplay(scope, play.obj("replay", scope), folder, rule = it.rule, seats = it.seats) }
        val checkpoints = parseCheckpoints(scope, play["checkpoints"], replay?.second)
        val seats = fixture?.seats?.toLong()
        val settlement = play.obj("settlement", scope)?.let { parseScored(scope, it, "settlement", "kind", seats) }
        val matchResult = play.obj("matchResult", scope)?.let { parseScored(scope, it, "match result", "reason", seats) }
        val audit = play.counts("audit", listOf("violations"), scope)
        play.obj("audit", scope)?.let { row ->
            if (row.longField("authorizedRevision")?.takeIf { it >= 0 } == null) {
                scope.fail("The authorized revision ${row["authorizedRevision"]} is not a non-negative integer; the automatic controls update was not accepted")
            }
        }
        val inputs = play.counts("inputs", listOf("rejectedActions", "rejectedControlUpdates"), scope)
        val discards = play.counts("discards", listOf("automatic", "player", "timeout", "offline"), scope)
        val ai = play.counts("ai", listOf("requests", "adopted", "notAdopted", "substituted", "failed", "superseded", "fixedActions"), scope)
        val sounds = play.counts("sounds", listOf("expected", "sent") + SOUND_NOT_SENT + listOf("received", "missing"), scope)
        audit?.let { if (it.getValue("violations") != 0L) scope.fail("${it["violations"]} unauthorized adoptions happened while the opening was held") }
        inputs?.forEach { (name, value) -> if (value != 0L) scope.fail("$value $name after the opening was released") }
        ai?.let {
            for (name in listOf("notAdopted", "substituted", "failed", "superseded")) if (it.getValue(name) != 0L) scope.fail("The AI has ${it[name]} $name requests")
            if (it.getValue("adopted") != it.getValue("requests")) scope.fail("The AI adopted ${it["adopted"]} of ${it["requests"]} strategy requests")
        }
        val localDiscards = checkpoints?.count { it.name.startsWith(LOCAL_DISCARD_PREFIX) }?.toLong()
        if (localDiscards == 0L) scope.fail("The local player did not discard; the play shows no unattended local turn")
        discards?.let {
            for (name in listOf("player", "timeout", "offline")) if (it.getValue(name) != 0L) scope.fail("The local player has ${it[name]} $name discards")
            if (localDiscards != null && it.getValue("automatic") != localDiscards) {
                scope.fail("The local player has ${it["automatic"]} automatic discards but $localDiscards discard checkpoints")
            }
        }
        sounds?.let {
            if (localDiscards != null && it.getValue("expected") != localDiscards) scope.fail("${it["expected"]} sound cues are expected for $localDiscards local discards")
            for (name in SOUND_NOT_SENT) if (it.getValue(name) != 0L) scope.fail("${it[name]} sound cues ended as $name")
            if (it.getValue("missing") != 0L) scope.fail("${it["missing"]} sent sound cues were not received")
            // 沒有送出的結果都是零、送出數等於預期數、對到數等於送出數：每個預期提示恰好一個終點結果，而且都送到、都對到。不加總計數。
            if (it.getValue("received") != it.getValue("sent") || it.getValue("sent") != it.getValue("expected")) {
                scope.fail("Of ${it["expected"]} expected sound cues, ${it["sent"]} were sent and ${it["received"]} received")
            }
        }
        checkLease(scope, play["lease"], mode)
        val phases = play["phases"] as? JsonObject
        if (phases == null || phases.values.any { (it as? JsonPrimitive)?.takeIf { value -> !value.isString }?.content?.toLongOrNull()?.takeIf { value -> value >= 0 } == null }) {
            scope.fail("The phases ${play["phases"]} are not non-negative milliseconds")
        }
        if (scope.count != before || fixture == null || checkpoints == null || replay == null || settlement == null || matchResult == null) return null
        return Play(
            fixture = fixture,
            checkpoints = checkpoints,
            replay = replay,
            settlement = settlement,
            matchResult = matchResult,
            ai = checkNotNull(ai).let { Triple(it.getValue("requests"), it.getValue("adopted"), it.getValue("fixedActions")) },
            discards = checkNotNull(discards).let { counts -> listOf("automatic", "player", "timeout", "offline").map(counts::getValue) },
            expectedSounds = checkNotNull(sounds).getValue("expected"),
        )
    }

    /**
     * 驗證固定開局。
     *
     * @param scope 記下問題的範圍。
     * @param row 紀錄；沒有時為 null。
     * @return 固定開局；有問題時為 null。
     */
    private fun parseFixture(scope: AutotestComparisonScope, row: JsonObject?): Fixture? {
        row ?: return null
        val name = row.stringField("name")
        val version = row.longField("version")
        val rule = row.stringField("rule")?.takeIf(RULE::matches)
        val seats = row.longField("seats")?.takeIf { it in 2..MAX_SEATS }
        val seed = row.stringField("seed")?.takeIf(String::isNotEmpty)
        val strategies = (row["strategies"] as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf { value -> value.isString }?.content }
        if (name != FIXTURE || version != FIXTURE_VERSION) scope.fail("The play fixture is ${row["name"]} version ${row["version"]}, not $FIXTURE version $FIXTURE_VERSION")
        if (rule == null) scope.fail("The fixture rule ${row["rule"]} is not a namespaced id")
        if (seats == null) scope.fail("The fixture seat count ${row["seats"]} is not between 2 and $MAX_SEATS")
        if (seed == null) scope.fail("The fixture seed ${row["seed"]} is empty or missing")
        if (strategies == null || strategies.any { it.isNullOrEmpty() } || (seats != null && strategies.size.toLong() != seats - 1)) {
            scope.fail("The fixture strategies ${row["strategies"]} are not one key for each AI seat")
        }
        val valid = name == FIXTURE && version == FIXTURE_VERSION && rule != null && seats != null && seed != null && strategies != null &&
            strategies.none { it.isNullOrEmpty() } && strategies.size.toLong() == seats - 1
        return if (valid) Fixture(FIXTURE, FIXTURE_VERSION, checkNotNull(rule), checkNotNull(seats).toInt(), checkNotNull(seed), checkNotNull(strategies).filterNotNull()) else null
    }

    /**
     * 驗證檢查點：
     *
     * - 名稱屬於固定集合、各出現一次而且依序，本機打牌從 1 起連續編號，位在開局放開與局結算之間；
     * - 局內的檢查點（[ROUND_POINTS] 與本機打牌）有局與交易序號，局只有第 0 局，交易序號不遞減而且小於牌譜的交易數；
     * - 整場結束與回到房間不對應交易，局與交易序號都是 null。
     *
     * @param scope 記下問題的範圍。
     * @param value 紀錄。
     * @param transactions 牌譜的交易數；牌譜無效時為 null，不檢查上限。
     * @return 檢查點；有問題時為 null。
     */
    private fun parseCheckpoints(scope: AutotestComparisonScope, value: JsonElement?, transactions: Long?): List<Checkpoint>? {
        val before = scope.count
        val rows = (value as? JsonArray)?.map { it as? JsonObject }
        if (rows == null || rows.any { it == null }) return null.also { scope.fail("The checkpoints are not a list of objects") }
        val checkpoints = rows.filterNotNull().map { row ->
            val optional = { key: String ->
                val field = row[key]
                if (field is JsonNull) null else row.longField(key)?.takeIf { it >= 0 } ?: null.also { scope.fail("The checkpoint ${row["name"]} has $key $field") }
            }
            Checkpoint(name = row.stringField("name").orEmpty(), round = optional("round"), transaction = optional("transaction"))
        }
        val names = checkpoints.map { it.name }
        val discards = names.filter { it.startsWith(LOCAL_DISCARD_PREFIX) }
        val expected = ORDER.take(ORDER.indexOf(DISCARDS_AFTER) + 1) + discards.indices.map { "$LOCAL_DISCARD_PREFIX${it + 1}" } +
            ORDER.drop(ORDER.indexOf(DISCARDS_AFTER) + 1)
        if (names != expected) scope.fail("The checkpoints are $names; expected $expected")
        var previous = 0L
        for (point in checkpoints) {
            val inRound = point.name in ROUND_POINTS || point.name.startsWith(LOCAL_DISCARD_PREFIX)
            if (!inRound) {
                if (point.round != null || point.transaction != null) scope.fail("The checkpoint ${point.name} has a round or transaction")
                continue
            }
            val transaction = point.transaction
            if (point.round != 0L || transaction == null) {
                scope.fail("The checkpoint ${point.name} is at round ${point.round} transaction ${point.transaction}; expected round 0 and a transaction")
                continue
            }
            if (transaction < previous) scope.fail("The checkpoint ${point.name} is at transaction $transaction, before the previous checkpoint at $previous")
            if (transactions != null && transaction >= transactions) scope.fail("The checkpoint ${point.name} is at transaction $transaction; the replay has $transactions")
            previous = transaction
        }
        return checkpoints.takeIf { scope.count == before }
    }

    /**
     * 驗證牌譜指紋與牌譜檔。
     *
     * @param scope 記下問題的範圍。
     * @param row 紀錄；沒有時為 null。
     * @param folder 報告資料夾。
     * @param rule 固定開局的規則。
     * @param seats 固定開局的座位數。
     * @return 整理格式、交易數與指紋；有問題時為 null。
     */
    private fun parseReplay(scope: AutotestComparisonScope, row: JsonObject?, folder: File, rule: String, seats: Int): Triple<Long, Long, String>? {
        row ?: return null
        val before = scope.count
        val normalization = row.longField("normalization")?.takeIf { it == AutotestReplayFile.NORMALIZATION }
        val count = row.longField("transactionCount")?.takeIf { it > 0 }
        val sha256 = row.stringField("sha256")?.takeIf(SHA256::matches)
        val expectedFile = AutotestReplayFile.fileName(rule, 0)
        if (row.stringField("rule") != rule || row.longField("matchIndex") != 0L) scope.fail("The replay is ${row["rule"]} match ${row["matchIndex"]}, not $rule match 0")
        if (normalization == null) scope.fail("Unsupported replay normalization ${row["normalization"]}")
        if (count == null) scope.fail("The replay transaction count ${row["transactionCount"]} is not a positive integer")
        if (sha256 == null) scope.fail("The replay sha256 ${row["sha256"]} is malformed")
        if (row.stringField("file") != expectedFile) return null.also { scope.fail("The replay file ${row["file"]} is not $expectedFile") }
        val real = AutotestReplayFile.resolveInside(folder, expectedFile) ?: return null.also { scope.fail("The replay file $expectedFile is missing from the report folder") }
        val valid = AutotestReplayFile.read(real, rule, seats).getOrElse { failure ->
            return null.also { scope.fail("The replay file $expectedFile is damaged: ${failure.message}") }
        }
        if (sha256 != null && valid.sha256 != sha256) scope.fail("The replay file $expectedFile hashes to ${valid.sha256}, not the recorded $sha256")
        if (count != null && valid.transactionCount != count) scope.fail("The replay file $expectedFile has ${valid.transactionCount} transactions, not the recorded $count")
        return if (scope.count == before && normalization != null && count != null && sha256 != null) Triple(normalization, count, sha256) else null
    }

    /**
     * 驗證一筆有分數的結果：一個非空的文字欄位，以及每個座位一個整數分數。
     *
     * @param scope 記下問題的範圍。
     * @param row 紀錄。
     * @param what 紀錄的名稱，寫進問題說明。
     * @param label 文字欄位的名稱。
     * @param seats 座位數；固定開局無效時為 null。
     * @return 文字與分數；有問題時為 null。
     */
    private fun parseScored(scope: AutotestComparisonScope, row: JsonObject, what: String, label: String, seats: Long?): Pair<String, List<Long>>? {
        val text = row.stringField(label)?.takeIf(String::isNotEmpty)
        val scores = (row["scores"] as? JsonArray)?.map { (it as? JsonPrimitive)?.takeIf { value -> !value.isString }?.content?.toLongOrNull() }
        if (text == null) scope.fail("The $what $label ${row[label]} is empty or missing")
        if (scores == null || scores.any { it == null } || (seats != null && scores.size.toLong() != seats)) {
            return null.also { scope.fail("The $what scores ${row["scores"]} are not one integer per seat") }
        }
        return text?.let { it to scores.filterNotNull() }
    }

    /**
     * 確認租約符合這一邊的模式：原速時沒有。加速時：
     *
     * - 改回成功、hook 都觸發過、沒有干擾；
     * - 各段的序號遞增、計數非負；閘門關著的段落使用基準間隔，開著的段落間隔比基準短；
     * - 只有閘門開著而且套用了的那一邊有快刻，完成的刻數不超過那一邊的快刻數；
     * - 零進度的標記恰好是兩邊都套用但都沒有完成的刻；
     * - 至少一段閘門開著的段落兩邊都有完成的刻（短的段落可以是零進度）。
     *
     * @param scope 記下問題的範圍。
     * @param value 紀錄。
     * @param mode 這一邊預期的刻模式。
     */
    private fun checkLease(scope: AutotestComparisonScope, value: JsonElement?, mode: String) {
        if (mode != AutotestComparison.ACCELERATED) {
            if (value !is JsonNull) scope.fail("The $mode run has a tick lease: $value")
            return
        }
        val lease = value as? JsonObject ?: return scope.fail("The accelerated run has no tick lease")
        if (lease.stringField("restore") != "restored") scope.fail("The tick lease ended with ${lease["restore"]}; expected restored")
        if (lease["hooksFired"].booleanValue() != true) scope.fail("Not every tick lease hook fired: ${lease["hooksFired"]}")
        if (lease["interference"] !is JsonNull) scope.fail("The tick lease was interfered with: ${lease["interference"]}")
        val baseline = lease.longField("baselineIntervalNanos")?.takeIf { it > 0 } ?: return scope.fail("The tick lease baseline ${lease["baselineIntervalNanos"]} is not positive")
        val segments = (lease["segments"] as? JsonArray)?.map { it as? JsonObject }
        if (segments.isNullOrEmpty() || segments.any { it == null }) return scope.fail("The tick lease has no readable segments")
        val fields = listOf("sequence", "intervalNanos", "serverFastArrivals", "clientFastTicks", "truncated", "serverCompleted", "clientCompleted")
        val flags = listOf("gateOpen", "serverApplied", "clientApplied", "zeroProgress")
        var previous = 0L
        var progressed = false
        for (segment in segments.filterNotNull()) {
            val counts = fields.associateWith { segment.longField(it)?.takeIf { value -> value >= 0 } }
            val marks = flags.associateWith { segment[it].booleanValue() }
            if (counts.values.any { it == null } || marks.values.any { it == null }) {
                scope.fail("The tick lease segment $segment has a missing or negative field")
                continue
            }
            val count = { name: String -> checkNotNull(counts[name]) }
            val mark = { name: String -> checkNotNull(marks[name]) }
            val sequence = count("sequence")
            if (sequence <= previous) scope.fail("The tick lease sequence $sequence does not increase from $previous")
            previous = sequence
            val open = mark("gateOpen")
            val interval = count("intervalNanos")
            if (open && (interval == 0L || interval >= baseline)) scope.fail("The open segment $sequence has interval $interval, not faster than the baseline $baseline")
            if (!open && interval != baseline) scope.fail("The closed segment $sequence has interval $interval, not the baseline $baseline")
            val sides = listOf(
                Triple(mark("serverApplied"), count("serverFastArrivals"), count("serverCompleted")),
                Triple(mark("clientApplied"), count("clientFastTicks"), count("clientCompleted")),
            )
            for ((applied, fast, completed) in sides) {
                if ((!open || !applied) && (fast != 0L || completed != 0L)) scope.fail("The segment $sequence counts fast ticks without an open, applied gate: $segment")
                if (completed > fast) scope.fail("The segment $sequence completed $completed ticks out of $fast fast ticks")
            }
            val zero = mark("serverApplied") && mark("clientApplied") && count("serverCompleted") == 0L && count("clientCompleted") == 0L
            if (mark("zeroProgress") != zero) scope.fail("The segment $sequence is marked zero progress ${mark("zeroProgress")}; its counts say $zero")
            if (open && count("serverCompleted") > 0L && count("clientCompleted") > 0L) progressed = true
        }
        if (!progressed) scope.fail("No open tick lease segment completed ticks on both sides")
    }

    /**
     * 一個物件欄位。
     *
     * @receiver 證據。
     * @param key 欄位名稱。
     * @param scope 記下問題的範圍。
     * @return 物件；沒有時為 null，並記下問題。
     */
    private fun JsonObject.obj(key: String, scope: AutotestComparisonScope): JsonObject? =
        this[key] as? JsonObject ?: null.also { scope.fail("The play evidence has no $key object") }

    /**
     * 一個物件欄位中的各個非負整數計數。
     *
     * @receiver 證據。
     * @param key 欄位名稱。
     * @param names 計數的名稱。
     * @param scope 記下問題的範圍。
     * @return 計數；物件不存在或有計數缺少、為負時為 null，並記下問題。
     */
    private fun JsonObject.counts(key: String, names: List<String>, scope: AutotestComparisonScope): Map<String, Long>? {
        val row = obj(key, scope) ?: return null
        val counts = names.associateWith { row.longField(it)?.takeIf { value -> value >= 0 } }
        if (counts.values.any { it == null }) return null.also { scope.fail("The $key counts $row are not non-negative integers") }
        return counts.mapValues { checkNotNull(it.value) }
    }

    /** 情境與格式。 */
    companion object {
        /** 用戶端報告的情境名稱。 */
        const val SCENARIO: String = "client-steps"

        /** 用戶端報告的情境版本。 */
        const val SCENARIO_VERSION: Long = 1L

        /** 用戶端報告的段落名稱。 */
        const val PHASE: String = "client"

        /** 比對的步驟。 */
        const val PLAY_STEP: String = "play"

        /** `play` 的固定開局名稱。 */
        const val FIXTURE: String = "play-one-hand"

        /** `play` 的固定開局版本。 */
        const val FIXTURE_VERSION: Long = 1L

        /** 本機玩家第 N 次打牌的檢查點名稱前綴。 */
        const val LOCAL_DISCARD_PREFIX: String = "local-discard-"

        /** 支援的執行身分與用戶端證據的格式版本。 */
        private const val SCHEMA = 1L

        /** 最多的座位數。 */
        private const val MAX_SEATS = 4L

        /** 固定檢查點的順序；本機打牌插在 [DISCARDS_AFTER] 之後。 */
        private val ORDER = listOf("opening-held", "controls-accepted", "opening-released", "round-settled", "match-ended", "returned-to-room")

        /** 局內、對應交易序號的固定檢查點。 */
        private val ROUND_POINTS = setOf("opening-held", "controls-accepted", "opening-released", "round-settled")

        /** 聲音提示沒有送出的各種終點結果。 */
        private val SOUND_NOT_SENT = listOf("scheduleFailed", "expired", "entityRemoved", "queueReplaced", "notDelivered")

        /** 本機打牌之前的最後一個固定檢查點。 */
        private const val DISCARDS_AFTER = "opening-released"

        /** SHA-256。 */
        private val SHA256 = Regex("[0-9a-f]{64}")

        /** 規則識別碼：`命名空間:路徑`。 */
        private val RULE = Regex("[a-z0-9_.-]+:[a-z0-9_./-]+")

        /** 場次識別碼。 */
        private val UUID = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

        /**
         * 解讀任務的輸入並比對。輸入有問題時記為問題，不拋出例外，結果檔一樣寫得出來。
         *
         * @param runsA A 邊各輪的識別碼，以逗號分隔。
         * @param runsB B 邊各輪的識別碼，以逗號分隔。
         * @param modes 兩邊的模式，以逗號分隔。
         * @param targets 取得目標目錄中有自動測試的目標，依目錄順序。
         * @param declaredTargets 只比對這些目標（目錄的識別碼，以逗號分隔）；沒有時比對全部。
         * @param revision 兩邊都必須測的完整提交；沒有時只要求兩邊相同。
         * @param summaryRoot 用戶端總報告的根資料夾。
         * @return 輸入與結果。
         */
        fun run(
            runsA: String?,
            runsB: String?,
            modes: String?,
            targets: () -> List<AutotestServerTarget>,
            declaredTargets: String? = null,
            revision: String? = null,
            summaryRoot: File,
        ): AutotestComparisonRun {
            val input = AutotestComparisonInput.parse(runsA, runsB, modes, targets, declaredTargets, revision)
            val scenario = "$SCENARIO v$SCENARIO_VERSION"
            val covered = listOf(PLAY_STEP)
            if (input.problems.isNotEmpty()) {
                val findings = input.problems.map { AutotestComparisonFinding(side = null, target = null, source = null, key = null, message = it) }
                val result = AutotestComparisonResult(findings, input.expectedTargets, emptyList())
                return AutotestComparisonRun(result, input.a, input.b, input.declaredTargets, input.scope, revision, scenario, kind = "client", covered = covered)
            }
            val comparison = AutotestClientComparison(input.expectedTargets, input.revision, input.catalog.associate { it.id to it.name })
            val result = comparison.compare(summaryRoot, input.a, input.b)
            return AutotestComparisonRun(result, input.a, input.b, input.declaredTargets, input.scope, input.revision, scenario, kind = "client", covered = covered)
        }
    }
}
