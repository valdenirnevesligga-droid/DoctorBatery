package com.bateriadoctor

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.bateriadoctor.data.AppDb
import com.bateriadoctor.data.BatteryReader
import com.bateriadoctor.data.Config
import com.bateriadoctor.data.RankRow
import com.bateriadoctor.data.SampleEntity
import com.bateriadoctor.data.SessionEntity
import com.bateriadoctor.data.Settings
import com.bateriadoctor.data.SettingsStore
import com.bateriadoctor.data.Snapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val reader = BatteryReader(app)
    private val dao = AppDb.get(app).dao()
    private val store = SettingsStore(app)

    /**
     * Leituras ao vivo. É um Flow "frio": só roda enquanto a tela está visível
     * (a interface coleta com ciclo de vida), então não gasta bateria com o app fechado.
     */
    val live: Flow<Snapshot?> = flow<Snapshot?> {
        while (true) {
            emit(reader.read())
            delay(Config.UI_INTERVAL_MS)
        }
    }.flowOn(Dispatchers.Default)

    val settings: StateFlow<Settings> =
        store.flow.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Settings())

    val sessions: StateFlow<List<SessionEntity>> =
        dao.chargeSessions().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val ranking: StateFlow<List<RankRow>> =
        dao.ranking().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Consumo médio em %/hora nas últimas descargas registradas (null se não houver dados). */
    val consumptionPctPerHour: StateFlow<Double?> = dao.dischargeSessions().map { list ->
        val hours = list.sumOf { (it.endMs - it.startMs) / 3_600_000.0 }
        val drop = list.sumOf { (it.startPct - it.endPct).toDouble() }
        if (list.isEmpty() || hours <= 0.0) null else drop / hours
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val selectedId = MutableStateFlow<Long?>(null)

    @OptIn(ExperimentalCoroutinesApi::class)
    val selectedSamples: StateFlow<List<SampleEntity>> = selectedId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList<SampleEntity>()) else dao.samples(id)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun toggleSelected(id: Long) {
        selectedId.value = if (selectedId.value == id) null else id
    }

    fun setNickname(id: Long, nickname: String) {
        viewModelScope.launch { dao.setNickname(id, nickname.trim().ifBlank { null }) }
    }

    fun updateSettings(change: (Settings) -> Settings) {
        viewModelScope.launch { store.save(change(store.current())) }
    }

    fun clearHistory() {
        viewModelScope.launch {
            dao.clearSamples()
            dao.clearBandStats()
            dao.clearSessions()
            selectedId.value = null
        }
    }

    /** CSV em formato brasileiro: separador ";" e vírgula decimal, para abrir direto no Excel. */
    suspend fun buildCsv(): String = withContext(Dispatchers.IO) {
        val br = Locale("pt", "BR")
        val dateFmt = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", br)
        fun n(v: Double?) = v?.let { String.format(br, "%.2f", it) } ?: ""
        val sb = StringBuilder()
        sb.append("inicio;fim;fonte;pct_inicial;pct_final;potencia_media_w;potencia_max_w;")
        sb.append("tensao_media_v;corrente_media_ma;temp_max_c;apelido;suspeito\n")
        for (s in dao.allChargeSessions()) {
            sb.append(dateFmt.format(Date(s.startMs))).append(';')
            sb.append(dateFmt.format(Date(s.endMs))).append(';')
            sb.append(s.source).append(';')
            sb.append(s.startPct).append(';').append(s.endPct).append(';')
            sb.append(n(s.avgW)).append(';').append(n(s.maxW)).append(';')
            sb.append(n(s.avgV)).append(';').append(n(s.avgMa)).append(';')
            sb.append(n(s.maxTempC)).append(';')
            sb.append((s.nickname ?: "").replace(";", ",")).append(';')
            sb.append(if (s.suspect) "sim" else "nao").append('\n')
        }
        sb.toString()
    }
}
