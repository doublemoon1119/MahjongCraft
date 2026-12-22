package com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility

/** 一個宣告：內容、是否有自己的區塊，以及固定不變的識別。 */
private val KLIB_DECLARATION: Regex = Regex("""^( *)(.+?)( \{)? // (\S+\|.*)$""")

/** 決定能否覆寫的修飾詞，和其餘部分分開比較。 */
private val MODALITIES: Set<String> = setOf("final", "open", "abstract", "sealed")

/** 有預設值的參數在宣告中的寫法。 */
private const val DEFAULT_VALUE: String = " = ..."

/** 宣告類別、介面或物件的關鍵字。 */
private val CLASSIFIERS: Set<String> = setOf("class", "interface", "object")

/** 新增後，既有的完整 `when` 無法涵蓋的 enum 項目的開頭。 */
private const val ENUM_ENTRY: String = "enum entry "

/**
 * klib 簽章檔中的一個宣告。
 *
 * @property id 固定不變的識別，參數型別改變時也會改變。
 * @property owner 包含它的宣告的識別；最外層的宣告為 null。
 * @property modality [MODALITIES] 中的修飾詞；沒有時為 null。
 * @property text 去掉 [modality] 與預設值的內容；類別不含上層型別。
 * @property defaults 每個預設值在 [text] 中的位置；[text] 相同時可以逐一比較。
 * @property isClassifier 是否宣告類別、介面或物件。
 * @property supertypes 類別的上層型別，依出現的完整文字。
 */
private class KlibDeclaration(
    val id: String,
    val owner: String?,
    val modality: String?,
    val text: String,
    val defaults: Set<Int>,
    val isClassifier: Boolean,
    val supertypes: Set<String>,
) {
    /** 完整名稱，不含參數與種類。 */
    val name: String get() = id.substringBefore('|')

    /** 為屬性的 getter 或 setter 時，屬性的完整名稱；否則為 null。 */
    val property: String? get() = name.takeIf { ".<get-" in it || ".<set-" in it }?.substringBeforeLast(".<")
}

/**
 * 比對兩份 klib 簽章檔，找出不相容的改動。
 *
 * - 移除或改變的宣告、移除的上層型別與預設值，以及改成不能覆寫或必須實作的宣告。
 * - 既有的可實作型別新增必須實作的成員或上層型別、既有的 enum 新增項目，或既有的 sealed 型別新增子型別。新的上層型別可能帶來必須實作的
 *   成員，從這個檔案不一定看得出來，所以一律列出。
 * - sealed 型別只由函式庫自己實作，可以新增必須實作的成員，除非它有可以由別人實作的子型別。
 *
 * @param baseline 舊版本的簽章檔內容。
 * @param current 目前的簽章檔內容。
 * @return 不相容的改動，依宣告在檔案中的順序。
 */
internal fun klibApiProblems(baseline: String, current: String): List<String> {
    val old = parseKlibApi(baseline)
    val new = parseKlibApi(current)
    val changes = old.values.flatMap { declaration ->
        val kept = new[declaration.id]
        when {
            kept != null -> restrictions(declaration, kept)
            // 整個類別移除時不再逐一列出它的成員。
            declaration.owner != null && declaration.owner !in new -> emptyList()
            else -> listOf("removed ${declaration.id}")
        }
    }
    val sealedTypes = old.values.filter { it.modality == "sealed" }.map { it.name }.toSet()
    val oldNames = old.values.map { it.name }.toSet()
    val implementable = implementableTypes(new.values.filter { it.isClassifier })
    val newParents = new.values.filter { it.id in old && it.name in implementable }.flatMap { type ->
        (type.supertypes - old.getValue(type.id).supertypes).map { "${type.id} now also extends $it" }
    }
    // 既有的型別也可能新增 sealed 的上層型別。
    val newCases = new.values.flatMap { type ->
        val oldParents = old[type.id]?.supertypes.orEmpty().map { it.substringBefore('<') }
        (type.supertypes.map { it.substringBefore('<') } - oldParents.toSet()).filter { it in sealedTypes }.map { "added ${type.name} to sealed $it" }
    }
    // 屬性與它的 getter 一起新增時只列出屬性；既有的屬性新增 setter 時列出 setter。
    val additions = new.values.filter { it.id !in old && (it.property == null || it.property in oldNames) }.flatMap { declaration ->
        val owner = declaration.owner?.takeIf { it in old }?.let(new::get)
        buildList {
            if (owner != null && owner.name in implementable && declaration.modality == "abstract" && !declaration.isClassifier) add("added abstract ${declaration.id}")
            if (owner != null && declaration.text.startsWith(ENUM_ENTRY)) add("added enum entry ${declaration.name}")
        }
    }
    return changes + newParents + additions + newCases
}

/** 找出函式庫以外的程式可以實作的型別的完整名稱，包括有這種子型別的 sealed 型別。 */
private fun implementableTypes(types: List<KlibDeclaration>): Set<String> {
    val names = types.filter { it.modality == "open" || it.modality == "abstract" }.mapTo(mutableSetOf()) { it.name }
    do {
        val parents = types.filter { it.name in names }.flatMap { type -> type.supertypes.map { it.substringBefore('<') } }
    } while (names.addAll(parents))
    return names
}

/** 列出保留的宣告改變的部分。 */
private fun restrictions(old: KlibDeclaration, new: KlibDeclaration): List<String> = buildList {
    // `val` 改成 `var` 只多了 setter。
    if (old.text != new.text && old.text.replaceFirst("val ", "var ") != new.text) add("${old.id} changed from '${old.text}' to '${new.text}'")
    (old.supertypes - new.supertypes).forEach { add("${old.id} no longer extends $it") }
    if (old.text == new.text && !new.defaults.containsAll(old.defaults)) add("${old.id} lost a default value")
    if (new.modality != old.modality && new.modality != "open") add("${old.id} changed from ${old.modality} to ${new.modality}")
}

/** 讀取 klib 簽章檔，key 為宣告的識別。 */
private fun parseKlibApi(text: String): Map<String, KlibDeclaration> {
    val declarations = linkedMapOf<String, KlibDeclaration>()
    val owners = ArrayDeque<Pair<Int, String>>()
    text.lines().filterNot { it.startsWith("//") || it.isBlank() || it.trim() == "}" }.forEach { line ->
        val match = requireNotNull(KLIB_DECLARATION.matchEntire(line)) { "Unknown line in a klib signature file: $line" }
        val (indent, declaration, opens, id) = match.destructured
        while (owners.isNotEmpty() && owners.last().first >= indent.length) owners.removeLast()
        val (modalities, rest) = declaration.split(' ').partition { it in MODALITIES }
        val plain = rest.joinToString(" ")
        val classifier = id.endsWith("|null[0]") && rest.any { it in CLASSIFIERS }
        declarations[id] = KlibDeclaration(
            id = id,
            owner = owners.lastOrNull()?.second,
            modality = modalities.singleOrNull(),
            text = (if (classifier) plain.substringBefore(" : ") else plain).replace(DEFAULT_VALUE, ""),
            defaults = plain.split(DEFAULT_VALUE).dropLast(1).runningFold(0) { offset, part -> offset + part.length }.drop(1).toSet(),
            isClassifier = classifier,
            supertypes = if (classifier) splitTypes(plain.substringAfter(" : ", "")) else emptySet(),
        )
        if (opens.isNotEmpty()) owners.addLast(indent.length to id)
    }
    return declarations
}

/** 以最外層的逗號分開型別，不拆開型別參數。 */
private fun splitTypes(text: String): Set<String> {
    val types = mutableSetOf<String>()
    var depth = 0
    var start = 0
    text.forEachIndexed { index, char ->
        when {
            char == '<' || char == '(' -> depth++
            (char == '>' && text.getOrNull(index - 1) != '-') || char == ')' -> depth--
            char == ',' && depth == 0 -> {
                types += text.substring(start, index).trim()
                start = index + 1
            }
        }
    }
    types += text.substring(start).trim()
    return types - ""
}
