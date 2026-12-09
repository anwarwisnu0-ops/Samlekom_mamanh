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
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.Spinner
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    companion object {
        private const val RUNTIME_URL =
            "https://github.com/anwarwisnu0-ops/Samlekom_mamanh/releases/download/v1.0-runtime%2C/rootfs.tar.xz"
        private const val PREFS_NAME = "game_runner_prefs"
        private const val KEY_SAVED_GAMES = "saved_games_paths"
        private const val KEY_DRIVER_POS = "driver_pos"
        private const val KEY_WRAPPER_POS = "wrapper_pos"
        private const val KEY_RES_POS = "res_pos"
        private const val KEY_SHOW_FPS = "show_fps"
        private const val MAX_LOG_CHARS = 12000
    }

    private lateinit var containerManager: ContainerManager
    private lateinit var tvStatus: TextView
    private lateinit var tvLog: TextView
    private lateinit var spDriver: Spinner
    private lateinit var spDxWrapper: Spinner
    private lateinit var spResolution: Spinner
    private lateinit var spSavedGames: Spinner
    private lateinit var cbFpsHud: CheckBox
    private lateinit var btnLaunch: Button
    private lateinit var btnResetRuntime: Button
    private lateinit var virtualGamepad: VirtualGamepadView

    private val savedGamePaths = mutableListOf<String>()
    private var selectedExeFile: File? = null
    private var isBusy = false
    private val executor = Executors.newSingleThreadExecutor()

    private val pickExeLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            val realFile = resolveRealStorageFile(uri)
            if (realFile != null && realFile.exists()) {
                selectedExeFile = realFile
                saveGameToHistory(realFile.absolutePath)
                appendLog("Game dipilih: ${realFile.name}\n")
                appendLog("Folder game: ${realFile.parent}\n")
            } else {
                appendLog("Error: Pilih file .exe melalui menu Penyimpanan Internal (bukan dari tab Terbaru/Unduhan).\n")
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
        spResolution = findViewById(R.id.spResolution)
        spSavedGames = findViewById(R.id.spSavedGames)
        cbFpsHud = findViewById(R.id.cbFpsHud)
        btnLaunch = findViewById(R.id.btnLaunch)
        btnResetRuntime = findViewById(R.id.btnResetRuntime)
        virtualGamepad = findViewById(R.id.virtualGamepad)

        containerManager = ContainerManager(this).apply { ensureDirectories() }

        setupSpinners()
        loadSavedGames()
        requestStoragePermissionIfNeeded()
        checkNativeAndRuntime()

        findViewById<Button>(R.id.btnPickExe).setOnClickListener {
            pickExeLauncher.launch(arrayOf("application/octet-stream", "*/*"))
        }

        btnLaunch.setOnClickListener {
            if (!isBusy) launchSelectedGame()
        }

        findViewById<Button>(R.id.btnToggleControls).setOnClickListener {
            virtualGamepad.visibility =
                if (virtualGamepad.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }

        btnResetRuntime.setOnClickListener {
            if (isBusy) return@setOnClickListener
            setBusy(true)
            appendLog("Menghapus runtime lama dan mengunduh ulang...\n")
            executor.execute {
                containerManager.resetRuntime()
                runOnUiThread {
                    setBusy(false)
                    checkNativeAndRuntime()
                }
            }
        }

        btnResetRuntime.setOnLongClickListener {
            if (isBusy) return@setOnLongClickListener true
            setBusy(true)
            appendLog("Membersihkan prefix .wine saja (hemat kuota)...\n")
            executor.execute {
                val winePrefix = File(containerManager.rootfsDir, "root/.wine")
                if (winePrefix.exists()) {
                    winePrefix.deleteRecursively()
                }
                runOnUiThread {
                    setBusy(false)
                    appendLog("Prefix .wine berhasil dibersihkan. Siap dibuat ulang saat launch.\n")
                }
            }
            true
        }

        virtualGamepad.onButtonPressed = { btn ->
            appendLog("Input tombol virtual: $btn\n")
        }
    }

    private fun setBusy(busy: Boolean) {
        isBusy = busy
        btnLaunch.isEnabled = !busy
        btnResetRuntime.isEnabled = !busy
    }

    private fun setupSpinners() {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val drivers = listOf("Turnip (Snapdragon)", "Vortek (Universal)", "VirGL")
        val wrappers = listOf("DXVK", "WineD3D", "VKD3D")
        val resolutions = listOf("1280x720", "800x600", "1920x1080", "Native")

        spDriver.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, drivers)
        spDxWrapper.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, wrappers)
        spResolution.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, resolutions)

        spDriver.setSelection(prefs.getInt(KEY_DRIVER_POS, 0).coerceIn(0, drivers.lastIndex))
        spDxWrapper.setSelection(prefs.getInt(KEY_WRAPPER_POS, 0).coerceIn(0, wrappers.lastIndex))
        spResolution.setSelection(prefs.getInt(KEY_RES_POS, 0).coerceIn(0, resolutions.lastIndex))
        cbFpsHud.isChecked = prefs.getBoolean(KEY_SHOW_FPS, false)

        val saveSelection = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                prefs.edit()
                    .putInt(KEY_DRIVER_POS, spDriver.selectedItemPosition)
                    .putInt(KEY_WRAPPER_POS, spDxWrapper.selectedItemPosition)
                    .putInt(KEY_RES_POS, spResolution.selectedItemPosition)
                    .apply()
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        spDriver.onItemSelectedListener = saveSelection
        spDxWrapper.onItemSelectedListener = saveSelection
        spResolution.onItemSelectedListener = saveSelection
        cbFpsHud.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean(KEY_SHOW_FPS, isChecked).apply()
        }
    }

    private fun loadSavedGames(selectPath: String? = null) {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val rawSet = prefs.getStringSet(KEY_SAVED_GAMES, emptySet()) ?: emptySet()
        savedGamePaths.clear()
        savedGamePaths.addAll(rawSet.filter { File(it).exists() })

        val labels = if (savedGamePaths.isEmpty()) {
            listOf("Belum ada game tersimpan")
        } else {
            savedGamePaths.map { File(it).name }
        }

        spSavedGames.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        spSavedGames.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                if (savedGamePaths.isNotEmpty() && position in savedGamePaths.indices) {
                    selectedExeFile = File(savedGamePaths[position])
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        if (selectPath != null) {
            val idx = savedGamePaths.indexOf(selectPath)
            if (idx >= 0) spSavedGames.setSelection(idx)
        }
    }

    private fun saveGameToHistory(path: String) {
        val prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
        val updated = (prefs.getStringSet(KEY_SAVED_GAMES, emptySet()) ?: emptySet()).toMutableSet()
        updated.add(path)
        prefs.edit().putStringSet(KEY_SAVED_GAMES, updated).apply()
        loadSavedGames(selectPath = path)
    }

    private fun requestStoragePermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                appendLog("Mohon aktifkan izin Akses Semua File untuk membaca folder game.\n")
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

    private fun checkNativeAndRuntime() {
        val bridgeInfo = NativeBridge.getRuntimeInfo()
        if (containerManager.isRuntimeReady()) {
            tvStatus.text = "$bridgeInfo | Runtime siap"
            return
        }

        setBusy(true)
        tvStatus.text = "$bridgeInfo | Menyiapkan runtime..."
        executor.execute {
            val success = containerManager.downloadAndExtractRuntime(
                downloadUrl = RUNTIME_URL,
                onStatus = { status ->
                    runOnUiThread {
                        tvStatus.text = status
                        appendLog("$status\n")
                    }
                },
                onProgress = { percent ->
                    runOnUiThread {
                        tvStatus.text = "Mengunduh runtime: $percent%"
                    }
                }
            )
            runOnUiThread {
                setBusy(false)
                if (success && containerManager.isRuntimeReady()) {
                    tvStatus.text = "$bridgeInfo | Runtime siap"
                } else {
                    val missing = containerManager.missingComponents().joinToString(", ")
                    tvStatus.text = "$bridgeInfo | Gagal: $missing"
                    appendLog("Komponen belum ditemukan: $missing\n")
                }
            }
        }
    }

    private fun isX11ServerReady(): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress("127.0.0.1", 6000), 600)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun launchSelectedGame() {
        val exe = selectedExeFile
        if (exe == null || !exe.exists()) {
            appendLog("Error: Pilih file .exe terlebih dahulu.\n")
            return
        }
        if (!containerManager.isRuntimeReady()) {
            appendLog("Error: Runtime belum siap di ${containerManager.runtimeDir.absolutePath}\n")
            return
        }

        setBusy(true)
        val loaderFile = File(applicationInfo.nativeLibraryDir, "libproot-loader.so")
        val prootTmp = File(cacheDir, "proot-tmp").apply { mkdirs() }
        val driver = spDriver.selectedItem.toString()
        val wrapper = spDxWrapper.selectedItem.toString()
        val resolution = spResolution.selectedItem.toString()
        val showFps = cbFpsHud.isChecked
        val containerExePath = "/mnt/game/${exe.name}"

        appendLog("Membuka Termux:X11 & menjalankan $containerExePath ($driver / $wrapper / $resolution)...\n")
        val x11Intent = packageManager.getLaunchIntentForPackage("com.termux.x11")
        if (x11Intent != null) {
            startActivity(x11Intent)
        } else {
            appendLog("Info: Pasang aplikasi Termux:X11 di HP agar layar game tampil.\n")
        }

        executor.execute {
            if (x11Intent != null) {
                Thread.sleep(1500)
            }
            if (!isX11ServerReady()) {
                runOnUiThread {
                    setBusy(false)
                    appendLog("Error: Server Termux:X11 (:0) belum aktif di 127.0.0.1:6000.\n")
                    appendLog("Buka Termux lalu jalankan: termux-x11 :0 -listen tcp &\n")
                }
                return@execute
            }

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
                showFps = showFps,
                resolution = resolution,
                callback = object : NativeBridge.LogCallback {
                    override fun onNativeLog(line: String) {
                        runOnUiThread { appendLog(line) }
                    }
                }
            )
            runOnUiThread {
                setBusy(false)
                appendLog("Proses selesai dengan kode keluar: $code\n")
            }
        }
    }

    private fun appendLog(msg: String) {
        tvLog.append(msg)
        val len = tvLog.text.length
        if (len > MAX_LOG_CHARS) {
            val editable = tvLog.editableText
            if (editable != null) {
                editable.delete(0, len - 8000)
            } else {
                tvLog.text = tvLog.text.toString().takeLast(8000)
            }
        }
    }
}
