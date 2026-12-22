package com.doublemoon1119.mahjongcraft.buildlogic.publishing.compatibility

/** 類別的第一行，例如 `public final class com/example/A : com/example/B {`。 */
private val CLASS_HEADER: Regex = Regex("""^(.*?\b(?:class|interface)) (?:class )?(\S+)(?: : (.*))? \{$""")

/** 只影響能否覆寫或看見的修飾詞，和其餘部分分開比較。 */
private val JVM_MODIFIERS: Set<String> = setOf("public", "protected", "final", "abstract")

/**
 * JVM 簽章檔中的一個宣告。
 *
 * @property modifiers [JVM_MODIFIERS] 中有的修飾詞。
 * @property supertypes 類別的上層型別；成員為空。
 */
private class JvmDeclaration(val modifiers: Set<String>, val supertypes: Set<String> = emptySet())

/**
 * JVM 簽章檔中的一個類別。
 *
 * @property kind 去掉修飾詞的種類，例如 `interface class`。
 * @property declaration 類別本身。
 * @property members 每個成員，key 為去掉修飾詞的簽章。
 */
private class JvmClass(val kind: String, val declaration: JvmDeclaration, val members: Map<String, JvmDeclaration>) {
    /** 是否為 enum。 */
    val isEnum: Boolean get() = "java/lang/Enum" in declaration.supertypes
}

/**
 * 比對兩份 JVM 簽章檔，找出會讓照著舊版本編譯的程式無法執行的改動。
 *
 * - 移除的類別、成員與上層型別，以及改成不能覆寫、必須實作或較不公開的宣告。
 * - 有 [sealedTypes] 時，另外列出既有的可實作型別新增的必須實作的成員與上層型別、既有的 enum 新增的項目，以及既有的 sealed 型別新增的
 *   子型別。
 *
 * @param baseline 舊版本的簽章檔內容。
 * @param current 目前的簽章檔內容。
 * @param sealedTypes 模組目前的 sealed 型別，見 [sealedTypes]。模組另有 klib 簽章檔時由它檢查新增的內容，這裡為 null。
 * @return 不相容的改動，依類別名稱排序。
 */
internal fun jvmApiProblems(baseline: String, current: String, sealedTypes: Set<String>?): List<String> {
    val currentClasses = parseJvmApi(current)
    val baselineClasses = parseJvmApi(baseline)
    val implementable = implementableTypes(currentClasses, sealedTypes.orEmpty())
    val changes = baselineClasses.toSortedMap().flatMap { (name, old) ->
        val new = currentClasses[name] ?: return@flatMap listOf("removed $name")
        buildList {
            if (old.kind != new.kind) add("$name changed from '${old.kind}' to '${new.kind}'")
            (old.declaration.supertypes - new.declaration.supertypes).forEach { add("$name no longer extends $it") }
            addAll(restrictions(old.declaration, new.declaration).map { "$name is now $it" })
            old.members.forEach { (signature, member) ->
                val kept = new.members[signature]
                if (kept == null) add("removed $name: $signature") else addAll(restrictions(member, kept).map { "$name: $signature is now $it" })
            }
            if (sealedTypes != null) addAll(additions(name, old, new, implementable = name in implementable))
        }
    }
    if (sealedTypes == null) return changes
    val newCases = currentClasses.toSortedMap().flatMap { (name, type) ->
        val added = type.declaration.supertypes - baselineClasses[name]?.declaration?.supertypes.orEmpty()
        added.filter { it in baselineClasses && it in sealedTypes }.map { "added $name to sealed $it" }
    }
    return changes + newCases
}

/** 找出函式庫以外的程式可以實作的類別，包括有這種子型別的 sealed 型別。 */
private fun implementableTypes(classes: Map<String, JvmClass>, sealedTypes: Set<String>): Set<String> {
    val names = classes.filter { (name, type) -> "final" !in type.declaration.modifiers && name !in sealedTypes }.keys.toMutableSet()
    do {
        val parents = names.mapNotNull(classes::get).flatMap { it.declaration.supertypes }
    } while (names.addAll(parents))
    return names
}

/** 找出既有類別新增後，會讓照著舊版本寫的實作或 `when` 失敗的內容。 */
private fun additions(name: String, old: JvmClass, new: JvmClass, implementable: Boolean): List<String> {
    val parents = if (implementable) new.declaration.supertypes - old.declaration.supertypes else emptySet()
    return parents.map { "$name now also extends $it" } + new.members.filterKeys { it !in old.members }.mapNotNull { (signature, member) ->
        when {
            implementable && "abstract" in member.modifiers -> "$name: added abstract $signature"
            old.isEnum && signature.startsWith("static field ") && signature.endsWith(" L$name;") -> "$name: added enum entry ${signature.split(' ')[2]}"
            else -> null
        }
    }
}

/** 列出宣告多出的限制。 */
private fun restrictions(old: JvmDeclaration, new: JvmDeclaration): List<String> = buildList {
    addAll((new.modifiers - old.modifiers).filter { it == "final" || it == "abstract" })
    if ("public" in old.modifiers && "public" !in new.modifiers) add("protected")
}

/** 讀取 JVM 簽章檔，key 為類別名稱。 */
private fun parseJvmApi(text: String): Map<String, JvmClass> {
    val classes = mutableMapOf<String, JvmClass>()
    var members = mutableMapOf<String, JvmDeclaration>()
    text.lines().forEach { line ->
        val header = CLASS_HEADER.matchEntire(line)
        when {
            header != null -> {
                members = mutableMapOf()
                val (kind, name, supertypes) = header.destructured
                val (modifiers, rest) = splitModifiers(kind)
                classes[name] = JvmClass(rest, JvmDeclaration(modifiers, supertypes.split(", ").filter(String::isNotEmpty).toSet()), members)
            }
            line.startsWith("\t") -> splitModifiers(line.trim()).let { (modifiers, rest) -> members[rest] = JvmDeclaration(modifiers) }
            else -> require(line.isEmpty() || line == "}") { "Unknown line in a JVM signature file: $line" }
        }
    }
    return classes
}

/** 把宣告分成 [JVM_MODIFIERS] 中的修飾詞與其餘部分。 */
private fun splitModifiers(declaration: String): Pair<Set<String>, String> {
    val (modifiers, rest) = declaration.split(' ').partition { it in JVM_MODIFIERS }
    return modifiers.toSet() to rest.joinToString(" ")
}
