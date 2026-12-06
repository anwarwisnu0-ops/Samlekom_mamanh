package com.example.gamerunner

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.Settings
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import java.io.File
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    companion object {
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
            val realFile = resolveRealStorageFile(uri)
            if (realFile != null && realFile.exists()) {
                selectedExeFile = realFile
                appendLog("Game dipilih: ${realFile.name}")
                appendLog("Folder game: ${realFile.parent}")
            } else {
                appendLog("Error: Pilih file .exe melalui menu Penyimpanan Internal (bukan dari tab Terbaru/Unduhan).")
            }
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
        requestStoragePermissionIfNeeded()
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

    private fun requestStoragePermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                appendLog("Mohon aktifkan izin Akses Semua File untuk membaca folder game.")
                val intent = Intent(
                    Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                    Uri.parse("package:$packageName")
                )
                startActivity(intent)
            }
        } else {
            ActivityCompat.requestPermissions(
                this,
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE),
                100
            )
        }
    }

    private fun resolveRealStorageFile(uri: Uri): File? {
        if (DocumentsContract.isDocumentUri(this, uri) &&
            uri.authority == "com.android.externalstorage.documents"
        ) {
            val docId = DocumentsContract.getDocumentId(uri)
            val parts = docId.split(":")
            if (parts.size == 2 && parts[0].equals("primary", ignoreCase = true)) {
                return File(Environment.getExternalStorageDirectory(), parts[1])
            }
        }
        return null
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
                    val missing = containerManager.missingComponents().joinToString(", ")
                    tvStatus.text = "$bridgeInfo | Gagal: $missing"
                    appendLog("Komponen belum ditemukan: $missing")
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
        val containerExePath = "/mnt/game/${exe.name}"

        appendLog("Membuka Termux:X11 & menjalankan $containerExePath...")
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
                exePath = containerExePath,
                workDir = exe.parent ?: filesDir.absolutePath,
                dxWrapper = wrapper,
                graphicsDriver = driver,
                callback = object : NativeBridge.LogCallback {
                    override fun onNativeLog(line: String) {
                        runOnUiThread { tvLog.append(line) }
                    }
                }
            )
            runOnUiThread {
                appendLog("Proses selesai dengan kode keluar: $code")
            }
        }
    }

    private fun appendLog(msg: String) {
        tvLog.append("$msg\n")
    }
}
