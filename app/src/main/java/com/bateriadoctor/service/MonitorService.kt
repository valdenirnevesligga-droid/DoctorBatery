package com.bateriadoctor.service

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.bateriadoctor.data.AppDb
import com.bateriadoctor.data.AppState
import com.bateriadoctor.data.BatteryReader
import com.bateriadoctor.data.ChargeState
import com.bateriadoctor.data.Config
import com.bateriadoctor.data.Settings
import com.bateriadoctor.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Serviço em primeiro plano que registra os carregamentos.
 *
 * Como não gastar bateria à toa:
 *  - lê só a cada 5 s (e não a cada segundo);
 *  - usa a corrotina em Dispatchers.Default, sem WakeLock: quando a tela apaga o aparelho
 *    pode dormir e o serviço apenas retoma a leitura ao acordar;
 *  - se desliga sozinho 2 min depois de desconectar o carregador (a menos que o
 *    "monitoramento contínuo" esteja ligado nos ajustes).
 */
class MonitorService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private lateinit var notifier: Notifier

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (job == null) start()
        // NOT_STICKY: o Android 12+ não deixa reiniciar serviço em primeiro plano em segundo plano.
        return START_NOT_STICKY
    }

    private fun start() {
        notifier = Notifier(this)
        val notification = notifier.monitorNotification("Monitorando a bateria")
        if (android.os.Build.VERSION.SDK_INT >= 34) {
            ServiceCompat.startForeground(
                this, Notifier.MONITOR_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(Notifier.MONITOR_ID, notification)
        }
        AppState.serviceRunning.value = true

        job = scope.launch {
            val app = applicationContext
            val reader = BatteryReader(app)
            val store = SettingsStore(app)
            val tracker = SessionTracker(AppDb.get(app).dao(), notifier)
            var lastSettings = Settings()
            var idleSince = 0L
            var autoStop = false

            try {
                while (isActive) {
                    lastSettings = store.current()
                    val s = reader.read()
                    tracker.onSnapshot(s, lastSettings)
                    notifier.updateMonitor(statusText(s.state, s.pct, s.watts))

                    val busy = s.state == ChargeState.CHARGING || lastSettings.continuous
                    if (busy) {
                        idleSince = 0L
                    } else {
                        if (idleSince == 0L) idleSince = s.timeMs
                        if (s.timeMs - idleSince > Config.IDLE_STOP_MS) {
                            autoStop = true
                            break
                        }
                    }
                    delay(Config.SAMPLE_INTERVAL_MS)
                }
            } finally {
                // Salva a sessão que estiver aberta, mesmo se o serviço for cancelado.
                withContext(NonCancellable) { tracker.flush(lastSettings) }
                if (autoStop) stopSelf()
            }
        }
    }

    private fun statusText(state: ChargeState, pct: Int, watts: Double?): String {
        val w = watts?.let { String.format(Locale("pt", "BR"), "%.1f W", it) }
        return if (state == ChargeState.CHARGING && w != null) "Carregando · $pct% · $w" else "${state.label} · $pct%"
    }

    override fun onDestroy() {
        AppState.serviceRunning.value = false
        scope.cancel()
        super.onDestroy()
    }
}
