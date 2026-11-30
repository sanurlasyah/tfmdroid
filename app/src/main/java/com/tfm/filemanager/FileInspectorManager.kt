
package com.tfm.filemanager

import org.json.JSONObject

class FileInspectorManager(
    private val fileManager: FileManager
) {

    companion object {
        private const val MAX_PREVIEW_CHARACTERS = 8192
    }

    fun inspect(path: String): JSONObject {
        require(path.isNotBlank()) {
            "Path file tidak boleh kosong"
        }

        val info = fileManager.getInfo(path)

        val isDirectory = info.optBoolean("isDirectory", false)
        val isFile = info.optBoolean("isFile", false)
        val mimeType = info.optString("mimeType", "")

        val result = JSONObject().apply {
            put("success", true)
            put("status", "SUCCESS")
            put("name", info.optString("name", ""))
            put("path", path)
            put("uri", info.optString("uri", ""))
            put("isDirectory", isDirectory)
            put("isFile", isFile)
            put("size", info.optLong("size", 0L))
            put("lastModified", info.optLong("lastModified", 0L))
            put("mimeType", mimeType)
            put("canRead", info.optBoolean("canRead", false))
            put("canWrite", info.optBoolean("canWrite", false))
            put("previewAvailable", false)
            put("preview", "")
            put("previewTruncated", false)
        }

        if (!isFile) {
            return result
        }

        if (!info.optBoolean("canRead", false)) {
            result.put("previewMessage", "File tidak memiliki izin baca")
            return result
        }

        if (!isPreviewableText(mimeType, path)) {
            result.put(
                "previewMessage",
                "Pratinjau hanya tersedia untuk file teks yang dikenali"
            )
            return result
        }

        val content = fileManager.readText(path)

        val truncated = content.length > MAX_PREVIEW_CHARACTERS

        val preview = if (truncated) {
            content.substring(0, MAX_PREVIEW_CHARACTERS)
        } else {
            content
        }

        result.put("previewAvailable", true)
        result.put("preview", preview)
        result.put("previewTruncated", truncated)

        if (truncated) {
            result.put(
                "previewMessage",
                "Pratinjau dibatasi hingga $MAX_PREVIEW_CHARACTERS karakter"
            )
        } else {
            result.put("previewMessage", "Pratinjau berhasil dibaca")
        }

        return result
    }

    private fun isPreviewableText(
        mimeType: String,
        path: String
    ): Boolean {
        val normalizedMime = mimeType.lowercase()

        if (
            normalizedMime.startsWith("text/") ||
            normalizedMime == "application/json" ||
            normalizedMime == "application/xml" ||
            normalizedMime == "application/javascript" ||
            normalizedMime == "application/x-yaml"
        ) {
            return true
        }

        val fileName = path.substringAfterLast('/')
        val extension = fileName.substringAfterLast(
            '.',
            ""
        ).lowercase()

        return extension in setOf(
            "txt",
            "md",
            "log",
            "json",
            "xml",
            "html",
            "htm",
            "css",
            "js",
            "kt",
            "java",
            "py",
            "sh",
            "yaml",
            "yml",
            "csv",
            "gradle",
            "properties",
            "ini",
            "conf",
            "toml"
        )
    }
}
