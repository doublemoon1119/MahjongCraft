package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.debug.autotest

/**
 * 把報告轉成給人閱讀的 Markdown：先列整體結果、執行身分、每場證據的筆數、有沒有用戶端證據、提醒事項與各步驟摘要，再列每個步驟的檢查、
 * 截圖與聲音。每場證據與用戶端證據的內容只在 JSON 報告。
 *
 * @param report 自動測試報告。
 * @return Markdown 文字。
 */
internal fun autotestReportMarkdown(report: AutotestReport): String = buildString {
    appendLine("# Autotest report")
    appendLine()
    appendLine("- Target: ${report.target}")
    appendLine("- Started: ${report.startedAt}")
    appendLine("- Duration: ${report.durationMillis} ms")
    appendLine("- Result: ${report.status.label()}")
    report.identity?.let { identity ->
        appendLine(
            value = "- Identity: run ${identity.runId}, revision ${identity.revision ?: "unknown"} (${identity.worktree.wireName()}), " +
                "scenario ${identity.scenario} v${identity.scenarioVersion}, phase ${identity.phase}, tick mode ${identity.tickMode.wireName()}, " +
                "handoff ${identity.handoffId ?: "none"}",
        )
    }
    report.evidence?.let { evidence ->
        appendLine(
            value = "- Evidence: ${evidence.outcomes.size} outcomes, ${evidence.aiSegments.size} AI segments, ${evidence.windows.size} windows, " +
                "${evidence.arrivals.size} arrivals, ${evidence.replays.size} replays",
        )
    }
    report.client?.let { client -> appendLine("- Client evidence: play ${if (client.play != null) "present" else "none"}") }
    report.shard?.let { shard -> appendLine("- Shard: ${shard.index} of ${shard.count}, preparations: ${shard.preparationStepIds.joinToString()}") }
    report.notes.forEach { appendLine("- Note: $it") }
    appendLine()
    report.steps.forEach { step -> appendLine("- ${step.status.label()} `${step.id}` (${step.durationMillis} ms)") }
    report.steps.filter { it.status != AutotestStatus.SKIPPED }.forEach { step ->
        appendLine()
        appendLine("## ${step.id}: ${step.status.label()}")
        if (step.checks.isNotEmpty()) {
            appendLine()
            step.checks.forEach { check ->
                val detail = check.detail?.let { " - $it" }.orEmpty()
                appendLine("- [${if (check.passed) "x" else " "}] ${check.name}$detail")
            }
        }
        if (step.screenshots.isNotEmpty()) {
            appendLine()
            appendLine("Screenshots:")
            step.screenshots.forEach { appendLine("- [$it]($it)") }
        }
        if (step.sounds.isNotEmpty()) {
            appendLine()
            appendLine("Sounds:")
            step.sounds.forEach { appendLine("- ${it.atMillis} ms `${it.soundId}`") }
        }
        if (step.timings.isNotEmpty()) {
            appendLine()
            appendLine("Timings:")
            step.timings.forEach { timing ->
                appendLine("- ${timing.name}: ${timing.values.entries.joinToString { (key, value) -> "$key $value" }}")
            }
        }
        if (step.replays.isNotEmpty()) {
            appendLine()
            appendLine("Replays:")
            step.replays.forEach { appendLine("- `${it.rule}` match ${it.matchIndex}: ${it.transactionCount} transactions, sha256 `${it.sha256}` ([${it.file}](${it.file}))") }
        }
        step.error?.let {
            appendLine()
            appendLine("Error:")
            appendLine()
            appendLine("```text")
            appendLine(it)
            appendLine("```")
        }
    }
}

/** 結果在報告中的寫法。 */
private fun AutotestStatus.label(): String = when (this) {
    AutotestStatus.PASSED -> "PASSED"
    AutotestStatus.FAILED -> "FAILED"
    AutotestStatus.SKIPPED -> "SKIPPED"
    AutotestStatus.ABORTED -> "ABORTED"
}

/**
 * 列舉值在報告 JSON 中的名稱。
 *
 * @return 名稱，例如 `clean`。
 */
private fun AutotestWorktreeState.wireName(): String = AutotestWorktreeState.serializer().descriptor.getElementName(ordinal)

/**
 * 列舉值在報告 JSON 中的名稱。
 *
 * @return 名稱，例如 `sprint-trial`。
 */
private fun AutotestTickMode.wireName(): String = AutotestTickMode.serializer().descriptor.getElementName(ordinal)
