package com.example.gamerunner

import android.content.Context
import java.io.File

class ContainerManager(private val context: Context) {

    val runtimeDir: File = File(context.filesDir, "runtime")
    val rootfsDir: File = File(runtimeDir, "rootfs")
    val prootFile: File = File(runtimeDir, "bin/proot")
    val box64File: File = File(rootfsDir, "usr/local/bin/box64")
    val wineFile: File = File(rootfsDir, "opt/wine/bin/wine64")

    fun ensureDirectories() {
        runtimeDir.mkdirs()
        rootfsDir.mkdirs()
        File(runtimeDir, "bin").mkdirs()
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
}
