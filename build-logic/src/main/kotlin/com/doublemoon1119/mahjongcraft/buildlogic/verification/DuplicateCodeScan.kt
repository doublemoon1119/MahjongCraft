package com.doublemoon1119.mahjongcraft.buildlogic.verification

import net.sourceforge.pmd.cpd.CPDConfiguration
import net.sourceforge.pmd.cpd.CpdAnalysis
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.workers.WorkAction
import org.gradle.workers.WorkParameters
import java.io.File

/**
 * 以 PMD 的 CPD 找出 Kotlin 原始碼中重複的片段，寫成 [DuplicateCodeGroup.writeAll] 的格式。
 *
 * - 在只載入 PMD 的獨立 classloader 執行，PMD 的依賴不會與其他 Gradle 外掛衝突。
 * - 比對時忽略識別字與字面值，名稱或數值不同、結構相同的片段也算重複。
 */
abstract class DuplicateCodeScan : WorkAction<DuplicateCodeScan.Parameters> {
    /** 掃描的輸入與輸出。 */
    interface Parameters : WorkParameters {
        /** 要掃描的原始碼目錄。 */
        val sourceDirectories: ConfigurableFileCollection

        /** repository 根目錄，結果中的路徑相對於它。 */
        val rootDirectory: DirectoryProperty

        /** 至少要有多少個相同的 token 才算重複。 */
        val minimumTokens: Property<Int>

        /** 結果檔。 */
        val output: RegularFileProperty
    }

    override fun execute() {
        val root = parameters.rootDirectory.get().asFile
        val configuration = CPDConfiguration().apply {
            minimumTileSize = parameters.minimumTokens.get()
            setOnlyRecognizeLanguage(languageRegistry.getLanguageById(KOTLIN_LANGUAGE_ID))
            isIgnoreIdentifiers = true
            isIgnoreLiterals = true
            inputPathList = parameters.sourceDirectories.files.filter(File::isDirectory).sorted().map(File::toPath)
        }
        var groups = emptyList<DuplicateCodeGroup>()
        CpdAnalysis.create(configuration).use { analysis ->
            analysis.performAnalysis { report ->
                groups = report.matches.map { match ->
                    DuplicateCodeGroup(
                        tokens = match.tokenCount,
                        lines = match.lineCount,
                        places = match.markSet.map { mark ->
                            val location = mark.location
                            DuplicateCodePlace(
                                path = File(location.fileId.absolutePath).relativeTo(root).invariantSeparatorsPath,
                                startLine = location.startLine,
                                endLine = location.endLine,
                            )
                        }.sorted(),
                    )
                }
            }
        }
        DuplicateCodeGroup.writeAll(groups, parameters.output.get().asFile)
    }

    private companion object {
        /** PMD 登記 Kotlin 的語言識別碼。 */
        const val KOTLIN_LANGUAGE_ID = "kotlin"
    }
}
