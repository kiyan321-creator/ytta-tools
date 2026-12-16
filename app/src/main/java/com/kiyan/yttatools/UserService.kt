package com.kiyan.yttatools

import android.content.Context
import androidx.annotation.Keep
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipInputStream
import kotlin.system.exitProcess

class UserService() : IUserService.Stub() {

    @Keep
    constructor(context: Context) : this()

    private val mlbbAssetsDir = File("/storage/emulated/0/Android/data/com.mobile.legends/files/dragon2017/assets")
    private val backupDir = File("/storage/emulated/0/Android/data/com.mobile.legends/files/dragon2017/ytta_backup")
    private val mlbbCacheDir = File("/storage/emulated/0/Android/data/com.mobile.legends/cache")

    override fun destroy() {
        exitProcess(0)
    }

    override fun exit() {
        destroy()
    }

    override fun installZip(zipPath: String?, autoBackup: Boolean): String {
        if (zipPath.isNullOrBlank()) return "ERR:Path file kosong."
        val zipFile = File(zipPath)
        if (!zipFile.exists()) return "ERR:File ZIP tidak ditemukan."

        if (!mlbbAssetsDir.exists()) {
            mlbbAssetsDir.mkdirs()
        }

        var count = 0
        return try {
            val canonicalDest = mlbbAssetsDir.canonicalPath
            ZipInputStream(BufferedInputStream(FileInputStream(zipFile))).use { zis ->
                var entry = zis.nextEntry
                val buffer = ByteArray(8192)
                while (entry != null) {
                    val cleanPath = normalizeEntryPath(entry.name)
                    if (!entry.isDirectory && cleanPath.isNotEmpty() && !cleanPath.startsWith("__MACOSX")) {
                        val targetFile = File(mlbbAssetsDir, cleanPath)
                        if (!targetFile.canonicalPath.startsWith(canonicalDest)) {
                            entry = zis.nextEntry
                            continue
                        }

                        if (autoBackup && targetFile.exists()) {
                            val backupFile = File(backupDir, cleanPath)
                            if (!backupFile.exists()) {
                                backupFile.parentFile?.mkdirs()
                                targetFile.copyTo(backupFile, overwrite = false)
                            }
                        }

                        targetFile.parentFile?.mkdirs()
                        FileOutputStream(targetFile).use { fos ->
                            var len: Int
                            while (zis.read(buffer).also { len = it } > 0) {
                                fos.write(buffer, 0, len)
                            }
                        }
                        count++
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            if (count == 0) {
                "ERR:Tidak ada file yang diekstrak dari ZIP."
            } else {
                "OK:Berhasil memasang $count file ke MLBB."
            }
        } catch (e: Exception) {
            "ERR:Gagal pasang (${e.message})"
        }
    }

    override fun restoreBackup(): String {
        if (!backupDir.exists() || backupDir.listFiles().isNullOrEmpty()) {
            return "ERR:Belum ada file backup."
        }
        var count = 0
        return try {
            backupDir.walkTopDown().forEach { file ->
                if (file.isFile) {
                    val rel = file.relativeTo(backupDir).path
                    val target = File(mlbbAssetsDir, rel)
                    target.parentFile?.mkdirs()
                    file.copyTo(target, overwrite = true)
                    count++
                }
            }
            backupDir.deleteRecursively()
            "OK:Berhasil restore $count file asli."
        } catch (e: Exception) {
            "ERR:Gagal restore (${e.message})"
        }
    }

    override fun clearCache(): String {
        return try {
            var deleted = false
            if (mlbbCacheDir.exists()) {
                mlbbCacheDir.deleteRecursively()
                mlbbCacheDir.mkdirs()
                deleted = true
            }
            val assetsCache = File(mlbbAssetsDir, "Cache")
            if (assetsCache.exists()) {
                assetsCache.deleteRecursively()
                deleted = true
            }
            if (deleted) "OK:Cache MLBB berhasil dibersihkan." else "OK:Cache sudah bersih."
        } catch (e: Exception) {
            "ERR:Gagal hapus cache (${e.message})"
        }
    }

    private fun normalizeEntryPath(raw: String): String {
        val normalized = raw.replace("\\", "/").trimStart('/')
        val dragonMarker = "dragon2017/assets/"
        val idxDragon = normalized.indexOf(dragonMarker, ignoreCase = true)
        if (idxDragon >= 0) {
            return normalized.substring(idxDragon + dragonMarker.length)
        }
        val assetsMarker = "assets/"
        if (normalized.startsWith(assetsMarker, ignoreCase = true)) {
            return normalized.substring(assetsMarker.length)
        }
        return normalized
    }
}
