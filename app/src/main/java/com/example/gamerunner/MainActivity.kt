package com.example.gamerunner

import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import java.io.File
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    companion object {
        // Ganti dengan link rootfs.tar.xz dari menu Releases GitHub kamu
        private const val RUNTIME_URL = 
            "https://github.com/anwarwisnu0-ops/Samlekom_mamanh/releases/download/v1.0-runtime%2C/rootfs.tar.xz"
    }

    private lateinit var containerManager: ContainerManager
    private lateinit var tvStatus: TextView
    private lateinit var tvLog: TextView
    private lateinit var spDriver: Spinner
    private lateinit var spDxWrapper: Spinner
    private lateinit var virtualGamepad: VirtualGamepadView

    private var selectedExeFile: File? = null
    private val executor = Executors.newSingleThreadExecutor()

    private val pickExeLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val imported = copyUriToCache(uri)
            selectedExeFile = imported
            appendLog("File dipilih: ${imported.name}")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvStatus = findViewById(R.id.tvStatus)
        tvLog = findViewById(R.id.tvLog)
        spDriver = findViewById(R.id.spDriver)
        spDxWrapper = findViewById(R.id.spDxWrapper)
        virtualGamepad = findViewById(R.id.virtualGamepad)

        containerManager = ContainerManager(this).apply { ensureDirectories() }

        setupSpinners()
        checkNativeAndRuntime()

        findViewById<Button>(R.id.btnPickExe).setOnClickListener {
            pickExeLauncher.launch(arrayOf("application/octet-stream", "*/*"))
        }

        findViewById<Button>(R.id.btnLaunch).setOnClickListener {
            launchSelectedGame()
        }

        findViewById<Button>(R.id.btnToggleControls).setOnClickListener {
            virtualGamepad.visibility =
                if (virtualGamepad.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

        virtualGamepad.onButtonPressed = { btn ->
            appendLog("Input tombol virtual: $btn")
        }
    }

    private fun setupSpinners() {
        val drivers = listOf("Turnip (Snapdragon)", "Vortek (Universal)", "VirGL")
        val wrappers = listOf("DXVK", "WineD3D", "VKD3D")
        spDriver.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, drivers)
        spDxWrapper.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, wrappers)
    }

    private fun checkNativeAndRuntime() {
        val bridgeInfo = NativeBridge.getRuntimeInfo()
        if (containerManager.isRuntimeReady()) {
            tvStatus.text = "$bridgeInfo | Runtime siap"
            return
        }

        if (RUNTIME_URL.contains("USERNAME/REPO")) {
            val missing = containerManager.missingComponents().joinToString(", ")
            tvStatus.text = "$bridgeInfo | Menunggu runtime: $missing"
            appendLog("Isi RUNTIME_URL di MainActivity.kt untuk unduh otomatis.")
            return
        }

        // Jalankan unduh & ekstrak di background thread agar aplikasi tidak macet
        tvStatus.text = "$bridgeInfo | Menyiapkan runtime..."
        executor.execute {
            val success = containerManager.downloadAndExtractRuntime(
                downloadUrl = RUNTIME_URL,
                onStatus = { status ->
                    runOnUiThread {
                        tvStatus.text = status
                        appendLog(status)
                    }
                },
                onProgress = { percent ->
                    runOnUiThread {
                        tvStatus.text = "Mengunduh runtime: $percent%"
                    }
                }
            )
            runOnUiThread {
                if (success && containerManager.isRuntimeReady()) {
                    tvStatus.text = "$bridgeInfo | Runtime siap"
                } else {
                    tvStatus.text = "$bridgeInfo | Gagal menyiapkan runtime"
                }
            }
        }
    }

        private fun launchSelectedGame() {
        val exe = selectedExeFile
        if (exe == null || !exe.exists()) {
            appendLog("Error: Pilih file .exe terlebih dahulu.")
            return
        }
        if (!containerManager.isRuntimeReady()) {
            appendLog("Error: Runtime belum siap di ${containerManager.runtimeDir.absolutePath}")
            return
        }

        val loaderFile = File(applicationInfo.nativeLibraryDir, "libproot-loader.so")
        val prootTmp = File(cacheDir, "proot-tmp").apply { mkdirs() }
        val driver = spDriver.selectedItem.toString()
        val wrapper = spDxWrapper.selectedItem.toString()

        appendLog("Membuka Termux:X11 & menjalankan ${exe.name}...")
        packageManager.getLaunchIntentForPackage("com.termux.x11")?.let {
            startActivity(it)
        } ?: appendLog("Info: Pasang aplikasi Termux:X11 di HP agar layar game tampil.")

        executor.execute {
            val code = NativeBridge.launchWithRuntime(
                prootPath = containerManager.prootFile.absolutePath,
                prootLoaderPath = loaderFile.absolutePath,
                prootTmpDir = prootTmp.absolutePath,
                rootfsDir = containerManager.rootfsDir.absolutePath,
                box64Path = containerManager.box64File.absolutePath,
                winePath = containerManager.wineFile.absolutePath,
                exePath = exe.absolutePath,
                workDir = exe.parent ?: filesDir.absolutePath,
                dxWrapper = wrapper,
                graphicsDriver = driver
            )
            runOnUiThread {
                appendLog("Proses selesai dengan kode keluar: $code")
            }
        }
    }

    private fun copyUriToCache(uri: Uri): File {
        val target = File(cacheDir, "selected_game.exe")
        contentResolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
        return target
    }

    private fun appendLog(msg: String) {
        tvLog.append("$msg\n")
    }
}
