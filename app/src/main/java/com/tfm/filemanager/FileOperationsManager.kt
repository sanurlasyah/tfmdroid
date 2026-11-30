
package com.tfm.filemanager

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream
import java.io.OutputStream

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
            ?: throw IllegalStateException(
                "Direktori utama tidak tersedia"
            )

    private fun parts(path: String): List<String> {
        val segments = path
            .replace('\\', '/')
            .split('/')
            .filter { it.isNotEmpty() }

        require(segments.none {
            it == "." || it == ".." || it.contains('\u0000')
        }) {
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

    private fun resolveParent(
        path: String
    ): Pair<DocumentFile, String> {
        val segments = parts(path)

        require(segments.isNotEmpty()) {
            "Direktori utama tidak dapat diubah"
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

    private fun ensureSafe(path: String) {
        val segments = parts(path)

        if (segments.any {
            it.equals("Android", ignoreCase = true)
        }) {
            throw SecurityException(
                "Perintah tidak tersedia untuk data sistem"
            )
        }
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

    private fun deleteRecursively(
        file: DocumentFile
    ): Boolean {
        if (file.isDirectory) {
            for (child in file.listFiles()) {
                if (!deleteRecursively(child)) {
                    return false
                }
            }
        }

        return file.delete()
    }

    /**
     * Menyalin satu file atau direktori.
     * Jika gagal, hasil salinan parsial dibersihkan.
     */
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

            try {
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

            } catch (error: Exception) {
                deleteRecursively(destination)
                throw error
            }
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

        try {
            val input = resolver.openInputStream(source.uri)
                ?: throw IllegalStateException(
                    "Gagal membaca file sumber"
                )

            val output = resolver.openOutputStream(
                destination.uri,
                "w"
            ) ?: throw IllegalStateException(
                "Gagal menulis file tujuan"
            )

            copyStream(input, output)

            return destination

        } catch (error: Exception) {
            destination.delete()
            throw error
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
                val sourceParts = parts(sourcePath)
                val destinationParts = parts(destinationDirectory)

                require(
                    destinationParts.size <= sourceParts.size ||
                    destinationParts.take(sourceParts.size) != sourceParts
                ) {
                    "Folder tidak dapat disalin ke dalam dirinya sendiri"
                }
            }

            val name = source.name
                ?: throw IllegalStateException(
                    "Nama sumber tidak tersedia"
                )

            copyDocument(source, destination, name)

            result(
                true,
                "SUCCESS",
                "Berhasil menyalin: $name"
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
                val sourceParts = parts(sourcePath)
                val destinationParts = parts(destinationDirectory)

                require(
                    destinationParts.size <= sourceParts.size ||
                    destinationParts.take(sourceParts.size) != sourceParts
                ) {
                    "Folder tidak dapat dipindahkan ke dalam dirinya sendiri"
                }
            }

            val name = source.name
                ?: throw IllegalStateException(
                    "Nama sumber tidak tersedia"
                )

            val copied = copyDocument(
                source,
                destination,
                name
            )

            if (!deleteRecursively(source)) {
                return result(
                    false,
                    "PARTIAL",
                    "Salinan tersedia di tujuan, tetapi sumber gagal dihapus. Periksa kedua lokasi sebelum mencoba lagi."
                ).apply {
                    put("destinationName", copied.name ?: name)
                }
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
        var container: DocumentFile? = null
        var backupCompleted = false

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

            val parentPath = parts(path)
                .dropLast(1)
                .joinToString("/")

            val trash = createTrashDirectory()

            val id = "item_${System.currentTimeMillis()}"

            container = trash.createDirectory(id)
                ?: throw IllegalStateException(
                    "Gagal membuat wadah sampah"
                )

            val metadata = JSONObject().apply {
                put("id", id)
                put("originalName", originalName)
                put("originalParent", parentPath)
                put("isDirectory", source.isDirectory)
                put("deletedAt", System.currentTimeMillis())
            }

            val metadataFile = container.createFile(
                "application/json",
                "metadata.json"
            ) ?: throw IllegalStateException(
                "Gagal membuat metadata sampah"
            )

            resolver.openOutputStream(
                metadataFile.uri,
                "w"
            )?.use {
                it.write(
                    metadata.toString().toByteArray(Charsets.UTF_8)
                )
            } ?: throw IllegalStateException(
                "Gagal menyimpan metadata sampah"
            )

            copyDocument(
                source,
                container,
                originalName
            )

            backupCompleted = true

            if (!deleteRecursively(source)) {
                return result(
                    false,
                    "PARTIAL",
                    "Cadangan tersedia di Trash, tetapi sumber belum berhasil dihapus sepenuhnya."
                ).apply {
                    put("trashId", id)
                }
            }

            result(
                true,
                "SUCCESS",
                "Item dipindahkan ke sampah TFM: $originalName"
            ).apply {
                put("trashId", id)
            }

        } catch (error: Exception) {
            if (!backupCompleted) {
                container?.let {
                    deleteRecursively(it)
                }
            }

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

                    entries.put(JSONObject(metadataText))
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

            val metadataFile = container.findFile(
                "metadata.json"
            ) ?: throw IllegalStateException(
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
            val originalParent = metadata.optString(
                "originalParent",
                ""
            )

            val destination = resolve(originalParent)

            require(destination.isDirectory) {
                "Direktori asal tidak tersedia"
            }

            require(destination.findFile(originalName) == null) {
                "Nama asli sudah digunakan. Ubah nama item tujuan terlebih dahulu."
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
                return result(
                    false,
                    "PARTIAL",
                    "File berhasil dipulihkan, tetapi salinan di Trash belum berhasil dibersihkan."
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
                "Penghapusan belum selesai. Periksa kembali isi Trash."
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
}
