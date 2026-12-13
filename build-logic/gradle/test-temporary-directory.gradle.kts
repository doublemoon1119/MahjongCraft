// build-logic 自己的測試工作：測試建立的暫存檔放在 build/test-tmp/<工作名稱>，不累積在系統的暫存資料夾。
// 與各模組的測試慣例（buildlogic 的 TestTemporaryDirectory.kt）相同；build-logic 不能套用自己提供的慣例，所以在這裡另寫一份。
// - 實際執行前清空並建立，成功後刪除。
// - build/test-tmp 必須是 build 資料夾中真正的資料夾，不是連結；不是時什麼都不動，直接失敗。
// - 符號連結與 Windows 的 junction 只刪連結本身；只對一般檔案取消唯讀。
// 程式整段寫在 lambda 內、不引用這個腳本的成員，設定快取才能保存工作的動作。

import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.DosFileAttributeView

tasks.withType(Test::class.java).configureEach {
    val build = layout.buildDirectory.get().asFile.toPath().toAbsolutePath()
    val taskName = name
    val isLink = { path: Path ->
        val attributes = Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        attributes.isSymbolicLink || attributes.isOther
    }
    // 取得並確認 build/test-tmp；create 為 false 且不存在時為 null。
    val parentOf = { create: Boolean ->
        var result: Path? = null
        // 已存在時不呼叫 createDirectories：build 資料夾本身是符號連結時它會失敗。
        if (create && !Files.exists(build)) Files.createDirectories(build)
        if (Files.exists(build)) {
            val parent = build.resolve("test-tmp")
            if (!Files.exists(parent, LinkOption.NOFOLLOW_LINKS) && create) Files.createDirectory(parent)
            if (Files.exists(parent, LinkOption.NOFOLLOW_LINKS)) {
                val expected = build.toRealPath().resolve("test-tmp")
                if (isLink(parent) || !Files.isDirectory(parent, LinkOption.NOFOLLOW_LINKS) || parent.toRealPath() != expected) {
                    throw GradleException("$parent must be a plain directory at $expected")
                }
                result = parent
            }
        }
        result
    }
    val deleteTree = { root: Path ->
        if (Files.exists(root, LinkOption.NOFOLLOW_LINKS)) {
            if (isLink(root)) {
                Files.delete(root)
            } else {
                val realRoot = root.toRealPath()
                Files.walkFileTree(
                    root,
                    object : SimpleFileVisitor<Path>() {
                        override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
                            if (isLink(dir) || !dir.toRealPath().startsWith(realRoot)) {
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
                    },
                )
            }
        }
    }
    jvmArgumentProviders += CommandLineArgumentProvider { listOf("-Djava.io.tmpdir=${build.resolve("test-tmp").resolve(taskName)}") }
    doFirst {
        try {
            val directory = parentOf(true)!!.resolve(taskName)
            deleteTree(directory)
            Files.createDirectory(directory)
        } catch (e: IOException) {
            throw GradleException("Could not prepare the test temporary directory for $taskName in $build", e)
        }
    }
    doLast {
        try {
            parentOf(false)?.let { deleteTree(it.resolve(taskName)) }
        } catch (e: IOException) {
            throw GradleException("Could not delete the test temporary directory for $taskName in $build", e)
        }
    }
}
