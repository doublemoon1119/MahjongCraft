package com.doublemoon1119.mahjongcraft.buildlogic.verification

import java.io.File

/**
 * 一組彼此重複的片段。
 *
 * @property tokens 重複的 token 數。
 * @property lines 每一處的行數。
 * @property places 出現的位置，依路徑與行號排序。
 */
internal data class DuplicateCodeGroup(val tokens: Int, val lines: Int, val places: List<DuplicateCodePlace>) {
    /** 以 token 數、行數與每一處的位置表示，供報告與錯誤訊息使用。 */
    override fun toString(): String = buildString {
        append("$tokens tokens, $lines lines:")
        places.forEach { append("\n  ").append(it) }
    }

    companion object {
        /** 欄位分隔字元。路徑放在每一行的最後，讀回時只拆出前面的欄位。 */
        private const val SEPARATOR = '\t'

        /**
         * 寫出掃描結果，供 [readAll] 讀回。
         *
         * - 每一組先寫一行 token 數、行數與處數，接著每一處一行：第一行、最後一行與路徑。
         *
         * @param groups 重複片段。
         * @param file 結果檔。
         */
        fun writeAll(groups: List<DuplicateCodeGroup>, file: File) {
            file.parentFile.mkdirs()
            file.writeText(
                buildString {
                    groups.forEach { group ->
                        append(group.tokens).append(SEPARATOR).append(group.lines).append(SEPARATOR).append(group.places.size).append('\n')
                        group.places.forEach { place ->
                            append(place.startLine).append(SEPARATOR).append(place.endLine).append(SEPARATOR).append(place.path).append('\n')
                        }
                    }
                },
            )
        }

        /**
         * 讀回 [writeAll] 寫出的掃描結果。
         *
         * @param file 結果檔。
         * @return 重複片段。
         * @throws IllegalArgumentException 內容不是 [writeAll] 的格式。
         */
        fun readAll(file: File): List<DuplicateCodeGroup> {
            val lines = file.readLines()
            val groups = mutableListOf<DuplicateCodeGroup>()
            var index = 0
            while (index < lines.size) {
                val header = lines[index++].split(SEPARATOR)
                require(header.size == HEADER_FIELDS) { "Malformed duplicate group header at line $index of $file" }
                val count = header[2].toInt()
                require(index + count <= lines.size) { "Duplicate group at line $index of $file lists more places than the file holds" }
                val places = lines.subList(index, index + count).map { line ->
                    val fields = line.split(SEPARATOR, limit = PLACE_FIELDS)
                    require(fields.size == PLACE_FIELDS) { "Malformed duplicate place in $file: $line" }
                    DuplicateCodePlace(path = fields[2], startLine = fields[0].toInt(), endLine = fields[1].toInt())
                }
                index += count
                groups += DuplicateCodeGroup(tokens = header[0].toInt(), lines = header[1].toInt(), places = places)
            }
            return groups
        }

        /** 每一組第一行的欄位數。 */
        private const val HEADER_FIELDS = 3

        /** 每一處的欄位數。 */
        private const val PLACE_FIELDS = 3
    }
}
