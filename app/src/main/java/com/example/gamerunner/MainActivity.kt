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
        val missing = containerManager.missingComponents()
        tvStatus.text = if (missing.isEmpty()) {
            "$bridgeInfo | Runtime siap"
        } else {
            "$bridgeInfo | Menunggu runtime: ${missing.joinToString(", ")}"
        }
        appendLog("Direktori runtime: ${containerManager.runtimeDir.absolutePath}")
    }

    private fun launchSelectedGame() {
        val exe = selectedExeFile
        if (exe == null || !exe.exists()) {
            appendLog("Error: Pilih file .exe terlebih dahulu.")
            return
        }
        if (!containerManager.isRuntimeReady()) {
            appendLog("Error: Biner runtime belum terpasang di ${containerManager.runtimeDir.absolutePath}")
            return
        }

        val driver = spDriver.selectedItem.toString()
        val wrapper = spDxWrapper.selectedItem.toString()
        appendLog("Menjalankan ${exe.name} dengan $driver & $wrapper...")

        executor.execute {
            val code = NativeBridge.launchWithRuntime(
                prootPath = containerManager.prootFile.absolutePath,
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
