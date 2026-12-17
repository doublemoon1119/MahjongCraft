package com.doublemoon1119.mahjongcraft.buildlogic.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import dev.detekt.api.RuleName
import java.net.URI
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.psiUtil.getParentOfType
import org.jetbrains.kotlin.psi.psiUtil.isAncestor

/**
 * 檢查程式是否直接讀取系統時間。時間一律經過可替換的時鐘取得，測試才能控制時間。
 *
 * - 以「型別.成員」判斷，例如 `System.nanoTime`、`Clock.System`、`TimeSource.Monotonic`、`LocalDateTime.now` 與
 *   Minecraft 的 `Util.getMillis`；完整限定名稱看最後一段型別名稱。
 * - 參數的預設值不回報：那是注入點，呼叫端可以傳入其他時鐘。
 * - 時鐘的實作本身以 `@Suppress("DirectSystemTime")` 標在只負責讀取時間的宣告上。
 *
 * @param config 規則的 detekt 設定。
 */
class DirectSystemTimeRule(
    config: Config = Config.empty,
) : Rule(config, DESCRIPTION, URI.create(URL)) {
    /** 規則在 MahjongCraft 規則集合中的名稱。 */
    override val ruleName: RuleName = RuleName("DirectSystemTime")

    /** 檢查每個「型別.成員」運算式。 */
    override fun visitDotQualifiedExpression(expression: KtDotQualifiedExpression) {
        super.visitDotQualifiedExpression(expression)
        val owner = expression.receiverExpression.text.substringAfterLast('.')
        val selector = expression.selectorExpression ?: return
        val member = (selector as? KtCallExpression)?.calleeExpression?.text ?: selector.text
        if (member !in SYSTEM_TIME_MEMBERS[owner].orEmpty()) return
        val parameter = expression.getParentOfType<KtParameter>(strict = true)
        if (parameter?.defaultValue?.isAncestor(expression) == true) return
        report(Finding(Entity.from(expression), "$MESSAGE_PREFIX`$owner.$member`."))
    }

    private companion object {
        /** 直接讀取系統時間的成員，以型別名稱索引。 */
        val SYSTEM_TIME_MEMBERS: Map<String, Set<String>> = mapOf(
            "System" to setOf("currentTimeMillis", "nanoTime"),
            "Clock" to setOf("System", "systemUTC", "systemDefaultZone"),
            "TimeSource" to setOf("Monotonic"),
            "Util" to setOf("getMillis", "getNanos", "getEpochMillis"),
            "Calendar" to setOf("getInstance"),
        ) + listOf("Instant", "LocalDate", "LocalDateTime", "LocalTime", "ZonedDateTime", "OffsetDateTime", "OffsetTime", "Year", "YearMonth")
            .associateWith { setOf("now") }

        /** 規則說明。 */
        const val DESCRIPTION: String =
            "Read time through a replaceable clock; system time is read only by clock implementations that suppress this rule, " +
                "and parameter defaults may name a system clock."

        /** 回報訊息的開頭，後接型別與成員名稱。 */
        const val MESSAGE_PREFIX: String = "Take the time from a replaceable clock instead of "

        /** 規則說明文件。 */
        const val URL: String = "https://github.com/doublemoon1119/MahjongCraft/blob/refactor/v2/docs/contributing/code-style.md"
    }
}
