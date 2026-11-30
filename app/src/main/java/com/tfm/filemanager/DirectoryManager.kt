
package com.tfm.filemanager

import org.json.JSONArray
import org.json.JSONObject

class DirectoryManager(
    private val fileManager: FileManager
) {

    private val directoryStack = mutableListOf<String>()

    /**
     * Menghasilkan path direktori aktif.
     */
    fun pwd(): String {
        return if (directoryStack.isEmpty()) {
            "/"
        } else {
            "/" + directoryStack.joinToString("/")
        }
    }

    /**
     * Mengubah path menjadi format relatif terhadap root SAF.
     */
    private fun relativePath(): String {
        return directoryStack.joinToString("/")
    }

    /**
     * Memeriksa apakah lokasi merupakan direktori.
     */
    private fun isDirectory(path: String): Boolean {
        return try {
            fileManager.getInfo(path)
                .optBoolean("isDirectory", false)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Berpindah direktori.
     *
     * Contoh:
     * cd Documents
     * cd Documents/Project
     * cd ..
     * cd /
     */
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
                            segment.contains("\\") ||
                            segment.contains("\u0000")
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

    /**
     * Mengambil daftar isi direktori aktif.
     */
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

    /**
     * Mengambil informasi direktori aktif.
     */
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

    /**
     * Mengembalikan posisi ke direktori utama.
     */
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

    /**
     * Membuat format hasil operasi.
     */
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
