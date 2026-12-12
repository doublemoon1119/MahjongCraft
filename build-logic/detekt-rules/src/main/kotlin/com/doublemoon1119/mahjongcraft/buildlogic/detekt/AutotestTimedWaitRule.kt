package com.doublemoon1119.mahjongcraft.buildlogic.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import dev.detekt.api.RuleName
import java.net.URI
import org.jetbrains.kotlin.psi.KtCallExpression

/**
 * 檢查自動測試的程式是否以實際時間暫停或設時限。
 *
 * - 只檢查自動測試與展示場景的套件（套件名稱含 `.debug.autotest` 或 `.debug.showcase`）。
 * - 自動測試一律等明確的條件，經過的時間以遊戲刻計；實際時間的時限會讓結果取決於機器快慢，也會擋住刻加速。
 * - 以函式名稱判斷，例如 `withTimeout`、`withTimeoutOrNull`、`delay`、`sleep`、`orTimeout`；以別名匯入時看原本的名稱。
 * - 例外以 `@Suppress("AutotestTimedWait")` 標在只負責那段等待的宣告上，並說明為何不影響結果，例如等待框架的輪詢暫停、
 *   等待紀錄的背景寫出間隔與停止時的等待上限。
 *
 * @param config 規則的 detekt 設定。
 */
class AutotestTimedWaitRule(
    config: Config = Config.empty,
) : Rule(config, DESCRIPTION, URI.create(URL)) {
    /** 規則在 MahjongCraft 規則集合中的名稱。 */
    override val ruleName: RuleName = RuleName("AutotestTimedWait")

    /** 檢查自動測試套件中的每個呼叫。 */
    override fun visitCallExpression(expression: KtCallExpression) {
        super.visitCallExpression(expression)
        val packageName = expression.containingKtFile.packageFqName.asString()
        if (AUTOTEST_PACKAGE_SEGMENTS.none { "$packageName.".contains("$it.") }) return
        val name = expression.calleeExpression?.text ?: return
        // 以別名匯入的函式依原本的名稱判斷。
        val original = expression.containingKtFile.importDirectives.firstOrNull { it.aliasName == name }?.importedFqName?.shortName()?.asString() ?: name
        if (original in TIMED_CALLS) report(Finding(Entity.from(expression), "$MESSAGE_PREFIX`$original`."))
    }

    private companion object {
        /** 受檢查的套件名稱片段。 */
        val AUTOTEST_PACKAGE_SEGMENTS: List<String> = listOf(".debug.autotest", ".debug.showcase")

        /** 以實際時間暫停或設時限的函式。 */
        val TIMED_CALLS: Set<String> = setOf("withTimeout", "withTimeoutOrNull", "delay", "sleep", "orTimeout", "completeOnTimeout")

        /** 規則說明。 */
        const val DESCRIPTION: String =
            "Autotest code waits on explicit conditions and counts game ticks; real time is allowed only in declarations that " +
                "suppress this rule and never decide a result."

        /** 回報訊息的開頭，後接函式名稱。 */
        const val MESSAGE_PREFIX: String = "Wait on an explicit condition instead of real time: "

        /** 規則說明文件。 */
        const val URL: String = "https://github.com/doublemoon1119/MahjongCraft/blob/refactor/v2/docs/contributing/code-style.md"
    }
}
