/**
 * 取出教學頁面中標示了路徑的檔案，讓教學的程式碼與讀者照著做時完全相同。
 *
 * 路徑寫在程式碼區塊的上一段，例如 ``File: `src/main/kotlin/Example.kt` ``。後面的頁面可以換掉前面頁面的檔案，所以每一頁各有一個以
 * 頁面命名的資料夾，內容是讀者做完那一頁時專案中的全部檔案。
 */
abstract class ExtractTutorialFiles : DefaultTask() {
    /** 依閱讀順序排列的教學頁面。 */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val pages: ListProperty<File>

    /** 頁面的順序。順序不同時，被換掉的檔案也不同。 */
    @get:Input
    val pageOrder: Provider<List<String>> = pages.map { files -> files.map { it.name } }

    /** 放置每一頁的資料夾的位置。 */
    @get:OutputDirectory
    abstract val files: DirectoryProperty

    /** 清空資料夾後依序寫入每一頁的檔案。 */
    @TaskAction
    fun extract() {
        val root = files.get().asFile
        root.deleteRecursively()
        val project = linkedMapOf<String, String>()
        pages.get().forEach { page ->
            val text = page.readText().replace("\r\n", "\n")
            val blocks = Regex("^File: `([^`]+)`\n\n```\\w+\n(.*?)^```$", setOf(RegexOption.MULTILINE, RegexOption.DOT_MATCHES_ALL)).findAll(text).toList()
            val expected = text.lines().count { it.startsWith("File: ") }
            check(blocks.isNotEmpty() && blocks.size == expected) { "${page.name} has $expected file paths, but ${blocks.size} of them are followed by a code block" }
            blocks.associateTo(project) { it.groupValues[1] to it.groupValues[2] }
            project.forEach { (path, content) ->
                root.resolve(page.nameWithoutExtension).resolve(path).apply { parentFile.mkdirs() }.writeText(content)
            }
        }
    }
}

// 使用這個檔案的專案先在 extra 的 tutorialPages 列出頁面，再編譯 build/tutorial 中的檔案。
tasks.register<ExtractTutorialFiles>("extractTutorialFiles") {
    pages.set((project.extra["tutorialPages"] as List<*>).map { it as File })
    files.set(layout.buildDirectory.dir("tutorial"))
}
