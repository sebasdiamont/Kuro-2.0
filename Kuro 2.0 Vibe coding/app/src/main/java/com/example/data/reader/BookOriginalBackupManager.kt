package com.example.data.reader

import android.content.Context
import com.example.data.parser.EpubChapter
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class ReplacedChapterMeta(
    val chapterIndex: Int,
    val targetLang: String,
    val modelId: String,
    val replacedAtEpochMs: Long,
    val chapterTitle: String,
    val relativeZipPath: String?
)

/**
 * Manages recoverable original-chapter backups and persistent translated-chapter replacements
 * without changing the book's file format or losing the true original chapter on repeat translations.
 */
class BookOriginalBackupManager(
    private val backupRootDir: File
) {
    constructor(context: Context) : this(File(context.filesDir, "kuro_book_backups"))

    private fun sanitizeId(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(80).ifBlank { "book" }

    private fun bookDir(mangaId: String): File =
        File(backupRootDir, sanitizeId(mangaId)).apply { mkdirs() }

    private fun originalFile(mangaId: String, chapterIndex: Int): File =
        File(bookDir(mangaId), "orig_ch_$chapterIndex.xhtml")

    private fun replacementFile(mangaId: String, chapterIndex: Int): File =
        File(bookDir(mangaId), "rep_ch_$chapterIndex.xhtml")

    private fun replacementMetaFile(mangaId: String, chapterIndex: Int): File =
        File(bookDir(mangaId), "rep_ch_$chapterIndex.meta.json")

    /**
     * Preserves the very first original chapter snapshot before any replacement.
     * Subsequent translations of the same chapter NEVER overwrite the original backup.
     */
    fun saveOriginalBackupIfAbsent(mangaId: String, chapterIndex: Int, originalHtml: String): Boolean {
        val orig = originalFile(mangaId, chapterIndex)
        if (orig.exists() && orig.length() > 0L) return false
        writeTextAtomic(orig, originalHtml)
        return true
    }

    fun hasOriginalBackup(mangaId: String, chapterIndex: Int): Boolean {
        val f = originalFile(mangaId, chapterIndex)
        return f.exists() && f.length() > 0L
    }

    fun readOriginalBackup(mangaId: String, chapterIndex: Int): String? {
        val f = originalFile(mangaId, chapterIndex)
        return if (f.exists()) runCatching { f.readText() }.getOrNull() else null
    }

    fun saveChapterReplacement(
        mangaId: String,
        chapterIndex: Int,
        translatedHtml: String,
        targetLang: String,
        modelId: String,
        chapterTitle: String,
        relativeZipPath: String? = null
    ) {
        val rep = replacementFile(mangaId, chapterIndex)
        writeTextAtomic(rep, translatedHtml)
        val meta = JSONObject().apply {
            put("chapterIndex", chapterIndex)
            put("targetLang", targetLang)
            put("modelId", modelId)
            put("replacedAtEpochMs", System.currentTimeMillis())
            put("chapterTitle", chapterTitle)
            if (!relativeZipPath.isNullOrBlank()) put("relativeZipPath", relativeZipPath)
        }
        writeTextAtomic(replacementMetaFile(mangaId, chapterIndex), meta.toString())
    }

    fun hasChapterReplacement(mangaId: String, chapterIndex: Int): Boolean {
        val f = replacementFile(mangaId, chapterIndex)
        return f.exists() && f.length() > 0L
    }

    fun readChapterReplacement(mangaId: String, chapterIndex: Int): String? {
        val f = replacementFile(mangaId, chapterIndex)
        return if (f.exists()) runCatching { f.readText() }.getOrNull() else null
    }

    fun readReplacementMeta(mangaId: String, chapterIndex: Int): ReplacedChapterMeta? {
        val mf = replacementMetaFile(mangaId, chapterIndex)
        if (!mf.exists()) return null
        return runCatching {
            val obj = JSONObject(mf.readText())
            ReplacedChapterMeta(
                chapterIndex = obj.optInt("chapterIndex", chapterIndex),
                targetLang = obj.optString("targetLang", ""),
                modelId = obj.optString("modelId", ""),
                replacedAtEpochMs = obj.optLong("replacedAtEpochMs", 0L),
                chapterTitle = obj.optString("chapterTitle", ""),
                relativeZipPath = obj.optString("relativeZipPath", "").takeIf { it.isNotBlank() }
            )
        }.getOrNull()
    }

    fun getReplacedChapterIndices(mangaId: String): Set<Int> {
        val dir = File(backupRootDir, sanitizeId(mangaId))
        if (!dir.exists() || !dir.isDirectory) return emptySet()
        val out = HashSet<Int>()
        dir.listFiles().orEmpty().forEach { f ->
            val match = Regex("^rep_ch_(\\d+)\\.xhtml$").matchEntire(f.name)
            val idx = match?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (idx != null && f.length() > 0L) out += idx
        }
        return out
    }

    /**
     * Restores original chapter HTML and clears the saved replacement for [chapterIndex] only,
     * leaving every other chapter's backup & replacement intact.
     */
    fun restoreOriginalAndClearReplacement(mangaId: String, chapterIndex: Int): String? {
        val origHtml = readOriginalBackup(mangaId, chapterIndex) ?: return null
        runCatching { replacementFile(mangaId, chapterIndex).delete() }
        runCatching { replacementMetaFile(mangaId, chapterIndex).delete() }
        runCatching { originalFile(mangaId, chapterIndex).delete() }
        return origHtml
    }

    /**
     * Re-applies saved persistent chapter replacements over the extracted EPUB session directory
     * so closing/reopening any book format retains replaced chapters cleanly.
     */
    fun applySavedReplacementsToSession(mangaId: String, chapters: List<EpubChapter>) {
        val replaced = getReplacedChapterIndices(mangaId)
        if (replaced.isEmpty()) return
        chapters.forEachIndexed { zeroIdx, ch ->
            if (zeroIdx in replaced) {
                val repHtml = readChapterReplacement(mangaId, zeroIdx)
                if (!repHtml.isNullOrBlank()) {
                    runCatching {
                        writeTextAtomic(File(ch.filePath), repHtml)
                    }
                }
            }
        }
    }

    companion object {
        fun computeRelativeZipPath(extractDir: File, chapterFile: File): String? {
            return runCatching {
                val rel = chapterFile.canonicalFile.relativeTo(extractDir.canonicalFile).path
                rel.replace(File.separatorChar, '/')
            }.getOrNull()
        }

        /**
         * Atomically updates a single chapter HTML entry inside an internal .epub archive,
         * preserving mimetype (STORED uncompressed first entry), images, covers, CSS, and
         * all other chapters without altering format or re-encoding unrelated assets.
         */
        fun patchInternalEpubEntryAtomic(
            epubFile: File,
            targetRelativePath: String,
            newHtmlBytes: ByteArray
        ): Boolean {
            if (!epubFile.exists() || !epubFile.isFile || !epubFile.canWrite()) return false
            if (newHtmlBytes.isEmpty()) return false

            val normalizedTarget = targetRelativePath.trimStart('/').replace('\\', '/')
            val tempOut = File(epubFile.parentFile ?: return false, "${epubFile.name}.patch.tmp")
            var replacedEntry = false

            return runCatching {
                ZipFile(epubFile).use { zipIn ->
                    ZipOutputStream(FileOutputStream(tempOut)).use { zipOut ->
                        val entries = zipIn.entries().toList()
                        // Write mimetype first as uncompressed STORED entry per OCF spec
                        val mimeEntry = entries.firstOrNull { it.name == "mimetype" }
                        if (mimeEntry != null) {
                            val mimeBytes = zipIn.getInputStream(mimeEntry).use { it.readBytes() }
                            val crc = CRC32().apply { update(mimeBytes) }.value
                            val outMime = ZipEntry("mimetype").apply {
                                method = ZipEntry.STORED
                                size = mimeBytes.size.toLong()
                                compressedSize = mimeBytes.size.toLong()
                                this.crc = crc
                            }
                            zipOut.putNextEntry(outMime)
                            zipOut.write(mimeBytes)
                            zipOut.closeEntry()
                        }

                        for (entry in entries) {
                            if (entry.name == "mimetype") continue
                            val normName = entry.name.trimStart('/').replace('\\', '/')
                            if (entry.isDirectory) {
                                zipOut.putNextEntry(ZipEntry(entry.name))
                                zipOut.closeEntry()
                                continue
                            }
                            val isMatch = normName == normalizedTarget
                            val bytes = if (isMatch) {
                                replacedEntry = true
                                newHtmlBytes
                            } else {
                                zipIn.getInputStream(entry).use { it.readBytes() }
                            }
                            val outEntry = ZipEntry(entry.name)
                            zipOut.putNextEntry(outEntry)
                            zipOut.write(bytes)
                            zipOut.closeEntry()
                        }
                    }
                }
                if (!replacedEntry || !tempOut.exists() || tempOut.length() == 0L) {
                    tempOut.delete()
                    return@runCatching false
                }
                if (!epubFile.delete()) {
                    tempOut.delete()
                    return@runCatching false
                }
                val renamed = tempOut.renameTo(epubFile)
                if (!renamed) {
                    tempOut.copyTo(epubFile, overwrite = true)
                    tempOut.delete()
                }
                true
            }.getOrElse {
                runCatching { tempOut.delete() }
                false
            }
        }

        private fun writeTextAtomic(dest: File, content: String) {
            dest.parentFile?.mkdirs()
            val tmp = File(dest.parentFile, "${dest.name}.tmp")
            tmp.writeText(content)
            if (dest.exists()) dest.delete()
            if (!tmp.renameTo(dest)) {
                tmp.copyTo(dest, overwrite = true)
                tmp.delete()
            }
        }
    }
}
