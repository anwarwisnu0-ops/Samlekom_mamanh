package com.example.gamerunner

object NativeBridge {
    init {
        System.loadLibrary("game_runner")
    }

    interface LogCallback {
        fun onNativeLog(line: String)
    }

    external fun getRuntimeInfo(): String

    external fun launchWithRuntime(
        prootPath: String,
        prootLoaderPath: String,
        prootTmpDir: String,
        rootfsDir: String,
        box64Path: String,
        winePath: String,
        exePath: String,
        workDir: String,
        dxWrapper: String,
        graphicsDriver: String,
        showFps: Boolean,
        resolution: String,
        callback: LogCallback
    ): Int
}
