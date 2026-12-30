package com.doublemoon1119.mahjongcraft.buildlogic

import org.gradle.api.GradleException
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.testing.Test
import org.gradle.process.CommandLineArgumentProvider
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.DosFileAttributeView

/** 各測試工作暫存資料夾的上一層，直接位在模組的 build 資料夾中。 */
private const val TEST_TEMPORARY_PARENT = "test-tmp"

/**
 * 讓測試 JVM 的 `java.io.tmpdir` 指向 `build/test-tmp/<工作名稱>`。
 *
 * - 測試以 `createTempDirectory` 等建立的暫存檔都落在這裡，不會累積在系統的暫存資料夾。
 * - 測試實際執行前清空並建立；成功結束後刪除。測試失敗時留下內容供檢查，到下一次實際執行或 `clean` 時移除；沒有實際執行
 *   （已是最新、取用快取、沒有來源）時兩者都不做。
 * - 路徑以不列為輸入的參數傳入，不影響測試結果的快取。
 * - `build-logic` 自己的測試以 `build-logic/gradle/test-temporary-directory.gradle.kts` 做同樣的事。
 */
internal fun Test.isolateTestTemporaryDirectory() {
    val buildDirectory = project.layout.buildDirectory.get().asFile
    val taskName = name
    jvmArgumentProviders += TestTemporaryDirectoryArgument(buildDirectory.resolve("$TEST_TEMPORARY_PARENT/$taskName"))
    doFirst {
        resetTestTemporaryDirectory(buildDirectory, taskName)
    }
    doLast {
        deleteTestTemporaryDirectory(buildDirectory, taskName)
    }
}

/**
 * 測試 JVM 的暫存資料夾參數。
 *
 * @property directory 暫存資料夾；位置不同不影響測試結果，所以不列為輸入。
 */
internal class TestTemporaryDirectoryArgument(@get:Internal val directory: File) : CommandLineArgumentProvider {
    override fun asArguments(): Iterable<String> = listOf("-Djava.io.tmpdir=${directory.absolutePath}")
}

/**
 * 清空並建立 `build/test-tmp/<name>`。
 *
 * @param buildDirectory 模組的 build 資料夾。
 * @param name 測試工作名稱，作為單一層的資料夾名稱。
 * @throws GradleException `build/test-tmp` 不是 build 資料夾中真正的資料夾（例如被換成連結），此時什麼都不動；或無法刪除、建立。
 */
internal fun resetTestTemporaryDirectory(buildDirectory: File, name: String) {
    try {
        val parent = testTemporaryParent(buildDirectory, create = true) ?: error("The parent was just created")
        val directory = parent.resolve(singleSegment(name))
        deleteTree(directory)
        Files.createDirectory(directory)
    } catch (e: IOException) {
        throw GradleException("Could not prepare the test temporary directory for $name in $buildDirectory", e)
    }
}

/**
 * 刪除 `build/test-tmp/<name>` 與其中所有內容；不存在時不做事。
 *
 * @param buildDirectory 模組的 build 資料夾。
 * @param name 測試工作名稱，作為單一層的資料夾名稱。
 * @throws GradleException `build/test-tmp` 不是 build 資料夾中真正的資料夾（例如被換成連結），此時什麼都不動；或有內容刪不掉
 *   （例如仍被其他程式開啟），原因保留在例外中。
 */
internal fun deleteTestTemporaryDirectory(buildDirectory: File, name: String) {
    try {
        val parent = testTemporaryParent(buildDirectory, create = false) ?: return
        deleteTree(parent.resolve(singleSegment(name)))
    } catch (e: IOException) {
        throw GradleException("Could not delete the test temporary directory for $name in $buildDirectory", e)
    }
}

/**
 * 取得並確認 `build/test-tmp`：它必須是 build 資料夾中真正的資料夾，不是連結，實際位置就是實際的 build 資料夾底下的 `test-tmp`。
 *
 * @param buildDirectory 模組的 build 資料夾。
 * @param create 為 true 時建立不存在的 build 資料夾與 `test-tmp`。
 * @return `build/test-tmp`；[create] 為 false 且不存在時為 null。
 * @throws GradleException 不符合上述條件。
 */
private fun testTemporaryParent(buildDirectory: File, create: Boolean): Path? {
    val build = buildDirectory.toPath().toAbsolutePath()
    // 已存在時不呼叫 createDirectories：build 資料夾本身是符號連結時它會失敗。
    if (!Files.exists(build)) {
        if (!create) return null
        Files.createDirectories(build)
    }
    val parent = build.resolve(TEST_TEMPORARY_PARENT)
    if (!Files.exists(parent, LinkOption.NOFOLLOW_LINKS)) {
        if (!create) return null
        try {
            Files.createDirectory(parent)
        } catch (_: FileAlreadyExistsException) {
            // 同一個模組的另一個測試工作同時建立了它；下面照樣確認。
        }
    }
    val expected = build.toRealPath().resolve(TEST_TEMPORARY_PARENT)
    if (isLink(parent) || !Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS) || parent.toRealPath() != expected) {
        throw GradleException("$parent must be a plain directory at $expected")
    }
    return parent
}

/**
 * @param name 名稱。
 * @return [name]；它必須是單一層的資料夾名稱。
 */
private fun singleSegment(name: String): String {
    require(name.isNotEmpty() && name != "." && name != ".." && name.none { it == '/' || it == '\\' }) { "Not a single folder name: $name" }
    return name
}

/**
 * 刪除 [root] 與其中所有內容；不存在時不做事。
 *
 * - 符號連結與 Windows 的 junction 只刪連結本身，不走進去，不碰連結指向的內容；[root] 本身是連結時也一樣。
 * - 只對一般檔案取消唯讀（例如 git 物件檔），Windows 上不取消就刪不掉。以硬連結放進來的檔案與外部共用唯讀屬性，測試不建立這種
 *   檔案。
 *
 * @param root 要刪除的路徑。
 */
internal fun deleteTree(root: Path) {
    if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) return
    if (isLink(root)) {
        Files.delete(root)
        return
    }
    Files.walkFileTree(root, TestTemporaryDirectoryDeleter(root.toRealPath()))
}

/**
 * @param path 路徑。
 * @return 是符號連結或 Windows 的 junction（不是符號連結的重新剖析點）時為 true。
 */
private fun isLink(path: Path): Boolean {
    val attributes = Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
    return attributes.isSymbolicLink || attributes.isOther
}

/**
 * 由下而上刪除 [root] 底下的內容，不走進連結。
 *
 * @property root 資料夾的實際路徑；實際路徑不在它底下的資料夾視為連結。
 */
private class TestTemporaryDirectoryDeleter(private val root: Path) : SimpleFileVisitor<Path>() {
    override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
        if (isLink(dir) || !dir.toRealPath().startsWith(root)) {
            Files.delete(dir)
            return FileVisitResult.SKIP_SUBTREE
        }
        return FileVisitResult.CONTINUE
    }

    override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
        if (attrs.isRegularFile) Files.getFileAttributeView(file, DosFileAttributeView::class.java, LinkOption.NOFOLLOW_LINKS)?.setReadOnly(false)
        Files.delete(file)
        return FileVisitResult.CONTINUE
    }

    // Windows 的 junction 被當成資料夾先開啟；指向的資料夾已不存在時開啟失敗，這時只刪連結本身。
    override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
        if (!Files.exists(file, LinkOption.NOFOLLOW_LINKS) || !isLink(file)) throw exc
        Files.delete(file)
        return FileVisitResult.CONTINUE
    }

    override fun postVisitDirectory(dir: Path, exc: IOException?): FileVisitResult {
        if (exc != null) throw exc
        Files.delete(dir)
        return FileVisitResult.CONTINUE
    }
}
