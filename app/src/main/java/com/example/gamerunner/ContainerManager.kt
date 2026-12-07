package com.example.gamerunner

import android.os.Environment
import android.content.Context
import android.system.Os
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

class ContainerManager(private val context: Context) {

    val runtimeDir: File = File(context.filesDir, "runtime")
    val rootfsDir: File = File(runtimeDir, "rootfs")
    val prootFile: File = File(context.applicationInfo.nativeLibraryDir, "libproot.so")
    val box64File: File = File(rootfsDir, "usr/local/bin/box64")
    val wineFile: File
        get() {
            val w64 = File(rootfsDir, "opt/wine/bin/wine64")
            return if (w64.exists()) w64 else File(rootfsDir, "opt/wine/bin/wine")
        }

    fun ensureDirectories() {
        runtimeDir.mkdirs()
        rootfsDir.mkdirs()
        File(runtimeDir, "bin").mkdirs()
    }
    fun resetRuntime() {
        if (rootfsDir.exists()) {
            rootfsDir.deleteRecursively()
        }
        ensureDirectories()
    }
    
    fun isRuntimeReady(): Boolean {
        return prootFile.exists() && box64File.exists() && wineFile.exists()
    }

    fun missingComponents(): List<String> {
        val missing = mutableListOf<String>()
        if (!prootFile.exists()) missing.add("bin/proot")
        if (!box64File.exists()) missing.add("rootfs/usr/local/bin/box64")
        if (!wineFile.exists()) missing.add("rootfs/opt/wine/bin/wine64")
        return missing
    }

    /**
     * Unduh dan ekstrak rootfs.tar.xz dari URL ke folder runtime.
     * Wajib dipanggil dari background thread (bukan UI thread).
     */
        fun downloadAndExtractRuntime(
        downloadUrl: String,
        onStatus: (String) -> Unit,
        onProgress: (Int) -> Unit
    ): Boolean {
        ensureDirectories()
        val downloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val savedArchive = File(downloadDir, "GameRunner_rootfs.tar.xz")
        val existingManual = File(downloadDir, "rootfs.tar.xz")

        val localFile = when {
            savedArchive.exists() && savedArchive.canRead() && savedArchive.length() > 10_000_000L -> savedArchive
            existingManual.exists() && existingManual.canRead() && existingManual.length() > 10_000_000L -> existingManual
            else -> null
        }

        return try {
            val targetArchive = if (localFile != null) {
                onStatus("Memakai rootfs lokal (hemat kuota)...")
                localFile
            } else {
                val dest = if (downloadDir.canWrite()) savedArchive else File(context.cacheDir, "rootfs_download.tar.xz")
                onStatus("Mengunduh runtime...")
                val url = URL(downloadUrl)
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 30000
                    instanceFollowRedirects = true
                }
                conn.connect()

                if (conn.responseCode !in 200..299) {
                    onStatus("Gagal mengunduh: HTTP ${conn.responseCode}")
                    return false
                }

                val totalBytes = conn.contentLengthLong
                var downloaded = 0L

                conn.inputStream.use { input ->
                    FileOutputStream(dest).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0) {
                                onProgress(((downloaded * 100) / totalBytes).toInt())
                            }
                        }
                    }
                }
                dest
            }

            onStatus("Mengekstrak rootfs.tar.xz...")
            extractTarXz(targetArchive, rootfsDir)

            onStatus("Ekstraksi selesai.")
            true
        } catch (e: Exception) {
            onStatus("Error runtime: ${e.message}")
            false
        }
    }

    

    private fun extractTarXz(archiveFile: File, destDir: File) {
        val canonicalDest = destDir.canonicalPath
        FileInputStream(archiveFile).use { fis ->
            BufferedInputStream(fis).use { bis ->
                XZCompressorInputStream(bis).use { xzis ->
                    TarArchiveInputStream(xzis).use { tais ->
                        var entry: TarArchiveEntry? = tais.nextEntry
                        val buffer = ByteArray(16 * 1024)

                        while (entry != null) {
                            val outFile = File(destDir, entry.name)
                            if (!outFile.canonicalPath.startsWith(canonicalDest)) {
                                throw SecurityException("Jalur arsip tidak valid: ${entry.name}")
                            }

                            when {
                                entry.isDirectory -> outFile.mkdirs()
                                                                entry.isLink -> {
                                    outFile.parentFile?.mkdirs()
                                    outFile.delete()
                                    val target = File(destDir, entry.linkName)
                                    if (target.exists()) {
                                        try {
                                            Os.link(target.absolutePath, outFile.absolutePath)
                                        } catch (_: Exception) {
                                            target.copyTo(outFile, overwrite = true)
                                        }
                                    }
                                }

                                entry.isSymbolicLink -> {
                                    outFile.parentFile?.mkdirs()
                                    outFile.delete()
                                    Os.symlink(entry.linkName, outFile.absolutePath)
                                }
                                else -> {
                                    outFile.delete()
                                    outFile.parentFile?.mkdirs()
                                    FileOutputStream(outFile).use { fos ->
                                        var len: Int
                                        while (tais.read(buffer).also { len = it } != -1) {
                                            fos.write(buffer, 0, len)
                                        }
                                    }
                                    if (entry.mode != 0) {
                                        Os.chmod(outFile.absolutePath, entry.mode and 0b111111111)
                                    }
                                }
                            }
                            entry = tais.nextEntry
                        }
                    }
                }
            }
        }
    }
}
