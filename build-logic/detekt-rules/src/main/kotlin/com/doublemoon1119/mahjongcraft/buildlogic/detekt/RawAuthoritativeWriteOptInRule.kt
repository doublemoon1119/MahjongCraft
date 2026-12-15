package com.doublemoon1119.mahjongcraft.buildlogic.detekt

import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import dev.detekt.api.RuleName
import java.net.URI
import org.jetbrains.kotlin.psi.KtAnnotationEntry
import org.jetbrains.kotlin.psi.KtClassLiteralExpression
import org.jetbrains.kotlin.psi.KtDotQualifiedExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtSimpleNameExpression
import org.jetbrains.kotlin.psi.psiUtil.collectDescendantsOfType

/**
 * 檢查原始碼是否自行取得直接寫入權威狀態的 opt-in。
 *
 * - 直接寫入只開放給建置慣例加上編譯參數的編譯：flow server、開發工具模組與測試；其他程式碼改用 flow server 的具名入口。
 * - 回報以 `@OptIn`／`@file:OptIn` 使用這個標記，包括以別名匯入的標記。
 * - flow server 套件之外，回報直接標上這個標記（等於把 opt-in 傳給呼叫端）。
 * - 回報以 `@Suppress`／`@file:Suppress` 壓掉 opt-in 錯誤（`OPT_IN_USAGE_ERROR`、`OPT_IN_OVERRIDE_ERROR`）。detekt 遵從壓掉
 *   這條規則本身的 `@Suppress`，那種情況由建置的檢查工作掃描原始碼抓出。
 * - 只檢查 Kotlin 原始碼。
 *
 * @param config 規則的 detekt 設定。
 */
class RawAuthoritativeWriteOptInRule(
    config: Config = Config.empty,
) : Rule(config, DESCRIPTION, URI.create(URL)) {
    /** 規則在 MahjongCraft 規則集合中的名稱。 */
    override val ruleName: RuleName = RuleName(RULE_NAME)

    /** 檢查每個註解。 */
    override fun visitAnnotationEntry(annotationEntry: KtAnnotationEntry) {
        super.visitAnnotationEntry(annotationEntry)
        val file = annotationEntry.containingKtFile
        val name = file.originalName(annotationEntry.shortName?.asString() ?: return)
        val message = when (name) {
            "OptIn" -> MESSAGE_OPT_IN.takeIf { file.namesMarker(annotationEntry) }
            "Suppress" -> MESSAGE_SUPPRESS.takeIf { annotationEntry.valueArguments.any { argument -> SUPPRESSED_IDS.any { it in argument.getArgumentExpression()?.text.orEmpty() } } }
            MARKER -> MESSAGE_MARKER.takeUnless { "${file.packageFqName.asString()}.".startsWith("$FLOW_SERVER_PACKAGE.") }
            else -> null
        }
        message?.let { report(Finding(Entity.from(annotationEntry), it)) }
    }

    /**
     * 以別名匯入的名稱換回原本的名稱。
     *
     * @param name 原始碼中的名稱。
     * @return 原本的名稱；不是別名時為 [name]。
     */
    private fun KtFile.originalName(name: String): String =
        importDirectives.firstOrNull { it.aliasName == name }?.importedFqName?.shortName()?.asString() ?: name

    /**
     * 註解參數中是否有指向這個標記的類別字面值，例如 `RawAuthoritativeWrite::class`、別名的 `Raw::class`，或具名陣列
     * `markerClass = [RawAuthoritativeWrite::class]` 中的一項。讀語法樹中的類別字面值，不受註解或空白影響。
     *
     * @param annotationEntry `@OptIn` 註解。
     * @return 指向標記時為 true。
     */
    private fun KtFile.namesMarker(annotationEntry: KtAnnotationEntry): Boolean =
        annotationEntry.valueArgumentList?.collectDescendantsOfType<KtClassLiteralExpression>().orEmpty().any { literal ->
            val receiver = literal.receiverExpression
            val name = (if (receiver is KtDotQualifiedExpression) receiver.selectorExpression else receiver) as? KtSimpleNameExpression
            name?.getReferencedName()?.let { originalName(it) } == MARKER
        }

    private companion object {
        /** 規則名稱，也用來檢查壓掉這條規則的 `@Suppress`。 */
        const val RULE_NAME: String = "RawAuthoritativeWriteOptIn"

        /** 標記的簡單名稱。 */
        const val MARKER: String = "RawAuthoritativeWrite"

        /** 可以直接標上標記的 flow server 套件。 */
        const val FLOW_SERVER_PACKAGE: String = "com.doublemoon1119.mahjongcraft.flow.server"

        /** 不可以壓掉的診斷與規則。 */
        val SUPPRESSED_IDS: List<String> = listOf("OPT_IN_USAGE_ERROR", "OPT_IN_OVERRIDE_ERROR", RULE_NAME)

        /** 規則說明。 */
        const val DESCRIPTION: String =
            "Only the compilations that the build convention allows may write authoritative state directly; other code uses the " +
                "named flow entries."

        /** 以 `@OptIn` 取得時的訊息。 */
        const val MESSAGE_OPT_IN: String = "Do not opt in to raw authoritative writes in source; use a named flow entry instead."

        /** 在 flow server 之外標上標記時的訊息。 */
        const val MESSAGE_MARKER: String = "Only the flow server marks raw authoritative writes; use a named flow entry instead."

        /** 壓掉 opt-in 錯誤或這條規則時的訊息。 */
        const val MESSAGE_SUPPRESS: String = "Do not suppress opt-in errors or this rule; use a named flow entry instead."

        /** 規則說明文件。 */
        const val URL: String = "https://github.com/doublemoon1119/MahjongCraft/blob/refactor/v2/docs/contributing/code-style.md"
    }
}
