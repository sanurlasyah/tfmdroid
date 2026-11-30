
package com.tfm.filemanager

import android.content.Context
import android.content.Intent
import android.content.UriPermission
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import org.json.JSONObject

class StorageManager(context: Context) {

    private val appContext = context.applicationContext

    private val preferences = appContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    companion object {
        private const val PREFS_NAME = "tfm_storage_preferences"
        private const val KEY_ROOT_URI = "storage_root_uri"

        const val REQUEST_DIRECTORY_ACCESS = 4101
    }

    /**
     * Mengambil URI direktori utama yang sudah disimpan.
     */
    fun getRootUri(): Uri? {
        val savedUri = preferences.getString(KEY_ROOT_URI, null)
            ?: return null

        return try {
            Uri.parse(savedUri)
        } catch (_: Exception) {
            null
        }
    }

    /**
     * Menyimpan izin akses direktori dari Android SAF.
     */
    fun saveDirectoryAccess(
        uri: Uri,
        grantedFlags: Int
    ): Boolean {

        val readPermission =
            grantedFlags and Intent.FLAG_GRANT_READ_URI_PERMISSION

        val writePermission =
            grantedFlags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        if (readPermission == 0) {
            return false
        }

        val persistableFlags =
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        val flags = grantedFlags and persistableFlags

        try {
            appContext.contentResolver.takePersistableUriPermission(
                uri,
                flags
            )
        } catch (_: SecurityException) {
            return false
        } catch (_: Exception) {
            return false
        }

        val directory = DocumentFile.fromTreeUri(
            appContext,
            uri
        ) ?: return false

        if (!directory.exists() || !directory.isDirectory) {
            return false
        }

        return preferences.edit()
            .putString(KEY_ROOT_URI, uri.toString())
            .commit()
    }

    /**
     * Memeriksa apakah izin akses masih tersedia.
     */
    fun hasAccess(): Boolean {
        val uri = getRootUri() ?: return false

        val persistedPermission: UriPermission =
            appContext.contentResolver.persistedUriPermissions
                .firstOrNull { it.uri == uri }
                ?: return false

        if (!persistedPermission.isReadPermission) {
            return false
        }

        val directory = try {
            DocumentFile.fromTreeUri(
                appContext,
                uri
            )
        } catch (_: Exception) {
            null
        } ?: return false

        return directory.exists() && directory.isDirectory
    }

    /**
     * Memeriksa apakah direktori dapat ditulis.
     */
    fun canWrite(): Boolean {
        val uri = getRootUri() ?: return false

        val permission =
            appContext.contentResolver.persistedUriPermissions
                .firstOrNull { it.uri == uri }
                ?: return false

        if (!permission.isWritePermission) {
            return false
        }

        val directory = DocumentFile.fromTreeUri(
            appContext,
            uri
        ) ?: return false

        return directory.exists() &&
            directory.isDirectory &&
            directory.canWrite()
    }

    /**
     * Menghapus izin akses direktori yang tersimpan.
     */
    fun clearAccess(): Boolean {
        val uri = getRootUri()

        if (uri != null) {
            val permission =
                appContext.contentResolver.persistedUriPermissions
                    .firstOrNull { it.uri == uri }

            if (permission != null) {
                try {
                    var flags = 0

                    if (permission.isReadPermission) {
                        flags = flags or
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                    }

                    if (permission.isWritePermission) {
                        flags = flags or
                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    }

                    appContext.contentResolver
                        .releasePersistableUriPermission(uri, flags)

                } catch (_: Exception) {
                    // Izin mungkin sudah dicabut oleh Android.
                }
            }
        }

        return preferences.edit()
            .remove(KEY_ROOT_URI)
            .commit()
    }

    /**
     * Membuat FileManager menggunakan direktori utama.
     */
    fun createFileManager(): FileManager {
        if (!hasAccess()) {
            throw IllegalStateException(
                "Direktori belum dipilih atau izin akses tidak tersedia"
            )
        }

        val uri = getRootUri()
            ?: throw IllegalStateException(
                "URI direktori tidak tersedia"
            )

        return FileManager(appContext, uri)
    }

    /**
     * Informasi status akses penyimpanan.
     */
    fun getAccessInfo(): JSONObject {
        val uri = getRootUri()
        val access = hasAccess()
        val writable = canWrite()

        return JSONObject().apply {
            put("hasAccess", access)
            put("canWrite", writable)
            put("directoryUri", uri?.toString() ?: "")
            put(
                "status",
                when {
                    !access -> "NOT_GRANTED"
                    !writable -> "READ_ONLY"
                    else -> "READY"
                }
            )
        }
    }
}
