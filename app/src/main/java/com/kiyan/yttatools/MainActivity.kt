package com.kiyan.yttatools

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import android.provider.OpenableColumns
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.iadb.Iadb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import rikka.shizuku.Shizuku
import java.io.File
import java.io.FileOutputStream

class MainActivity : AppCompatActivity() {

    private lateinit var webView: WebView
    private var userService: IUserService? = null
    private var activeProvider: String = ""
    private var stagedZipFile: File? = null

    private val reqCode = 101

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            if (service != null && service.pingBinder()) {
                userService = IUserService.Stub.asInterface(service)
                notifyConnection(true, activeProvider)
                logToWeb("Terhubung ke layanan $activeProvider.")
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            userService = null
            notifyConnection(false, "")
            logToWeb("Koneksi $activeProvider terputus.")
        }
    }

    private val iadbPermissionListener = Iadb.OnRequestPermissionResultListener { _, grantResult ->
        if (grantResult == PackageManager.PERMISSION_GRANTED) {
            bindIadbService()
        } else {
            logToWeb("Izin iAdb ditolak.")
        }
    }

    private val shizukuPermissionListener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
        if (grantResult == PackageManager.PERMISSION_GRANTED) {
            bindShizukuService()
        } else {
            logToWeb("Izin Shizuku ditolak.")
        }
    }

    private val pickZipLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@registerForActivityResult
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val displayName = getFileName(uri)
                val dest = File(externalCacheDir ?: cacheDir, "selected_script.zip")
                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { output ->
                        input.copyTo(output)
                    }
                }
                stagedZipFile = dest
                val sizeMb = String.format("%.2f MB", dest.length() / (1024.0 * 1024.0))
                withContext(Dispatchers.Main) {
                    val jsName = JSONObject.quote(displayName)
                    val jsSize = JSONObject.quote("Siap dipasang • Ukuran: $sizeMb")
                    webView.evaluateJavascript("window.onFilePicked($jsName, $jsSize);", null)
                }
            } catch (e: Exception) {
                logToWeb("Gagal membaca file: ${e.message}")
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        webView = WebView(this)
        setContentView(webView)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = true
        }
        webView.webViewClient = WebViewClient()
        webView.addJavascriptInterface(WebBridge(), "AndroidBridge")
        webView.loadUrl("file:///android_asset/index.html")

        Iadb.addRequestPermissionResultListener(iadbPermissionListener)
        Shizuku.addRequestPermissionResultListener(shizukuPermissionListener)
    }

    override fun onDestroy() {
        super.onDestroy()
        Iadb.removeRequestPermissionResultListener(iadbPermissionListener)
        Shizuku.removeRequestPermissionResultListener(shizukuPermissionListener)
    }

    private fun connectAuto() {
        if (Iadb.pingBinder()) {
            activeProvider = "iAdb"
            if (Iadb.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                bindIadbService()
            } else {
                Iadb.requestPermission(reqCode)
            }
            return
        }

        if (Shizuku.pingBinder()) {
            activeProvider = "Shizuku"
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                bindShizukuService()
            } else {
                Shizuku.requestPermission(reqCode)
            }
            return
        }

        notifyConnection(false, "")
        logToWeb("iAdb & Shizuku belum aktif. Jalankan salah satunya dulu.")
    }

    private fun bindIadbService() {
        try {
            val args = Iadb.UserServiceArgs(
                ComponentName(BuildConfig.APPLICATION_ID, UserService::class.java.name)
            )
                .daemon(false)
                .processNameSuffix("iadb_service")
                .debuggable(BuildConfig.DEBUG)
                .version(BuildConfig.VERSION_CODE)
            Iadb.bindUserService(args, serviceConnection)
        } catch (e: Throwable) {
            logToWeb("Gagal bind iAdb: ${e.message}")
        }
    }

    private fun bindShizukuService() {
        try {
            val args = Shizuku.UserServiceArgs(
                ComponentName(BuildConfig.APPLICATION_ID, UserService::class.java.name)
            )
                .daemon(false)
                .processNameSuffix("shizuku_service")
                .debuggable(BuildConfig.DEBUG)
                .version(BuildConfig.VERSION_CODE)
            Shizuku.bindUserService(args, serviceConnection)
        } catch (e: Throwable) {
            logToWeb("Gagal bind Shizuku: ${e.message}")
        }
    }

    private fun getFileName(uri: Uri): String {
        var name = "script_skin.zip"
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                name = cursor.getString(idx) ?: name
            }
        }
        return name
    }

    private fun logToWeb(msg: String) {
        runOnUiThread {
            webView.evaluateJavascript("addLog(${JSONObject.quote(msg)});", null)
        }
    }

    private fun notifyConnection(connected: Boolean, provider: String) {
        runOnUiThread {
            webView.evaluateJavascript(
                "window.onConnectionChanged($connected, ${JSONObject.quote(provider)});",
                null
            )
        }
    }

    private fun updateProgress(percent: Int, msg: String) {
        runOnUiThread {
            webView.evaluateJavascript(
                "window.onProgressUpdate($percent, ${JSONObject.quote(msg)});",
                null
            )
        }
    }

    inner class WebBridge {
        @JavascriptInterface
        fun connectAdbService() {
            runOnUiThread { connectAuto() }
        }

        @JavascriptInterface
        fun pickZipFile() {
            runOnUiThread {
                pickZipLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "*/*"))
            }
        }

        @JavascriptInterface
        fun installSelectedZip(autoBackup: Boolean) {
            val service = userService
            val zip = stagedZipFile
            if (service == null) {
                logToWeb("Hubungkan iAdb atau Shizuku terlebih dahulu!")
                return
            }
            if (zip == null || !zip.exists()) {
                logToWeb("Pilih file .zip skrip skin terlebih dahulu!")
                return
            }

            updateProgress(30, "Memproses skrip skin...")
            lifecycleScope.launch(Dispatchers.IO) {
                val res = service.installZip(zip.absolutePath, autoBackup)
                if (res.startsWith("OK:")) {
                    updateProgress(100, res.removePrefix("OK:"))
                } else {
                    updateProgress(0, res.removePrefix("ERR:"))
                }
            }
        }

        @JavascriptInterface
        fun restoreBackup() {
            val service = userService ?: run {
                logToWeb("Hubungkan iAdb atau Shizuku terlebih dahulu!")
                return
            }
            lifecycleScope.launch(Dispatchers.IO) {
                val res = service.restoreBackup()
                logToWeb(res.removePrefix("OK:").removePrefix("ERR:"))
            }
        }

        @JavascriptInterface
        fun clearMlbbCache() {
            val service = userService ?: run {
                logToWeb("Hubungkan iAdb atau Shizuku terlebih dahulu!")
                return
            }
            lifecycleScope.launch(Dispatchers.IO) {
                val res = service.clearCache()
                logToWeb(res.removePrefix("OK:").removePrefix("ERR:"))
            }
        }
    }
}
