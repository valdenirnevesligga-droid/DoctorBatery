@file:OptIn(ExperimentalMaterial3Api::class)

package com.bateriadoctor.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bateriadoctor.MainViewModel
import com.bateriadoctor.data.AppState
import com.bateriadoctor.data.BatteryMath
import com.bateriadoctor.data.ChargeState
import com.bateriadoctor.data.SessionEntity
import com.bateriadoctor.data.Snapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val BR = Locale("pt", "BR")
private const val INDISPONIVEL = "indisponível neste aparelho"

private fun Double?.num(decimals: Int = 1, unit: String = ""): String =
    if (this == null) INDISPONIVEL else String.format(BR, "%.${decimals}f", this) + unit

private fun sourceLabel(name: String): String = when (name) {
    "AC" -> "Tomada (AC)"
    "USB" -> "USB"
    "WIRELESS" -> "Sem fio"
    "BATTERY" -> "Bateria"
    else -> "Outra"
}

private val TIPS = listOf(
    "Evite usar o celular em jogos enquanto carrega: o calor é o maior inimigo da bateria.",
    "Tire a capa grossa se o aparelho esquentar carregando.",
    "Manter entre 20% e 80% sempre que possível faz a bateria durar mais anos.",
    "Se um cabo entrega bem menos watts que outro no mesmo carregador, ele provavelmente é ruim.",
)

@Composable
fun AppRoot(
    vm: MainViewModel,
    onExport: () -> Unit,
    onStartService: () -> Unit,
    onStopService: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(0) }
    val snap = vm.live.collectAsStateWithLifecycle<Snapshot, Snapshot?>(null).value
    val history = remember { mutableStateListOf<Float>() }

    // Mantém os últimos ~2 minutos de potência para o gráfico do painel.
    LaunchedEffect(snap?.timeMs) {
        val w = snap?.watts
        if (snap != null && snap.state == ChargeState.CHARGING && w != null) {
            history.add(w.toFloat())
            if (history.size > 80) history.removeAt(0)
        } else if (snap != null && snap.state != ChargeState.CHARGING) {
            history.clear()
        }
    }

    val titles = listOf("Painel", "Histórico", "Saúde", "Ajustes")
    val glyphs = listOf("⚡", "📈", "❤", "⚙")

    Scaffold(
        bottomBar = {
            NavigationBar {
                titles.forEachIndexed { i, title ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Text(glyphs[i]) },
                        label = { Text(title) },
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when (tab) {
                0 -> DashboardScreen(snap, history, onStartService, onStopService)
                1 -> HistoryScreen(vm, onExport)
                2 -> HealthScreen(snap, vm)
                else -> SettingsScreen(vm)
            }
        }
    }
}

// ------------------------------------------------------------------ Painel

@Composable
private fun DashboardScreen(
    snap: Snapshot?,
    history: List<Float>,
    onStart: () -> Unit,
    onStop: () -> Unit,
) {
    val running = AppState.serviceRunning.collectAsStateWithLifecycle().value
    val alerts = AppState.alerts.collectAsStateWithLifecycle().value

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Bateria Doctor", style = MaterialTheme.typography.headlineSmall)

        if (snap == null) {
            Text("Lendo a bateria…")
            return@Column
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${snap.pct}%", style = MaterialTheme.typography.displaySmall)
                    Spacer(Modifier.padding(horizontal = 8.dp))
                    Text("${snap.state.label} · ${snap.source.label}", style = MaterialTheme.typography.titleMedium)
                }
                LinearProgressIndicator(progress = { snap.pct / 100f }, modifier = Modifier.fillMaxWidth())
            }
        }

        // Faixa estimada do carregamento
        val watts = snap.watts
        if (snap.state == ChargeState.CHARGING && watts != null) {
            val tier = BatteryMath.classify(watts)
            Card(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.padding(16.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text("Chegando na bateria", style = MaterialTheme.typography.labelMedium)
                        Text(watts.num(1, " W"), style = MaterialTheme.typography.headlineMedium)
                    }
                    Box(
                        Modifier.background(tierColor(tier), RoundedCornerShape(50)).padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text("Carregamento ${tier.label.lowercase(BR)}", color = Color.White, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                InfoRow("Tensão", snap.volts.num(2, " V"))
                InfoRow(
                    "Corrente",
                    snap.milliAmps?.let { ma ->
                        (ma / 1000.0).num(2, " A") + "  (" + ma.num(0, " mA") + ")"
                    } ?: INDISPONIVEL,
                )
                InfoRow("Potência", snap.watts.num(1, " W"))
                InfoRow("Temperatura", snap.tempC.num(1, " °C"))
                InfoRow("Tecnologia", snap.technology ?: INDISPONIVEL)
            }
        }

        if (history.size >= 2) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Potência nos últimos minutos", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    PowerChart(history.toList())
                }
            }
        }

        Card(
            Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        ) {
            Text(
                "Atenção: isto é uma ESTIMATIVA. O Android não deixa o app enxergar o cabo nem a " +
                    "especificação do carregador; só mede o que entra na bateria (que é um pouco menos " +
                    "que o rótulo do carregador). Compare um carregamento com outro para perceber cabos piores.",
                modifier = Modifier.padding(12.dp),
                style = MaterialTheme.typography.bodySmall,
            )
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Registro em segundo plano", style = MaterialTheme.typography.titleSmall)
                Text(
                    if (running) "Ligado: os carregamentos estão sendo gravados no histórico."
                    else "Desligado: abra o app com o carregador ligado, ou toque abaixo, para gravar o carregamento.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (running) OutlinedButton(onClick = onStop) { Text("Parar registro") }
                else Button(onClick = onStart) { Text("Iniciar registro") }
            }
        }

        if (alerts.isNotEmpty()) {
            val timeFmt = SimpleDateFormat("dd/MM HH:mm", BR)
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Alertas recentes", style = MaterialTheme.typography.titleSmall)
                    alerts.take(5).forEach { a ->
                        Column {
                            Text("${timeFmt.format(Date(a.timeMs))} · ${a.title}", style = MaterialTheme.typography.labelLarge)
                            Text(a.text, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Dicas", style = MaterialTheme.typography.titleSmall)
                TIPS.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

// ------------------------------------------------------------------ Histórico

@Composable
private fun HistoryScreen(vm: MainViewModel, onExport: () -> Unit) {
    val sessions = vm.sessions.collectAsStateWithLifecycle().value
    val ranking = vm.ranking.collectAsStateWithLifecycle().value
    val selected = vm.selectedId.collectAsStateWithLifecycle().value
    val samples = vm.selectedSamples.collectAsStateWithLifecycle().value

    var editing by remember { mutableStateOf<SessionEntity?>(null) }
    var nickText by remember { mutableStateOf("") }
    var confirmClear by remember { mutableStateOf(false) }
    val dateFmt = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", BR) }

    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Spacer(Modifier.height(8.dp))
            Text("Histórico de carregamentos", style = MaterialTheme.typography.headlineSmall)
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onExport, enabled = sessions.isNotEmpty()) { Text("Exportar CSV") }
                OutlinedButton(onClick = { confirmClear = true }, enabled = sessions.isNotEmpty()) { Text("Apagar tudo") }
            }
        }

        if (ranking.isNotEmpty()) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Ranking de cabos (potência média)", style = MaterialTheme.typography.titleSmall)
                        ranking.forEachIndexed { i, r ->
                            InfoRow("${i + 1}. ${r.nickname} (${r.n}x)", r.avgW.num(1, " W"))
                        }
                    }
                }
            }
        }

        if (sessions.isEmpty()) {
            item {
                Text(
                    "Nenhum carregamento gravado ainda. Conecte o carregador com o app aberto " +
                        "e deixe carregar por alguns minutos.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        items(sessions, key = { it.id }) { s ->
            val open = selected == s.id
            Card(
                Modifier.fillMaxWidth().clickable { vm.toggleSelected(s.id) },
                colors = if (s.suspect) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                else CardDefaults.cardColors(),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "${dateFmt.format(Date(s.startMs))} · ${sourceLabel(s.source)}",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text("${s.startPct}% → ${s.endPct}%  ·  média ${s.avgW.num(1, " W")}  ·  máx ${s.maxW.num(1, " W")}")
                    if (s.suspect) {
                        Text(
                            "⚠ Mais de 25% abaixo do seu melhor. Cabo, carregador ou tomada podem estar ruins.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            s.nickname?.let { "Apelido: $it" } ?: "Sem apelido",
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        TextButton(onClick = {
                            nickText = s.nickname ?: ""
                            editing = s
                        }) { Text("Apelido") }
                    }
                    if (open) {
                        InfoRow("Tensão média", s.avgV.num(2, " V"))
                        InfoRow("Corrente média", s.avgMa.num(0, " mA"))
                        InfoRow("Temperatura máx.", s.maxTempC.num(1, " °C"))
                        InfoRow("Duração", String.format(BR, "%d min", (s.endMs - s.startMs) / 60_000))
                        Spacer(Modifier.height(4.dp))
                        PowerChart(samples.map { it.watts.toFloat() })
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    editing?.let { s ->
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Apelido do cabo") },
            text = {
                OutlinedTextField(
                    value = nickText,
                    onValueChange = { nickText = it },
                    singleLine = true,
                    placeholder = { Text("ex.: cabo preto 5A") },
                )
            },
            confirmButton = {
                TextButton(onClick = { vm.setNickname(s.id, nickText); editing = null }) { Text("Salvar") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancelar") } },
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Apagar histórico?") },
            text = { Text("Isso apaga todos os carregamentos gravados e os melhores valores usados na comparação. Não dá para desfazer.") },
            confirmButton = {
                TextButton(onClick = { vm.clearHistory(); confirmClear = false }) { Text("Apagar") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancelar") } },
        )
    }
}

// ------------------------------------------------------------------ Saúde

@Composable
private fun HealthScreen(snap: Snapshot?, vm: MainViewModel) {
    val consumption = vm.consumptionPctPerHour.collectAsStateWithLifecycle().value

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Saúde da bateria", style = MaterialTheme.typography.headlineSmall)

        if (snap == null) {
            Text("Lendo a bateria…")
            return@Column
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                InfoRow("Saúde estimada", snap.healthPct?.let { "$it%" } ?: INDISPONIVEL)
                InfoRow("Ciclos de carga", snap.cycles?.toString() ?: INDISPONIVEL)
                InfoRow("Capacidade atual (est.)", snap.estimatedFullMah.num(0, " mAh"))
                InfoRow("Capacidade de projeto", snap.designMah.num(0, " mAh"))
                InfoRow("Status do Android", snap.androidHealth)
            }
        }

        if (snap.healthPct == null || snap.cycles == null) {
            Card(
                Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Text(
                    "Alguns fabricantes (incluindo a Xiaomi, em várias versões) não entregam contagem de " +
                        "ciclos ou saúde percentual para apps. Quando faltar o dado direto, mostramos o status " +
                        "geral do Android e uma estimativa pela carga restante. A estimativa é mais precisa " +
                        "quando a bateria está acima de 20% e o celular está em repouso.",
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Consumo", style = MaterialTheme.typography.titleSmall)
                InfoRow("Queda média por hora", consumption?.num(1, " %/h") ?: "sem dados ainda")
                Text(
                    "O consumo só é medido com o \"monitoramento contínuo\" ligado nos Ajustes, " +
                        "usando as últimas descargas de 10 minutos ou mais.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

// ------------------------------------------------------------------ Ajustes

@Composable
private fun SettingsScreen(vm: MainViewModel) {
    val st = vm.settings.collectAsStateWithLifecycle().value

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Ajustes", style = MaterialTheme.typography.headlineSmall)

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Alertas", style = MaterialTheme.typography.titleSmall)
                SwitchRow("Temperatura alta (acima de 40 °C)", st.alertTemp) { v -> vm.updateSettings { it.copy(alertTemp = v) } }
                SwitchRow("Bateria carregada demais", st.alertHigh) { v -> vm.updateSettings { it.copy(alertHigh = v) } }
                if (st.alertHigh) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Avisar em:")
                        listOf(80, 85, 90, 95).forEach { p ->
                            FilterChip(
                                selected = st.highPct == p,
                                onClick = { vm.updateSettings { it.copy(highPct = p) } },
                                label = { Text("$p%") },
                            )
                        }
                    }
                }
                SwitchRow("Bateria abaixo de 20%", st.alertLow) { v -> vm.updateSettings { it.copy(alertLow = v) } }
                SwitchRow("Potência abaixo do normal (cabo ruim)", st.alertCable) { v -> vm.updateSettings { it.copy(alertCable = v) } }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Monitoramento", style = MaterialTheme.typography.titleSmall)
                SwitchRow("Monitoramento contínuo", st.continuous) { v -> vm.updateSettings { it.copy(continuous = v) } }
                Text(
                    "Desligado: o registro só roda enquanto o celular carrega e para sozinho 2 minutos " +
                        "depois de desconectar. Ligado: também mede o consumo na descarga, mas usa um pouco " +
                        "mais de bateria. Vale para o próximo início do registro.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Privacidade", style = MaterialTheme.typography.titleSmall)
                Text(
                    "O app não usa internet, não tem anúncios nem rastreamento. Todos os dados ficam só neste aparelho.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, Modifier.weight(1f).padding(end = 8.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
