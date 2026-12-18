package com.shici.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

data class ImportedWord(
    val spelling: String,
    val phonetic: String = "",
    val meaning: String = "",
    val example: String = "",
    val exampleCn: String = "",
)

data class ImportedBook(
    val name: String,
    val desc: String,
    val words: List<ImportedWord>,
)

class ImportException(message: String) : Exception(message)

/**
 * 本地词库导入解析器（不联网）。
 *
 * 支持两种文件：
 *  1. CSV / TSV：带表头（单词,音标,释义,例句,例句翻译），逗号或制表符分隔；
 *     没有表头时按「单词,释义」或「单词,音标,释义,例句,例句翻译」解析。
 *  2. JSON：`[{"w":"abandon","p":"...","m":"...","e":"...","c":"..."}]`
 *     或 `{"name":"我的词书","words":[...]}`。
 *
 * 编码：优先 UTF-8（自动去 BOM），失败时回退 GBK（Excel 另存的 CSV 常见）。
 */
object WordImporter {

    private const val MAX_BYTES = 5 * 1024 * 1024
    private const val MAX_WORDS = 20000

    private val WORD_KEYS = setOf("word", "w", "单词", "词汇", "拼写", "英文")
    private val PHONETIC_KEYS = setOf("phonetic", "ph", "p", "音标", "发音")
    private val MEANING_KEYS = setOf("meaning", "m", "释义", "中文", "含义", "翻译", "词义")
    private val EXAMPLE_KEYS = setOf("example", "e", "例句")
    private val EXAMPLE_CN_KEYS = setOf("example_cn", "examplecn", "c", "例句翻译", "例句中文", "例句释义")

    /** 把文件字节解码成文本 */
    fun decode(bytes: ByteArray): String {
        if (bytes.size > MAX_BYTES) {
            throw ImportException("文件太大了（超过 5 MB），请拆分后再导入")
        }
        var start = 0
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) {
            start = 3
        }
        val buf = ByteBuffer.wrap(bytes, start, bytes.size - start)
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(buf)
                .toString()
        } catch (_: Exception) {
            buf.rewind()
            runCatching {
                Charset.forName("GBK").newDecoder().decode(buf).toString()
            }.getOrElse {
                String(bytes, start, bytes.size - start, Charsets.UTF_8)
            }
        }
    }

    fun parse(fileName: String, content: String): ImportedBook {
        val text = content.trim()
        if (text.isEmpty()) throw ImportException("文件是空的")
        val baseName = fileName.substringBeforeLast('.').trim().ifBlank { "导入词库" }
        return if (text.startsWith("[") || text.startsWith("{")) {
            parseJson(baseName, text)
        } else {
            parseCsv(baseName, text)
        }
    }

    /* ---------------- CSV ---------------- */

    private fun parseCsv(baseName: String, text: String): ImportedBook {
        val delimiter = if (text.lineSequence().first().count { it == '\t' } > text.lineSequence().first().count { it == ',' }) '\t' else ','
        val rows = splitCsv(text, delimiter)
        if (rows.isEmpty()) throw ImportException("没有解析到任何单词，请检查文件格式")

        val first = rows.first().map { it.trim().lowercase() }
        val hasHeader = first.any { it in WORD_KEYS || it in MEANING_KEYS }

        var wordIdx = 0
        var phIdx = 1
        var meaningIdx = 2
        var exampleIdx = 3
        var exampleCnIdx = 4

        val dataRows: List<List<String>>
        if (hasHeader) {
            wordIdx = first.indexOfFirst { it in WORD_KEYS }
            phIdx = first.indexOfFirst { it in PHONETIC_KEYS }
            meaningIdx = first.indexOfFirst { it in MEANING_KEYS }
            exampleIdx = first.indexOfFirst { it in EXAMPLE_KEYS }
            exampleCnIdx = first.indexOfFirst { it in EXAMPLE_CN_KEYS }
            if (wordIdx < 0) throw ImportException("表头里找不到「单词」列（可用 word / 单词）")
            dataRows = rows.drop(1)
        } else {
            // 无表头：两列按「单词,释义」，三列及以上按「单词,音标,释义,例句,例句翻译」
            val cols = rows.first().size
            if (cols == 2) {
                wordIdx = 0; meaningIdx = 1; phIdx = -1; exampleIdx = -1; exampleCnIdx = -1
            }
            dataRows = rows
        }

        val words = parseRows(dataRows, wordIdx, phIdx, meaningIdx, exampleIdx, exampleCnIdx)
        return ImportedBook(name = baseName, desc = "本地导入 · ${words.size} 词", words = words)
    }

    private fun parseRows(
        rows: List<List<String>>,
        wordIdx: Int,
        phIdx: Int,
        meaningIdx: Int,
        exampleIdx: Int,
        exampleCnIdx: Int,
    ): List<ImportedWord> {
        val words = ArrayList<ImportedWord>()
        for (row in rows) {
            val spelling = row.getOrNull(wordIdx)?.trim().orEmpty()
            if (spelling.isEmpty()) continue
            if (words.size >= MAX_WORDS) throw ImportException("一次最多导入 $MAX_WORDS 个词，请拆分文件")
            words += ImportedWord(
                spelling = spelling,
                phonetic = row.getOrNull(phIdx)?.trim().orEmpty(),
                meaning = row.getOrNull(meaningIdx)?.trim().orEmpty().ifEmpty { "—" },
                example = row.getOrNull(exampleIdx)?.trim().orEmpty(),
                exampleCn = row.getOrNull(exampleCnIdx)?.trim().orEmpty(),
            )
        }
        if (words.isEmpty()) throw ImportException("没有解析到任何单词，请检查文件格式")
        return words
    }

    private fun splitCsv(text: String, delimiter: Char): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                inQuotes -> {
                    if (c == '"') {
                        if (i + 1 < text.length && text[i + 1] == '"') {
                            field.append('"')
                            i++
                        } else {
                            inQuotes = false
                        }
                    } else {
                        field.append(c)
                    }
                }
                c == '"' -> inQuotes = true
                c == delimiter -> {
                    row.add(field.toString())
                    field.clear()
                }
                c == '\n' -> {
                    row.add(field.toString())
                    field.clear()
                    rows.add(row)
                    row = ArrayList()
                }
                c == '\r' -> Unit
                else -> field.append(c)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString())
            rows.add(row)
        }
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }

    /* ---------------- JSON ---------------- */

    private fun parseJson(baseName: String, text: String): ImportedBook {
        try {
            val trimmed = text.trim()
            if (trimmed.startsWith("[")) {
                val arr = JSONArray(trimmed)
                if (arr.length() == 0) throw ImportException("JSON 数组是空的")
                val first = arr.optJSONObject(0)
                if (first != null && first.has("words")) {
                    // 词书数组：[{name, desc, words:[...]}]
                    val words = ArrayList<ImportedWord>()
                    var name = ""
                    var desc = ""
                    for (i in 0 until arr.length()) {
                        val b = arr.optJSONObject(i) ?: continue
                        if (name.isEmpty()) name = b.optString("name")
                        if (desc.isEmpty()) desc = b.optString("desc")
                        collectWords(b.optJSONArray("words"), words)
                    }
                    return finish(name.ifBlank { baseName }, desc, words)
                }
                val words = ArrayList<ImportedWord>()
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { toWord(it) }?.let { words += it }
                }
                return ImportedBook(
                    name = baseName,
                    desc = "本地导入 · ${words.size} 词",
                    words = validate(words),
                )
            }
            val obj = JSONObject(trimmed)
            val name = obj.optString("name").ifBlank { baseName }
            val desc = obj.optString("desc").ifBlank { "本地导入" }
            val words = ArrayList<ImportedWord>()
            collectWords(obj.optJSONArray("words"), words)
            return finish(name, desc, words)
        } catch (e: ImportException) {
            throw e
        } catch (e: Exception) {
            throw ImportException("JSON 解析失败：${e.message ?: "格式有误"}")
        }
    }

    private fun collectWords(arr: JSONArray?, out: MutableList<ImportedWord>) {
        if (arr == null) return
        for (i in 0 until arr.length()) {
            arr.optJSONObject(i)?.let { toWord(it) }?.let { out += it }
        }
    }

    private fun toWord(o: JSONObject): ImportedWord? {
        val spelling = pick(o, WORD_KEYS).trim()
        if (spelling.isEmpty()) return null
        return ImportedWord(
            spelling = spelling,
            phonetic = pick(o, PHONETIC_KEYS).trim(),
            meaning = pick(o, MEANING_KEYS).trim().ifEmpty { "—" },
            example = pick(o, EXAMPLE_KEYS).trim(),
            exampleCn = pick(o, EXAMPLE_CN_KEYS).trim(),
        )
    }

    private fun pick(o: JSONObject, keys: Set<String>): String {
        val it = o.keys()
        while (it.hasNext()) {
            val k = it.next()
            if (k.lowercase() in keys) {
                val v = o.optString(k)
                if (v.isNotEmpty()) return v
            }
        }
        return ""
    }

    private fun finish(name: String, desc: String, words: List<ImportedWord>): ImportedBook {
        val list = validate(words)
        return ImportedBook(name = name, desc = desc.ifBlank { "本地导入 · ${list.size} 词" }, words = list)
    }

    private fun validate(words: List<ImportedWord>): List<ImportedWord> {
        if (words.isEmpty()) throw ImportException("没有解析到任何单词，请检查文件格式")
        if (words.size > MAX_WORDS) throw ImportException("一次最多导入 $MAX_WORDS 个词，请拆分文件")
        return words
    }
}
