
package com.tfm.filemanager

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter

class FileManager(
    private val context: Context,
    private val treeUri: Uri
) {

    private val root: DocumentFile
        get() = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IllegalStateException("Direktori utama tidak tersedia")

    private fun normalizePath(path: String): List<String> {
        val parts = path.replace('\\', '/')
            .split('/')
            .filter { it.isNotBlank() && it != "." }

        if (parts.any { it == ".." }) {
            throw SecurityException("Akses ke direktori di luar root ditolak")
        }

        return parts
    }

    private fun resolve(path: String): DocumentFile {
        var current = root

        for (part in normalizePath(path)) {
            if (!current.isDirectory) {
                throw IllegalStateException("Bukan direktori: $part")
            }

            current = current.findFile(part)
                ?: throw IllegalArgumentException("File tidak ditemukan: $part")
        }

        return current
    }

    private fun resolveParent(path: String): Pair<DocumentFile, String> {
        val parts = normalizePath(path)

        require(parts.isNotEmpty()) {
            "Nama file atau folder tidak boleh kosong"
        }

        val name = parts.last()
        val parentPath = parts.dropLast(1).joinToString("/")

        return Pair(resolve(parentPath), name)
    }

    private fun validateName(name: String) {
        require(name.isNotBlank()) {
            "Nama tidak boleh kosong"
        }

        require(
            name != "." &&
            name != ".." &&
            !name.contains("/") &&
            !name.contains("\\")
        ) {
            "Nama file tidak valid"
        }
    }

    fun list(path: String = ""): JSONArray {
        val directory = resolve(path)

        require(directory.isDirectory) {
            "Lokasi bukan direktori"
        }

        val result = JSONArray()

        directory.listFiles().forEach { file ->
            val item = JSONObject()

            item.put("name", file.name ?: "")
            item.put("isDirectory", file.isDirectory)
            item.put("isFile", file.isFile)
            item.put("size", file.length())
            item.put("lastModified", file.lastModified())
            item.put("mimeType", file.type ?: "")
            item.put("canRead", file.canRead())
            item.put("canWrite", file.canWrite())

            result.put(item)
        }

        return result
    }

    fun mkdir(path: String): Boolean {
        val (parent, name) = resolveParent(path)

        validateName(name)

        require(parent.isDirectory) {
            "Lokasi induk bukan direktori"
        }

        require(parent.findFile(name) == null) {
            "Nama file atau folder sudah digunakan"
        }

        return parent.createDirectory(name) != null
    }

    fun createFile(
        path: String,
        mimeType: String = "text/plain"
    ): Boolean {
        val (parent, name) = resolveParent(path)

        validateName(name)

        require(parent.isDirectory) {
            "Lokasi induk bukan direktori"
        }

        require(parent.findFile(name) == null) {
            "File sudah ada"
        }

        return parent.createFile(mimeType, name) != null
    }

    fun readText(path: String): String {
        val file = resolve(path)

        require(file.isFile) {
            "Lokasi bukan file"
        }

        require(file.canRead()) {
            "File tidak dapat dibaca"
        }

        val input = context.contentResolver.openInputStream(file.uri)
            ?: throw IllegalStateException("Gagal membuka file")

        return input.bufferedReader(Charsets.UTF_8).use {
            it.readText()
        }
    }

    fun writeText(path: String, content: String): Boolean {
        val file = resolve(path)

        require(file.isFile) {
            "Lokasi bukan file"
        }

        require(file.canWrite()) {
            "File tidak dapat ditulis"
        }

        val output = context.contentResolver.openOutputStream(
            file.uri,
            "wt"
        ) ?: throw IllegalStateException("Gagal membuka file untuk ditulis")

        OutputStreamWriter(output, Charsets.UTF_8).use {
            it.write(content)
            it.flush()
        }

        return true
    }

    fun rename(path: String, newName: String): Boolean {
        validateName(newName)

        val file = resolve(path)

        require(file.uri != root.uri) {
            "Direktori utama tidak dapat diganti namanya"
        }

        val (parent, _) = resolveParent(path)

        require(parent.findFile(newName) == null) {
            "Nama tujuan sudah digunakan"
        }

        return file.renameTo(newName)
    }

    fun delete(path: String): Boolean {
        val file = resolve(path)

        require(file.uri != root.uri) {
            "Direktori utama tidak dapat dihapus"
        }

        return file.delete()
    }

    fun exists(path: String): Boolean {
        return try {
            resolve(path)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getInfo(path: String): JSONObject {
        val file = resolve(path)

        return JSONObject().apply {
            put("name", file.name ?: "")
            put("uri", file.uri.toString())
            put("isDirectory", file.isDirectory)
            put("isFile", file.isFile)
            put("size", file.length())
            put("lastModified", file.lastModified())
            put("mimeType", file.type ?: "")
            put("canRead", file.canRead())
            put("canWrite", file.canWrite())
        }
    }
}
