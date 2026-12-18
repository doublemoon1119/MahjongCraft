package com.doublemoon1119.mahjongcraft.platform.minecraft.mod.server.warmup

/**
 * 從幾個起點類別出發，沿著 class 檔提到的類別一路找下去，把找到的類別預先載入並驗證，但不初始化也不執行。
 *
 * - 驗證透過讀取類別宣告的方法觸發，JVM 會在讀取前先連結類別；類別第一次被使用時就不必再在使用的執行緒上驗證。
 *
 * - 只處理名稱以 [packagePrefix] 開頭的類別，其他 mod 與 Minecraft 的類別不碰。
 * - [excluded] 為 true 的類別不主動載入，也不再從它往下找，例如不能直接載入的 mixin，或專用伺服器上的用戶端程式。
 *   讀取方法時 JVM 會一併載入方法參數與回傳型別，所以出現在其他類別方法簽章中的類別仍會被載入；載入失敗時只計數。
 * - 找不到 class 檔的名稱直接略過；載入失敗的類別只計數，不中斷其他類別。
 * - 只在呼叫的執行緒上執行，不另開執行緒。
 *
 * @property classLoader 讀取 class 檔與載入類別使用的類別載入器。
 * @property packagePrefix 要預先載入的類別名稱前綴，JVM 內部格式，例如 `com/example/`。
 * @property excluded 判斷內部名稱是否要略過。
 */
internal class ReachableClassPreloader(
    private val classLoader: ClassLoader,
    private val packagePrefix: String,
    private val excluded: (String) -> Boolean,
) {
    /**
     * 預先載入 [roots] 能找到的類別。
     *
     * @param roots 起點類別。
     * @return 載入與失敗的數量。
     */
    fun preload(roots: List<Class<*>>): Result {
        val seen = roots.mapTo(mutableSetOf()) { it.name.replace('.', '/') }
        val pending = ArrayDeque(seen)
        var loaded = 0
        var failed = 0
        while (pending.isNotEmpty()) {
            val name = pending.removeFirst()
            val classFile = classLoader.getResourceAsStream("$name.class")?.use { it.readBytes() } ?: continue
            val references = runCatching { ClassFileReferences.referencedClassNames(classFile) }.getOrElse { emptySet() }
            for (reference in references) {
                if (reference.startsWith(packagePrefix) && !excluded(reference) && seen.add(reference)) pending += reference
            }
            try {
                Class.forName(name.replace('/', '.'), false, classLoader).declaredMethods
                loaded++
            } catch (_: ClassNotFoundException) {
                failed++
            } catch (_: LinkageError) {
                failed++
            }
        }
        return Result(loaded = loaded, failed = failed)
    }

    /**
     * 一次預先載入的結果。
     *
     * @property loaded 成功載入的類別數，包括起點與本來就已載入的類別。
     * @property failed 有 class 檔但載入或驗證失敗的類別數。
     */
    data class Result(val loaded: Int, val failed: Int)

    /** 預先載入的名稱判斷。 */
    companion object {
        /**
         * 內部名稱是否有一段套件名稱等於 [segment]，例如 `mixin` 或 `client`。
         *
         * @param name 內部名稱。
         * @param segment 套件名稱。
         * @return 有這一段時為 true。
         */
        fun hasPackageSegment(name: String, segment: String): Boolean = name.split('/').dropLast(1).contains(segment)
    }
}
