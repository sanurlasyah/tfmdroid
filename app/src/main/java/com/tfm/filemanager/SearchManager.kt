
package com.tfm.filemanager

import org.json.JSONArray
import org.json.JSONObject
import java.util.ArrayDeque

class SearchManager(
    private val fileManager: FileManager
) {

    companion object {
        private const val DEFAULT_MAX_RESULTS = 200
        private const val MAX_DEPTH = 64
        private const val TRASH_FOLDER = ".TFM_Trash"
    }

    /**
     * Mencari nama file dan folder secara rekursif.
     *
     * query:
     * Kata atau bagian nama yang dicari.
     *
     * startPath:
     * Direktori awal pencarian, relatif terhadap root TFM.
     *
     * maxResults:
     * Batas jumlah hasil pencarian.
     */
    fun search(
        query: String,
        startPath: String = "",
        maxResults: Int = DEFAULT_MAX_RESULTS
    ): JSONObject {

        require(query.isNotBlank()) {
            "Kata pencarian tidak boleh kosong"
        }

        require(maxResults in 1..1000) {
            "Batas hasil pencarian harus antara 1 sampai 1000"
        }

        val normalizedQuery = query.trim().lowercase()
        val normalizedStartPath = normalizeStartPath(startPath)

        val results = JSONArray()

        val queue = ArrayDeque<DirectoryEntry>()

        queue.add(
            DirectoryEntry(
                path = normalizedStartPath,
                depth = 0
            )
        )

        var scannedItems = 0
        var skippedDirectories = 0
        var truncated = false

        while (queue.isNotEmpty()) {

            if (results.length() >= maxResults) {
                truncated = true
                break
            }

            val current = queue.removeFirst()

            val entries = try {
                fileManager.list(current.path)
            } catch (_: Exception) {
                skippedDirectories++
                continue
            }

            for (index in 0 until entries.length()) {

                if (results.length() >= maxResults) {
                    truncated = true
                    break
                }

                val item = entries.optJSONObject(index)
                    ?: continue

                val name = item.optString("name", "")

                if (name.isBlank()) {
                    continue
                }

                if (name == TRASH_FOLDER) {
                    continue
                }

                scannedItems++

                val isDirectory =
                    item.optBoolean("isDirectory", false)

                val relativePath = if (current.path.isBlank()) {
                    name
                } else {
                    "${current.path}/$name"
                }

                if (name.lowercase().contains(normalizedQuery)) {

                    results.put(
                        JSONObject().apply {
                            put("name", name)
                            put("path", relativePath)
                            put("isDirectory", isDirectory)
                            put(
                                "isFile",
                                item.optBoolean("isFile", false)
                            )
                            put("size", item.optLong("size", 0L))
                            put(
                                "lastModified",
                                item.optLong("lastModified", 0L)
                            )
                            put(
                                "mimeType",
                                item.optString("mimeType", "")
                            )
                            put(
                                "canRead",
                                item.optBoolean("canRead", false)
                            )
                            put(
                                "canWrite",
                                item.optBoolean("canWrite", false)
                            )
                        }
                    )
                }

                if (
                    isDirectory &&
                    current.depth < MAX_DEPTH
                ) {
                    queue.add(
                        DirectoryEntry(
                            path = relativePath,
                            depth = current.depth + 1
                        )
                    )
                }
            }

            if (truncated) {
                break
            }
        }

        return JSONObject().apply {
            put("success", true)
            put("status", "SUCCESS")
            put("query", query.trim())
            put("startPath", normalizedStartPath)
            put("totalResults", results.length())
            put("scannedItems", scannedItems)
            put("skippedDirectories", skippedDirectories)
            put("truncated", truncated)
            put("maxDepth", MAX_DEPTH)
            put("results", results)
        }
    }

    /**
     * Membersihkan path awal agar tetap berada
     * di dalam root direktori TFM.
     */
    private fun normalizeStartPath(path: String): String {

        val normalized = path
            .replace('\\', '/')
            .trim()
            .trim('/')

        if (normalized.isBlank()) {
            return ""
        }

        val segments = normalized.split('/')

        require(
            segments.none {
                it.isBlank() ||
                it == "." ||
                it == ".."
            }
        ) {
            "Path pencarian tidak valid"
        }

        return segments.joinToString("/")
    }

    private data class DirectoryEntry(
        val path: String,
        val depth: Int
    )
}
