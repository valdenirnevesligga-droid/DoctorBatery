package com.bateriadoctor

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.bateriadoctor.data.BatteryReader
import com.bateriadoctor.data.ChargeState
import com.bateriadoctor.data.SettingsStore
import com.bateriadoctor.service.MonitorService
import com.bateriadoctor.ui.AppRoot
import com.bateriadoctor.ui.BateriaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* sem ação: o app funciona sem */ }

    // Abre o seletor "Salvar como…" do Android, sem precisar de permissão de armazenamento.
    private val createCsv =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            if (uri != null) {
                lifecycleScope.launch {
                    val text = vm.buildCsv()
                    withContext(Dispatchers.IO) {
                        contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    }
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        askNotificationPermission()

        setContent {
            BateriaTheme {
                AppRoot(
                    vm = vm,
                    onExport = { createCsv.launch("bateria-historico.csv") },
                    onStartService = { startMonitor() },
                    onStopService = { stopService(Intent(this, MonitorService::class.java)) },
                )
            }
        }
    }

    override fun onStart() {
        super.onStart()
        // Com o app aberto (em primeiro plano) o Android permite iniciar o serviço.
        // Liga sozinho se já estiver carregando ou se o monitoramento contínuo estiver ativo.
        lifecycleScope.launch {
            val charging = withContext(Dispatchers.Default) {
                runCatching { BatteryReader(applicationContext).read().state == ChargeState.CHARGING }
                    .getOrDefault(false)
            }
            val continuous = SettingsStore(applicationContext).current().continuous
            if (charging || continuous) startMonitor()
        }
    }

    private fun startMonitor() {
        runCatching {
            ContextCompat.startForegroundService(this, Intent(this, MonitorService::class.java))
        }
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
