package com.doublemoon1119.mahjongcraft.buildlogic.detekt

import com.intellij.psi.PsiFile
import dev.detekt.api.Config
import dev.detekt.api.Entity
import dev.detekt.api.Finding
import dev.detekt.api.Rule
import dev.detekt.api.RuleName
import java.net.URI
import org.jetbrains.kotlin.kdoc.psi.api.KDoc
import org.jetbrains.kotlin.lexer.KtTokens
import org.jetbrains.kotlin.psi.KtClass
import org.jetbrains.kotlin.psi.KtDeclaration
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtFunction
import org.jetbrains.kotlin.psi.KtParameter
import org.jetbrains.kotlin.psi.KtProperty
import org.jetbrains.kotlin.psi.KtTreeVisitorVoid
import org.jetbrains.kotlin.psi.KtTypeParameterListOwner

/**
 * 檢查 KDoc 的 `@param` 與 `@property` 標籤與宣告一致。
 *
 * - 類別 KDoc 以 `@property` 記錄主要建構子中的 `val`／`var` 參數，以 `@param` 記錄其他建構子參數。
 * - 類別 KDoc 可以用 `@property` 記錄類別本體的屬性，包含與不帶 `val`／`var` 的建構子參數同名的屬性。
 * - 函式與次要建構子以 `@param` 記錄參數。型別參數可以用 `@param` 記錄，但不要求。
 * - 標籤名稱必須存在，順序必須與參數的宣告順序一致。同一種標籤不能重複記錄同一個名稱。
 * - 寫了任何參數標籤的 KDoc 必須記錄每一個參數。覆寫的建構子屬性沿用被覆寫宣告的說明，可以不寫。
 *
 * @param config 規則的 detekt 設定。
 */
class KDocParameterTagsRule(
    config: Config = Config.empty,
) : Rule(config, DESCRIPTION, URI.create(URL)) {
    /** 規則在 MahjongCraft 規則集合中的名稱。 */
    override val ruleName: RuleName = RuleName("KDocParameterTags")

    /** 檢查檔案內每個類別、函式與次要建構子的 KDoc。 */
    override fun visitFile(file: PsiFile) {
        if (file !is KtFile) return
        file.accept(object : KtTreeVisitorVoid() {
            /** 檢查宣告附帶的參數標籤。 */
            override fun visitDeclaration(declaration: KtDeclaration) {
                declaration.docComment?.let { comment ->
                    val parameters = when (declaration) {
                        is KtClass -> declaration.primaryConstructorParameters
                        is KtFunction -> declaration.valueParameters
                        else -> null
                    }
                    if (parameters != null) {
                        checkTags(declaration, parameters, parameterTags(comment.text), comment)
                    }
                }
                super.visitDeclaration(declaration)
            }
        })
    }

    /**
     * 比對參數標籤與宣告的參數。
     *
     * @param declaration 擁有 KDoc 的宣告。
     * @param parameters 宣告的參數：類別為主要建構子參數，函式為值參數。
     * @param tags KDoc 中依出現順序排列的 `@param` 與 `@property` 標籤。
     * @param comment 回報問題的位置。
     */
    private fun checkTags(declaration: KtDeclaration, parameters: List<KtParameter>, tags: List<ParameterTag>, comment: KDoc) {
        if (tags.isEmpty()) return
        val isClass = declaration is KtClass
        val parameterNames = parameters.mapNotNull(KtParameter::getName)
        val typeParameterNames = (declaration as? KtTypeParameterListOwner)?.typeParameters.orEmpty().mapNotNull { it.name }.toSet()
        val bodyPropertyNames = (declaration as? KtClass)?.body?.properties.orEmpty().mapNotNull(KtProperty::getName).toSet()
        val documentedParameters = mutableListOf<String>()
        val seenTags = mutableSetOf<ParameterTag>()
        tags.forEach { tag ->
            val name = tag.subject
            val isProperty = tag.name == PROPERTY_TAG
            val parameter = parameters.firstOrNull { it.name == name }
            when {
                name == null -> report(comment, "A KDoc @${tag.name} tag must name what it documents.")
                !seenTags.add(tag) -> report(comment, "The KDoc documents '$name' with @${tag.name} more than once.")
                isProperty && name in bodyPropertyNames && parameter?.hasValOrVar() != true -> Unit
                parameter != null -> {
                    val expectsProperty = isClass && parameter.hasValOrVar()
                    if (isProperty != expectsProperty) {
                        val expected = if (expectsProperty) PROPERTY_TAG else PARAM_TAG
                        report(comment, "Document '$name' with @$expected: ${kindDescription(isClass, expectsProperty)}.")
                    }
                    documentedParameters += name
                }
                !isProperty && name in typeParameterNames -> Unit
                else -> report(comment, "The KDoc documents '$name', which ${declarationDescription(declaration)} does not declare.")
            }
        }
        val documentedInOrder = documentedParameters.distinct()
        if (documentedInOrder != parameterNames.filter { it in documentedInOrder }) {
            report(comment, "List the parameter tags in the order the parameters are declared: ${parameterNames.joinToString()}.")
        }
        val missing = parameters
            .filterNot { it.hasModifier(KtTokens.OVERRIDE_KEYWORD) }
            .mapNotNull(KtParameter::getName)
            .filterNot { it in documentedInOrder }
        if (missing.isNotEmpty()) {
            report(comment, "The KDoc documents some parameters but not ${missing.joinToString { "'$it'" }}.")
        }
    }

    /**
     * 回報一個問題。
     *
     * @param comment 問題所在的 KDoc。
     * @param message 問題說明。
     */
    private fun report(comment: KDoc, message: String) {
        report(Finding(Entity.from(comment), message))
    }

    /**
     * 從 KDoc 文字依序取出 `@param` 與 `@property` 標籤，略過程式碼區塊。
     *
     * 直接讀文字，因為 KDoc 語法樹把 `@property` 等標籤當成新的段落，標籤不一定以獨立節點出現。
     *
     * @param text KDoc 的完整文字。
     * @return 依出現順序排列的參數標籤。
     */
    private fun parameterTags(text: String): List<ParameterTag> {
        var inFence = false
        return text.lines().mapNotNull { rawLine ->
            val line = rawLine.trim().removePrefix("/**").removeSuffix("*/").trim().removePrefix("*").trim()
            if (line.startsWith("```")) inFence = !inFence
            val match = TAG_LINE.matchEntire(line)
            if (inFence || match == null) null else ParameterTag(match.groupValues[1], match.groupValues[2].trim('[', ']').ifEmpty { null })
        }
    }

    /**
     * KDoc 中的一個參數標籤。
     *
     * @property name 標籤名稱，`param` 或 `property`。
     * @property subject 標籤記錄的名稱。沒有寫時為 null。
     */
    private data class ParameterTag(val name: String, val subject: String?)

    /**
     * 說明參數應使用的標籤種類。
     *
     * @param isClass 參數是否屬於類別的主要建構子。
     * @param isProperty 參數是否為建構子屬性。
     * @return 給錯誤訊息使用的說明。
     */
    private fun kindDescription(isClass: Boolean, isProperty: Boolean): String = when {
        isProperty -> "it is a constructor property"
        isClass -> "it is a constructor parameter without val or var"
        else -> "it is a function parameter"
    }

    /**
     * 說明宣告的種類。
     *
     * @param declaration 擁有 KDoc 的宣告。
     * @return 給錯誤訊息使用的說明。
     */
    private fun declarationDescription(declaration: KtDeclaration): String =
        if (declaration is KtClass) "the class or its primary constructor" else "the function"

    private companion object {
        /** 規則文件的專案位置。 */
        const val URL = "https://github.com/doublemoon1119/MahjongCraft/blob/main/docs/contributing/code-style.md#code-comments"

        /** 規則的用途說明。 */
        const val DESCRIPTION = "Checks that KDoc @param and @property tags match the declaration's parameters."

        /** 參數標籤的名稱。 */
        const val PARAM_TAG = "param"

        /** 屬性標籤的名稱。 */
        const val PROPERTY_TAG = "property"

        /** `@param` 或 `@property` 標籤開頭的一行，取出標籤名稱與記錄的名稱。 */
        val TAG_LINE = Regex("""@(param|property)(?:\s+(\S+))?(?:\s.*)?""")
    }
}
