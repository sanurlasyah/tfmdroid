
package com.tfm.filemanager

import org.json.JSONArray
import org.json.JSONObject

class DirectoryManager(
    private val fileManager: FileManager
) {

    private val directoryStack = mutableListOf<String>()

    fun pwd(): String {
        return if (directoryStack.isEmpty()) {
            "/"
        } else {
            "/" + directoryStack.joinToString("/")
        }
    }

    private fun relativePath(): String {
        return directoryStack.joinToString("/")
    }

    private fun isDirectory(path: String): Boolean {
        return try {
            fileManager.getInfo(path)
                .optBoolean("isDirectory", false)
        } catch (_: Exception) {
            false
        }
    }

    private fun resolveCurrentPath(path: String): String {
        val target = path.trim()

        require(target.isNotEmpty()) {
            "Path tidak boleh kosong"
        }

        val segments = if (target.startsWith("/")) {
            mutableListOf()
        } else {
            directoryStack.toMutableList()
        }

        val incoming = target
            .replace('\\', '/')
            .split('/')
            .filter { it.isNotEmpty() }

        for (segment in incoming) {
            when (segment) {
                "." -> Unit

                ".." -> {
                    require(segments.isNotEmpty()) {
                        "Tidak dapat keluar dari direktori utama TFM"
                    }

                    segments.removeAt(segments.lastIndex)
                }

                else -> {
                    require(
                        !segment.contains('\u0000')
                    ) {
                        "Path tidak valid"
                    }

                    segments.add(segment)
                }
            }
        }

        return segments.joinToString("/")
    }

    @Synchronized
    fun changeDirectory(target: String): JSONObject {
        val destination = target.trim()

        if (destination.isEmpty()) {
            return result(
                false,
                "INVALID",
                "Nama direktori tidak boleh kosong"
            )
        }

        val newStack = if (
            destination == "/" ||
            destination == "~"
        ) {
            mutableListOf()
        } else {
            val parts = if (destination.startsWith("/")) {
                mutableListOf()
            } else {
                directoryStack.toMutableList()
            }

            val segments = destination
                .replace('\\', '/')
                .split('/')
                .filter { it.isNotEmpty() }

            for (segment in segments) {
                when (segment) {
                    "." -> Unit

                    ".." -> {
                        if (parts.isEmpty()) {
                            return result(
                                false,
                                "DENIED",
                                "Tidak dapat keluar dari direktori utama TFM"
                            )
                        }

                        parts.removeAt(parts.lastIndex)
                    }

                    else -> {
                        if (
                            segment.contains('\u0000') ||
                            segment.contains("\\")
                        ) {
                            return result(
                                false,
                                "INVALID",
                                "Nama direktori tidak valid"
                            )
                        }

                        parts.add(segment)
                    }
                }
            }

            parts
        }

        val candidate = newStack.joinToString("/")

        if (!isDirectory(candidate)) {
            return result(
                false,
                "NOT_DIRECTORY",
                "Direktori tidak ditemukan atau bukan folder: $destination"
            )
        }

        directoryStack.clear()
        directoryStack.addAll(newStack)

        return result(
            true,
            "SUCCESS",
            "Direktori berhasil diubah"
        ).apply {
            put("path", pwd())
        }
    }

    @Synchronized
    fun listCurrent(): JSONObject {
        return try {
            val entries = fileManager.list(relativePath())

            JSONObject().apply {
                put("success", true)
                put("status", "SUCCESS")
                put("path", pwd())
                put("count", entries.length())
                put("entries", entries)
            }
        } catch (error: Exception) {
            result(
                false,
                "FAILED",
                error.message ?: "Gagal membaca direktori"
            )
        }
    }

    @Synchronized
    fun createDirectory(path: String): JSONObject {
        return try {
            val target = resolveCurrentPath(path)

            require(target.isNotEmpty()) {
                "Direktori utama tidak dapat dibuat ulang"
            }

            val success = fileManager.mkdir(target)

            if (!success) {
                throw IllegalStateException(
                    "Penyedia penyimpanan gagal membuat folder"
                )
            }

            result(
                true,
                "SUCCESS",
                "Folder berhasil dibuat: ${target.substringAfterLast('/')}"
            ).apply {
                put("path", "/$target")
            }

        } catch (error: Exception) {
            result(
                false,
                "FAILED",
                error.message ?: "Gagal membuat folder"
            )
        }
    }

    @Synchronized
    fun createEmptyFile(path: String): JSONObject {
        return try {
            val target = resolveCurrentPath(path)

            require(target.isNotEmpty()) {
                "Nama file tidak boleh kosong"
            }

            val success = fileManager.createFile(target)

            if (!success) {
                throw IllegalStateException(
                    "Penyedia penyimpanan gagal membuat file"
                )
            }

            result(
                true,
                "SUCCESS",
                "File berhasil dibuat: ${target.substringAfterLast('/')}"
            ).apply {
                put("path", "/$target")
            }

        } catch (error: Exception) {
            result(
                false,
                "FAILED",
                error.message ?: "Gagal membuat file"
            )
        }
    }

    @Synchronized
    fun getCurrentDirectoryInfo(): JSONObject {
        return try {
            val info = fileManager.getInfo(relativePath())

            JSONObject().apply {
                put("success", true)
                put("path", pwd())
                put("directory", info)
            }
        } catch (error: Exception) {
            result(
                false,
                "FAILED",
                error.message ?: "Gagal membaca informasi direktori"
            )
        }
    }

    @Synchronized
    fun reset(): JSONObject {
        directoryStack.clear()

        return result(
            true,
            "SUCCESS",
            "Kembali ke direktori utama"
        ).apply {
            put("path", pwd())
        }
    }

    private fun result(
        success: Boolean,
        status: String,
        message: String
    ): JSONObject {
        return JSONObject().apply {
            put("success", success)
            put("status", status)
            put("message", message)
        }
    }
}
