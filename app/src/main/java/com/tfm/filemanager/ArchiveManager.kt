
package com.tfm.filemanager

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class ArchiveManager(
    private val context: Context,
    private val treeUri: Uri
) {

    companion object {
        private const val BUFFER_SIZE = 64 * 1024
        private const val MAX_ENTRIES = 10000
        private const val MAX_EXTRACTED_BYTES =
            1024L * 1024L * 1024L
        private const val ZIP_MIME =
            "application/zip"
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

        require(
            segments.none {
                it == "." ||
                it == ".." ||
                it.contains('\u0000')
            }
        ) {
            "Path tidak valid"
        }

        return segments
    }

    private fun ensureSafe(path: String) {
        if (
            parts(path).any {
                it.equals("Android", ignoreCase = true)
            }
        ) {
            throw SecurityException(
                "Perintah tidak tersedia untuk data sistem"
            )
        }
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
            "Path tujuan tidak boleh kosong"
        }

        val name = segments.last()
        val parentPath = segments
            .dropLast(1)
            .joinToString("/")

        return Pair(resolve(parentPath), name)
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

    private fun copyStream(
        input: InputStream,
        output: java.io.OutputStream
    ) {
        val buffer = ByteArray(BUFFER_SIZE)

        while (true) {
            val count = input.read(buffer)

            if (count == -1) break

            output.write(buffer, 0, count)
        }

        output.flush()
    }

    private fun addToZip(
        source: DocumentFile,
        zip: ZipOutputStream,
        entryPath: String,
        counter: IntArray
    ) {
        counter[0]++

        require(counter[0] <= MAX_ENTRIES) {
            "Jumlah item terlalu banyak untuk dibuat menjadi ZIP"
        }

        if (source.isDirectory) {
            val directoryEntry = ZipEntry(
                "$entryPath/"
            )

            zip.putNextEntry(directoryEntry)
            zip.closeEntry()

            for (child in source.listFiles()) {
                val childName = child.name
                    ?: throw IllegalStateException(
                        "Nama item tidak tersedia"
                    )

                validateName(childName)

                addToZip(
                    child,
                    zip,
                    "$entryPath/$childName",
                    counter
                )
            }

            return
        }

        require(source.isFile) {
            "Jenis item tidak didukung"
        }

        zip.putNextEntry(
            ZipEntry(entryPath)
        )

        val input = resolver.openInputStream(source.uri)
            ?: throw IllegalStateException(
                "Gagal membaca file: $entryPath"
            )

        input.use {
            copyStream(it, zip)
        }

        zip.closeEntry()
    }

    fun createZip(
        sourcePath: String,
        archivePath: String
    ): JSONObject {
        var createdArchive: DocumentFile? = null

        return try {
            ensureSafe(sourcePath)
            ensureSafe(archivePath)

            val source = resolve(sourcePath)

            require(source.uri != root.uri) {
                "Direktori utama TFM tidak dapat diarsipkan langsung"
            }

            require(source.isFile || source.isDirectory) {
                "Sumber bukan file atau folder"
            }

            val (destinationParent, archiveName) =
                resolveParent(archivePath)

            validateName(archiveName)

            require(
                archiveName.endsWith(".zip", ignoreCase = true)
            ) {
                "Nama arsip harus menggunakan ekstensi .zip"
            }

            require(destinationParent.isDirectory) {
                "Lokasi tujuan bukan direktori"
            }

            require(
                destinationParent.findFile(archiveName) == null
            ) {
                "File tujuan sudah tersedia"
            }

            val sourceName = source.name
                ?: throw IllegalStateException(
                    "Nama sumber tidak tersedia"
                )

            val archive = destinationParent.createFile(
                ZIP_MIME,
                archiveName
            ) ?: throw IllegalStateException(
                "Gagal membuat file ZIP"
            )

            createdArchive = archive

            val output = resolver.openOutputStream(
                archive.uri,
                "w"
            ) ?: throw IllegalStateException(
                "Gagal membuka file ZIP"
            )

            ZipOutputStream(
                BufferedOutputStream(output)
            ).use { zip ->
                val counter = intArrayOf(0)

                addToZip(
                    source,
                    zip,
                    sourceName,
                    counter
                )
            }

            result(
                true,
                "SUCCESS",
                "Berhasil membuat arsip: $archiveName"
            ).apply {
                put("path", archivePath)
            }

        } catch (error: Exception) {
            try {
                createdArchive?.delete()
            } catch (_: Exception) {
            }

            result(
                false,
                "FAILED",
                error.message ?: "Gagal membuat arsip ZIP"
            )
        }
    }

    private fun normalizeEntryPath(
        entryName: String
    ): List<String> {
        require(entryName.isNotBlank()) {
            "Entry ZIP memiliki nama kosong"
        }

        require(
            !entryName.startsWith("/") &&
            !entryName.startsWith("\\")
        ) {
            "Path absolut di dalam ZIP tidak diizinkan"
        }

        val normalized = entryName.replace('\\', '/')

        val segments = normalized
            .split('/')
            .filter { it.isNotEmpty() }

        require(segments.isNotEmpty()) {
            "Path entry ZIP tidak valid"
        }

        require(
            segments.none {
                it == "." ||
                it == ".." ||
                it.contains('\u0000')
            }
        ) {
            "Path traversal di dalam ZIP ditolak"
        }

        require(
            segments.none {
                it.equals("Android", ignoreCase = true)
            }
        ) {
            "Perintah tidak tersedia untuk data sistem"
        }

        return segments
    }

    private fun createDirectoryPath(
        base: DocumentFile,
        segments: List<String>,
        created: MutableList<DocumentFile>
    ): DocumentFile {
        var current = base

        for (segment in segments) {
            validateName(segment)

            val existing = current.findFile(segment)

            current = if (existing != null) {
                require(existing.isDirectory) {
                    "Nama tujuan sudah digunakan oleh file: $segment"
                }

                existing
            } else {
                val directory = current.createDirectory(segment)
                    ?: throw IllegalStateException(
                        "Gagal membuat folder: $segment"
                    )

                created.add(directory)
                directory
            }
        }

        return current
    }

    private fun extractEntry(
        zip: ZipInputStream,
        entry: ZipEntry,
        destination: DocumentFile,
        created: MutableList<DocumentFile>,
        extractedBytes: LongArray
    ) {
        val segments = normalizeEntryPath(entry.name)

        val entryName = segments.last()
        val parentSegments = segments.dropLast(1)

        val parent = createDirectoryPath(
            destination,
            parentSegments,
            created
        )

        validateName(entryName)

        if (entry.isDirectory) {
            val existing = parent.findFile(entryName)

            if (existing == null) {
                val directory = parent.createDirectory(entryName)
                    ?: throw IllegalStateException(
                        "Gagal membuat folder: $entryName"
                    )

                created.add(directory)
            } else {
                require(existing.isDirectory) {
                    "Nama tujuan sudah digunakan: $entryName"
                }
            }

            return
        }

        require(parent.findFile(entryName) == null) {
            "File tujuan sudah tersedia: $entryName"
        }

        val file = parent.createFile(
            "application/octet-stream",
            entryName
        ) ?: throw IllegalStateException(
            "Gagal membuat file: $entryName"
        )

        created.add(file)

        val output = resolver.openOutputStream(
            file.uri,
            "w"
        ) ?: throw IllegalStateException(
            "Gagal membuka file tujuan: $entryName"
        )

        output.use { stream ->
            val buffer = ByteArray(BUFFER_SIZE)

            while (true) {
                val count = zip.read(buffer)

                if (count == -1) break

                extractedBytes[0] += count.toLong()

                require(
                    extractedBytes[0] <= MAX_EXTRACTED_BYTES
                ) {
                    "Ukuran hasil ekstraksi melebihi batas 1 GB"
                }

                stream.write(buffer, 0, count)
            }

            stream.flush()
        }
    }

    private fun cleanupCreated(
        created: List<DocumentFile>
    ) {
        for (file in created.asReversed()) {
            try {
                file.delete()
            } catch (_: Exception) {
            }
        }
    }

    fun extractZip(
        archivePath: String,
        destinationPath: String
    ): JSONObject {
        val created = mutableListOf<DocumentFile>()

        return try {
            ensureSafe(archivePath)
            ensureSafe(destinationPath)

            val archive = resolve(archivePath)
            val destination = resolve(destinationPath)

            require(archive.isFile) {
                "Sumber arsip bukan file"
            }

            require(
                archive.name?.endsWith(
                    ".zip",
                    ignoreCase = true
                ) == true
            ) {
                "File bukan arsip ZIP"
            }

            require(destination.isDirectory) {
                "Lokasi ekstraksi bukan direktori"
            }

            val input = resolver.openInputStream(archive.uri)
                ?: throw IllegalStateException(
                    "Gagal membuka arsip ZIP"
                )

            var entryCount = 0
            val extractedBytes = longArrayOf(0)

            ZipInputStream(
                BufferedInputStream(input)
            ).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break

                    entryCount++

                    require(entryCount <= MAX_ENTRIES) {
                        "Jumlah item ZIP melebihi batas"
                    }

                    extractEntry(
                        zip,
                        entry,
                        destination,
                        created,
                        extractedBytes
                    )

                    zip.closeEntry()
                }
            }

            result(
                true,
                "SUCCESS",
                "Ekstraksi ZIP berhasil"
            ).apply {
                put("entries", entryCount)
                put("extractedBytes", extractedBytes[0])
                put("destination", destinationPath)
            }

        } catch (error: Exception) {
            cleanupCreated(created)

            result(
                false,
                "FAILED",
                error.message ?: "Gagal mengekstrak arsip ZIP"
            )
        }
    }
}
