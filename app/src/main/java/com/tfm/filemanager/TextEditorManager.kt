
package com.tfm.filemanager

import org.json.JSONObject

class TextEditorManager(
    private val fileManager: FileManager
) {

    companion object {
        private const val MAX_FILE_SIZE = 1024L * 1024L

        private val SUPPORTED_EXTENSIONS = setOf(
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

    fun open(path: String): JSONObject {
        require(path.isNotBlank()) {
            "Path file tidak boleh kosong"
        }

        val info = fileManager.getInfo(path)

        require(info.optBoolean("isFile", false)) {
            "Lokasi bukan file"
        }

        require(info.optBoolean("canRead", false)) {
            "File tidak dapat dibaca"
        }

        val size = info.optLong("size", 0L)

        require(size <= MAX_FILE_SIZE) {
            "Ukuran file melebihi batas editor 1 MB"
        }

        require(isSupportedTextFile(path, info.optString("mimeType", ""))) {
            "Format file tidak didukung oleh text editor"
        }

        val content = fileManager.readText(path)

        return JSONObject().apply {
            put("success", true)
            put("status", "SUCCESS")
            put("operation", "OPEN")
            put("name", info.optString("name", ""))
            put("path", path)
            put("size", size)
            put("content", content)
            put("editable", info.optBoolean("canWrite", false))
            put("message", "File berhasil dibuka")
        }
    }

    fun save(
        path: String,
        content: String
    ): JSONObject {
        require(path.isNotBlank()) {
            "Path file tidak boleh kosong"
        }

        require(content.toByteArray(Charsets.UTF_8).size <= MAX_FILE_SIZE) {
            "Isi file melebihi batas editor 1 MB"
        }

        val info = fileManager.getInfo(path)

        require(info.optBoolean("isFile", false)) {
            "Lokasi bukan file"
        }

        require(info.optBoolean("canWrite", false)) {
            "File tidak dapat ditulis"
        }

        require(isSupportedTextFile(path, info.optString("mimeType", ""))) {
            "Format file tidak didukung oleh text editor"
        }

        fileManager.writeText(path, content)

        val updatedInfo = fileManager.getInfo(path)

        return JSONObject().apply {
            put("success", true)
            put("status", "SUCCESS")
            put("operation", "SAVE")
            put("name", updatedInfo.optString("name", ""))
            put("path", path)
            put("size", updatedInfo.optLong("size", 0L))
            put("message", "File berhasil disimpan")
        }
    }

    private fun isSupportedTextFile(
        path: String,
        mimeType: String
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

        return extension in SUPPORTED_EXTENSIONS
    }
}
