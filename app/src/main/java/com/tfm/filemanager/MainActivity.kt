
package com.tfm.filemanager

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import org.json.JSONObject

class MainActivity : ComponentActivity() {

    private lateinit var webView: WebView
    private lateinit var storageManager: StorageManager
    private lateinit var directoryPicker: ActivityResultLauncher<Intent>

    private var directoryManager: DirectoryManager? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        storageManager = StorageManager(this)

        directoryPicker = registerForActivityResult(
            ActivityResultContracts.StartActivityForResult()
        ) { result ->

            val data = result.data
            val uri: Uri? = data?.data

            if (result.resultCode != RESULT_OK || uri == null) {
                sendDirectoryResult(
                    JSONObject().apply {
                        put("success", false)
                        put("status", "CANCELLED")
                        put("message", "Pemilihan direktori dibatalkan")
                    }
                )
                return@registerForActivityResult
            }

            val success = storageManager.saveDirectoryAccess(
                uri,
                data.flags
            )

            if (success) {
                initializeDirectoryManager()
            }

            val response = storageManager.getAccessInfo().apply {
                put("success", success)
                put(
                    "message",
                    if (success) {
                        "Akses direktori berhasil disimpan"
                    } else {
                        "Gagal menyimpan izin akses direktori"
                    }
                )

                if (success) {
                    put("currentDirectory", "/")
                }
            }

            sendDirectoryResult(response)
        }

        initializeDirectoryManager()
        setupWebView()
        setupBackButton()
    }

    private fun initializeDirectoryManager() {
        directoryManager = try {
            if (storageManager.hasAccess()) {
                DirectoryManager(
                    storageManager.createFileManager()
                )
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun setupWebView() {
        webView = WebView(this)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true

            allowFileAccess = true
            allowContentAccess = true

            allowFileAccessFromFileURLs = false
            allowUniversalAccessFromFileURLs = false

            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
        }

        webView.webViewClient = WebViewClient()
        webView.webChromeClient = WebChromeClient()

        webView.addJavascriptInterface(
            TFMBridge(),
            "AndroidTFM"
        )

        setContentView(webView)

        webView.loadUrl(
            "file:///android_asset/index.html"
        )
    }

    private fun setupBackButton() {
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {

                override fun handleOnBackPressed() {
                    if (
                        this@MainActivity::webView.isInitialized &&
                        webView.canGoBack()
                    ) {
                        webView.goBack()
                    } else {
                        finish()
                    }
                }
            }
        )
    }

    private fun openDirectoryPicker() {
        val intent = Intent(
            Intent.ACTION_OPEN_DOCUMENT_TREE
        ).apply {
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }

        directoryPicker.launch(intent)
    }

    private fun sendDirectoryResult(response: JSONObject) {
        if (!this::webView.isInitialized) return

        webView.post {
            val script =
                "window.dispatchEvent(new CustomEvent(" +
                "'tfm-directory-result'," +
                "{detail:${response}}));"

            webView.evaluateJavascript(script, null)
        }
    }

    private fun requireDirectoryManager(): DirectoryManager {
        return directoryManager
            ?: throw IllegalStateException(
                "Akses direktori belum tersedia. Jalankan askdir terlebih dahulu."
            )
    }

    private fun createErrorResult(error: Exception): String {
        return JSONObject().apply {
            put("success", false)
            put("status", "FAILED")
            put(
                "message",
                error.message ?: "Operasi direktori gagal"
            )
        }.toString()
    }

    inner class TFMBridge {

        @JavascriptInterface
        fun getPlatformVersion(): String {
            return android.os.Build.VERSION.RELEASE
        }

        @JavascriptInterface
        fun showMessage(message: String) {
            runOnUiThread {
                Toast.makeText(
                    this@MainActivity,
                    message,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        @JavascriptInterface
        fun requestDirectoryAccess() {
            runOnUiThread {
                openDirectoryPicker()
            }
        }

        @JavascriptInterface
        fun getStorageStatus(): String {
            return try {
                storageManager.getAccessInfo().toString()
            } catch (error: Exception) {
                createErrorResult(error)
            }
        }

        @JavascriptInterface
        fun clearStorageAccess(): Boolean {
            return try {
                val success = storageManager.clearAccess()

                if (success) {
                    directoryManager = null
                }

                success
            } catch (_: Exception) {
                false
            }
        }

        @JavascriptInterface
        fun getWorkingDirectory(): String {
            return try {
                val manager = requireDirectoryManager()

                JSONObject().apply {
                    put("success", true)
                    put("status", "SUCCESS")
                    put("path", manager.pwd())
                }.toString()
            } catch (error: Exception) {
                createErrorResult(error)
            }
        }

        @JavascriptInterface
        fun listDirectory(): String {
            return try {
                requireDirectoryManager()
                    .listCurrent()
                    .toString()
            } catch (error: Exception) {
                createErrorResult(error)
            }
        }

        @JavascriptInterface
        fun changeDirectory(path: String): String {
            return try {
                requireDirectoryManager()
                    .changeDirectory(path)
                    .toString()
            } catch (error: Exception) {
                createErrorResult(error)
            }
        }

        @JavascriptInterface
        fun resetDirectory(): String {
            return try {
                requireDirectoryManager()
                    .reset()
                    .toString()
            } catch (error: Exception) {
                createErrorResult(error)
            }
        }
    }

    override fun onDestroy() {
        if (this::webView.isInitialized) {
            webView.removeJavascriptInterface("AndroidTFM")
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.destroy()
        }

        super.onDestroy()
    }
}
