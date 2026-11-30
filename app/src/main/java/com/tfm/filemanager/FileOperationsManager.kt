
package com.tfm.filemanager

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStream
import java.io.OutputStream
import java.io.InputStreamReader

class FileOperationsManager(
    private val context: Context,
    private val treeUri: Uri
) {

    companion object {
        private const val TRASH_DIRECTORY = ".TFM_Trash"
        private const val BUFFER_SIZE = 64 * 1024
    }

    private val resolver = context.contentResolver

    private val root: DocumentFile
        get() = DocumentFile.fromTreeUri(context, treeUri)
            ?: throw IllegalStateException("Direktori utama tidak tersedia")

    private fun parts(path: String): List<String> {
        val normalized = path.replace('\\', '/')
        val segments = normalized.split('/').filter { it.isNotEmpty() }

        require(segments.none { it == "." || it == ".." }) {
            "Path tidak valid"
        }

        require(segments.none { it.contains('\u0000') }) {
            "Path tidak valid"
        }

        return segments
    }

    private fun resolve(path: String): DocumentFile {
        var current = root

        for (segment in parts(path)) {
            current = current.findFile(segment)
                ?: throw IllegalArgumentException(
                    "File atau folder tidak ditemukan: $segment"
                )
        }

        return current
    }

    private fun resolveParent(path: String): Pair<DocumentFile, String> {
        val segments = parts(path)

        require(segments.isNotEmpty()) {
            "Tidak dapat mengubah direktori utama"
        }

        val name = segments.last()
        val parentPath = segments.dropLast(1).joinToString("/")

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
            !name.contains("\\") &&
            !name.contains('\u0000')
        ) {
            "Nama file tidak valid"
        }
    }

    private fun isProtected(path: String): Boolean {
        val segments = parts(path)

        if (segments.isEmpty()) return true

        return segments.any {
            it.equals("Android", ignoreCase = true)
        }
    }

    private fun ensureSafe(path: String) {
        if (isProtected(path)) {
            throw SecurityException(
                "Perintah tidak tersedia untuk data sistem"
            )
        }
    }

    private fun createUniqueName(
        parent: DocumentFile,
        originalName: String
    ): String {
        var candidate = originalName
        var counter = 1

        while (parent.findFile(candidate) != null) {
            candidate = "$originalName ($counter)"
            counter++
        }

        return candidate
    }

    private fun createTrashDirectory(): DocumentFile {
        val directory = root.findFile(TRASH_DIRECTORY)
            ?: root.createDirectory(TRASH_DIRECTORY)
            ?: throw IllegalStateException(
                "Gagal membuat folder sampah TFM"
            )

        require(directory.isDirectory) {
            "Lokasi sampah TFM bukan direktori"
        }

        return directory
    }

    private fun copyStream(
        source: InputStream,
        destination: OutputStream
    ) {
        source.use { input ->
            destination.use { output ->
                val buffer = ByteArray(BUFFER_SIZE)

                while (true) {
                    val count = input.read(buffer)

                    if (count == -1) break

                    output.write(buffer, 0, count)
                }

                output.flush()
            }
        }
    }

    private fun copyDocument(
        source: DocumentFile,
        destinationParent: DocumentFile,
        destinationName: String
    ): DocumentFile {

        validateName(destinationName)

        require(destinationParent.isDirectory) {
            "Lokasi tujuan bukan direktori"
        }

        require(destinationParent.findFile(destinationName) == null) {
            "Nama tujuan sudah digunakan: $destinationName"
        }

        if (source.isDirectory) {
            val destination = destinationParent.createDirectory(
                destinationName
            ) ?: throw IllegalStateException(
                "Gagal membuat folder tujuan"
            )

            for (child in source.listFiles()) {
                val childName = child.name
                    ?: throw IllegalStateException(
                        "Nama item sumber tidak tersedia"
                    )

                copyDocument(
                    child,
                    destination,
                    childName
                )
            }

            return destination
        }

        require(source.isFile) {
            "Jenis item tidak didukung"
        }

        val destination = destinationParent.createFile(
            source.type ?: "application/octet-stream",
            destinationName
        ) ?: throw IllegalStateException(
            "Gagal membuat file tujuan"
        )

        val input = resolver.openInputStream(source.uri)
            ?: throw IllegalStateException(
                "Gagal membaca file sumber"
            )

        val output = resolver.openOutputStream(destination.uri, "w")
            ?: throw IllegalStateException(
                "Gagal menulis file tujuan"
            )

        try {
            copyStream(input, output)
        } catch (error: Exception) {
            destination.delete()
            throw error
        }

        return destination
    }

    private fun deleteRecursively(file: DocumentFile): Boolean {
        if (file.isDirectory) {
            for (child in file.listFiles()) {
                if (!deleteRecursively(child)) {
                    return false
                }
            }
        }

        return file.delete()
    }

    fun copy(
        sourcePath: String,
        destinationDirectory: String
    ): JSONObject {
        return try {
            ensureSafe(sourcePath)
            ensureSafe(destinationDirectory)

            val source = resolve(sourcePath)
            val destination = resolve(destinationDirectory)

            require(destination.isDirectory) {
                "Lokasi tujuan bukan direktori"
            }

            require(source.uri != destination.uri) {
                "Sumber dan tujuan tidak boleh sama"
            }

            if (source.isDirectory) {
                val sourceSegments = parts(sourcePath)
                val destinationSegments = parts(destinationDirectory)

                require(
                    destinationSegments.size <= sourceSegments.size ||
                    destinationSegments.take(sourceSegments.size) != sourceSegments
                ) {
                    "Folder tidak dapat disalin ke dalam dirinya sendiri"
                }
            }

            val name = source.name
                ?: throw IllegalStateException("Nama sumber tidak tersedia")

            val copied = copyDocument(
                source,
                destination,
                name
            )

            result(
                true,
                "SUCCESS",
                "Berhasil menyalin: ${copied.name}"
            )
        } catch (error: Exception) {
            result(
                false,
                "FAILED",
                error.message ?: "Gagal menyalin item"
            )
        }
    }

    fun move(
        sourcePath: String,
        destinationDirectory: String
    ): JSONObject {
        return try {
            ensureSafe(sourcePath)
            ensureSafe(destinationDirectory)

            val source = resolve(sourcePath)
            val destination = resolve(destinationDirectory)

            require(destination.isDirectory) {
                "Lokasi tujuan bukan direktori"
            }

            require(source.uri != destination.uri) {
                "Sumber dan tujuan tidak boleh sama"
            }

            if (source.isDirectory) {
                val sourceSegments = parts(sourcePath)
                val destinationSegments = parts(destinationDirectory)

                require(
                    destinationSegments.size <= sourceSegments.size ||
                    destinationSegments.take(sourceSegments.size) != sourceSegments
                ) {
                    "Folder tidak dapat dipindahkan ke dalam dirinya sendiri"
                }
            }

            val name = source.name
                ?: throw IllegalStateException("Nama sumber tidak tersedia")

            val copied = copyDocument(
                source,
                destination,
                name
            )

            if (!deleteRecursively(source)) {
                deleteRecursively(copied)

                throw IllegalStateException(
                    "Penyalinan berhasil, tetapi sumber gagal dihapus"
                )
            }

            result(
                true,
                "SUCCESS",
                "Berhasil memindahkan: $name"
            )
        } catch (error: Exception) {
            result(
                false,
                "FAILED",
                error.message ?: "Gagal memindahkan item"
            )
        }
    }

    fun rename(
        path: String,
        newName: String
    ): JSONObject {
        return try {
            ensureSafe(path)
            validateName(newName)

            val file = resolve(path)

            require(file.uri != root.uri) {
                "Direktori utama tidak dapat diganti namanya"
            }

            val (parent, _) = resolveParent(path)

            require(parent.findFile(newName) == null) {
                "Nama tujuan sudah digunakan"
            }

            require(file.renameTo(newName)) {
                "Penyedia penyimpanan menolak penggantian nama"
            }

            result(
                true,
                "SUCCESS",
                "Berhasil mengganti nama menjadi: $newName"
            )
        } catch (error: Exception) {
            result(
                false,
                "FAILED",
                error.message ?: "Gagal mengganti nama"
            )
        }
    }

    fun deleteToTrash(path: String): JSONObject {
        return try {
            ensureSafe(path)

            val source = resolve(path)

            require(source.uri != root.uri) {
                "Direktori utama tidak dapat dihapus"
            }

            val originalName = source.name
                ?: throw IllegalStateException(
                    "Nama item tidak tersedia"
                )

            val parent = resolveParent(path).first
            val trash = createTrashDirectory()

            val id = "item_${System.currentTimeMillis()}"

            val container = trash.createDirectory(id)
                ?: throw IllegalStateException(
                    "Gagal membuat wadah sampah"
                )

            try {
                val metadata = JSONObject().apply {
                    put("id", id)
                    put("originalName", originalName)
                    put(
                        "originalParent",
                        parts(path).dropLast(1).joinToString("/")
                    )
                    put("isDirectory", source.isDirectory)
                    put("deletedAt", System.currentTimeMillis())
                }

                val metadataFile = container.createFile(
                    "application/json",
                    "metadata.json"
                ) ?: throw IllegalStateException(
                    "Gagal membuat metadata sampah"
                )

                resolver.openOutputStream(metadataFile.uri, "w")?.use {
                    it.write(metadata.toString().toByteArray(Charsets.UTF_8))
                } ?: throw IllegalStateException(
                    "Gagal menyimpan metadata sampah"
                )

                copyDocument(
                    source,
                    container,
                    originalName
                )

                if (!deleteRecursively(source)) {
                    throw IllegalStateException(
                        "Item berhasil disalin ke sampah, tetapi sumber gagal dihapus"
                    )
                }

                result(
                    true,
                    "SUCCESS",
                    "Item dipindahkan ke sampah TFM: $originalName"
                ).apply {
                    put("trashId", id)
                }

            } catch (error: Exception) {
                deleteRecursively(container)
                throw error
            }

        } catch (error: Exception) {
            result(
                false,
                "FAILED",
                error.message ?: "Gagal menghapus item"
            )
        }
    }

    fun listTrash(): JSONObject {
        return try {
            val trash = root.findFile(TRASH_DIRECTORY)

            val entries = JSONArray()

            if (trash != null && trash.isDirectory) {
                for (container in trash.listFiles()) {
                    val metadataFile = container.findFile(
                        "metadata.json"
                    ) ?: continue

                    val metadataText = resolver
                        .openInputStream(metadataFile.uri)
                        ?.bufferedReader()
                        ?.use { it.readText() }
                        ?: continue

                    val metadata = JSONObject(metadataText)
                    entries.put(metadata)
                }
            }

            JSONObject().apply {
                put("success", true)
                put("status", "SUCCESS")
                put("count", entries.length())
                put("entries", entries)
            }

        } catch (error: Exception) {
            result(
                false,
                "FAILED",
                error.message ?: "Gagal membaca sampah TFM"
            )
        }
    }

    fun restore(trashId: String): JSONObject {
        return try {
            validateName(trashId)

            val trash = createTrashDirectory()
            val container = trash.findFile(trashId)
                ?: throw IllegalArgumentException(
                    "Item sampah tidak ditemukan"
                )

            val metadataFile = container.findFile("metadata.json")
                ?: throw IllegalStateException(
                    "Metadata sampah tidak tersedia"
                )

            val metadataText = resolver
                .openInputStream(metadataFile.uri)
                ?.bufferedReader()
                ?.use { it.readText() }
                ?: throw IllegalStateException(
                    "Gagal membaca metadata"
                )

            val metadata = JSONObject(metadataText)

            val originalName = metadata.getString("originalName")
            val originalParent = metadata.optString("originalParent", "")

            val destination = resolve(originalParent)

            require(destination.isDirectory) {
                "Direktori asal tidak tersedia"
            }

            require(destination.findFile(originalName) == null) {
                "Nama asli sudah digunakan. Ganti nama item tujuan terlebih dahulu."
            }

            val payload = container.findFile(originalName)
                ?: throw IllegalStateException(
                    "Data sampah tidak ditemukan"
                )

            copyDocument(
                payload,
                destination,
                originalName
            )

            if (!deleteRecursively(container)) {
                throw IllegalStateException(
                    "Item dipulihkan, tetapi salinan sampah gagal dibersihkan"
                )
            }

            result(
                true,
                "SUCCESS",
                "Item berhasil dipulihkan: $originalName"
            )

        } catch (error: Exception) {
            result(
                false,
                "FAILED",
                error.message ?: "Gagal memulihkan item"
            )
        }
    }

    fun permanentDelete(trashId: String): JSONObject {
        return try {
            validateName(trashId)

            val trash = root.findFile(TRASH_DIRECTORY)
                ?: throw IllegalStateException(
                    "Folder sampah tidak tersedia"
                )

            val container = trash.findFile(trashId)
                ?: throw IllegalArgumentException(
                    "Item sampah tidak ditemukan"
                )

            require(container.isDirectory) {
                "Data sampah tidak valid"
            }

            require(deleteRecursively(container)) {
                "Gagal menghapus item secara permanen"
            }

            result(
                true,
                "SUCCESS",
                "Item berhasil dihapus permanen"
            )

        } catch (error: Exception) {
            result(
                false,
                "FAILED",
                error.message ?: "Gagal menghapus permanen"
            )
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
