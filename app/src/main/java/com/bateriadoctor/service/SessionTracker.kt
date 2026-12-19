package com.bateriadoctor.service

import com.bateriadoctor.data.AppDao
import com.bateriadoctor.data.BandStatEntity
import com.bateriadoctor.data.BatteryMath
import com.bateriadoctor.data.ChargeState
import com.bateriadoctor.data.Config
import com.bateriadoctor.data.SampleEntity
import com.bateriadoctor.data.SessionEntity
import com.bateriadoctor.data.Settings
import com.bateriadoctor.data.Snapshot
import java.util.Locale

/**
 * Acompanha leituras e transforma em sessões de carregamento/descarga.
 * Também dispara os alertas em tempo real. Só é usado pelo serviço, numa única coroutine,
 * então não precisa de sincronização.
 */
class SessionTracker(
    private val dao: AppDao,
    private val notifier: Notifier,
) {
    private class Sample(
        val t: Long, val pct: Int, val w: Double, val v: Double, val ma: Double, val temp: Double?,
    )

    // ---- carregamento em andamento ----
    private var charging = false
    private var chargeStartMs = 0L
    private var chargeSource = ""
    private var chargeStartPct = 0
    private var maxTemp: Double? = null
    private val samples = mutableListOf<Sample>()
    private val warnedBands = mutableSetOf<Int>()
    private var warnedHigh = false

    // ---- descarga em andamento ----
    private var discharging = false
    private var disStartMs = 0L
    private var disStartPct = 0
    private var disEndPct = 0
    private var disEndMs = 0L

    // ---- controle para não repetir alertas ----
    private var lastTempAlertMs = 0L
    private var lastLowAlertMs = 0L

    suspend fun onSnapshot(s: Snapshot, st: Settings) {
        // Carregamento
        if (s.state == ChargeState.CHARGING) {
            if (!charging) startCharge(s)
            val w = s.watts
            val v = s.volts
            val ma = s.milliAmps
            if (w != null && v != null && ma != null) {
                samples += Sample(s.timeMs, s.pct, w, v, ma, s.tempC)
            }
            s.tempC?.let { t -> maxTemp = maxOf(maxTemp ?: t, t) }
            checkLiveAlerts(s, st)
        } else if (charging) {
            finishCharge(s.timeMs, st)
        }

        // Descarga (só registramos quando o serviço está rodando, ou seja, com monitoramento contínuo)
        if (s.state == ChargeState.DISCHARGING) {
            if (!discharging) {
                discharging = true
                disStartMs = s.timeMs
                disStartPct = s.pct
            }
            disEndPct = s.pct
            disEndMs = s.timeMs
        } else if (discharging) {
            finishDischarge()
        }

        // Bateria baixa, sem carregar
        if (st.alertLow && s.state == ChargeState.DISCHARGING && s.pct < Config.LOW_BATTERY_PCT &&
            s.timeMs - lastLowAlertMs > Config.LOW_ALERT_COOLDOWN_MS
        ) {
            lastLowAlertMs = s.timeMs
            notifier.alert(Notifier.ALERT_LOW, "Bateria baixa", "Está em ${s.pct}%. Conecte o carregador.")
        }
    }

    /** Fecha o que estiver aberto (chamado quando o serviço para). */
    suspend fun flush(st: Settings) {
        val now = System.currentTimeMillis()
        if (charging) finishCharge(now, st)
        if (discharging) finishDischarge()
    }

    private fun startCharge(s: Snapshot) {
        charging = true
        chargeStartMs = s.timeMs
        chargeSource = s.source.name
        chargeStartPct = s.pct
        maxTemp = null
        samples.clear()
        warnedBands.clear()
        warnedHigh = false
    }

    private suspend fun checkLiveAlerts(s: Snapshot, st: Settings) {
        // Temperatura alta durante o carregamento
        val temp = s.tempC
        if (st.alertTemp && temp != null && temp > Config.HIGH_TEMP_C &&
            s.timeMs - lastTempAlertMs > Config.TEMP_ALERT_COOLDOWN_MS
        ) {
            lastTempAlertMs = s.timeMs
            notifier.alert(
                Notifier.ALERT_TEMP,
                "Bateria quente",
                "${fmt(temp)} °C durante o carregamento. Tire a capa, saia de jogos e evite o calor.",
            )
        }

        // Passou do limite de carga que o usuário escolheu
        if (st.alertHigh && !warnedHigh && s.pct >= st.highPct) {
            warnedHigh = true
            notifier.alert(
                Notifier.ALERT_HIGH,
                "Já chegou em ${s.pct}%",
                "Desconectar agora ajuda a preservar a saúde da bateria a longo prazo.",
            )
        }

        // Potência bem abaixo do melhor valor, na mesma fonte e faixa de bateria
        val band = BatteryMath.bandOf(s.pct)
        if (st.alertCable && band >= 0 && band !in warnedBands) {
            val window = samples.filter { BatteryMath.bandOf(it.pct) == band }.takeLast(Config.LIVE_WINDOW_SAMPLES)
            if (window.size >= Config.LIVE_WINDOW_SAMPLES) {
                val avg = window.map { it.w }.average()
                val best = dao.bestAvg(chargeSource, band)
                if (BatteryMath.isBelowBest(avg, best)) {
                    warnedBands += band
                    notifier.alert(
                        Notifier.ALERT_CABLE,
                        "Potência abaixo do normal",
                        "Chegando ${fmt(avg)} W; seu melhor nesta faixa (${BatteryMath.bandLabel(band)}) foi ${fmt(best ?: 0.0)} W. " +
                            "O cabo, o carregador ou a tomada podem estar com problema. Teste outro cabo.",
                    )
                }
            }
        }
    }

    private suspend fun finishCharge(endMs: Long, st: Settings) {
        charging = false
        val list = samples.toList()
        samples.clear()

        val durationS = (endMs - chargeStartMs) / 1000
        if (list.size < 3 || durationS < Config.MIN_SESSION_SECONDS) return

        // Estatísticas por faixa de porcentagem; faixas com poucas amostras não valem.
        val groups = list.groupBy { BatteryMath.bandOf(it.pct) }
            .filterKeys { it >= 0 }
            .filterValues { it.size >= Config.MIN_SAMPLES_PER_BAND }

        var suspect = false
        val bandStats = mutableListOf<BandStatEntity>()
        for ((band, g) in groups) {
            val avg = g.map { it.w }.average()
            val best = dao.bestAvg(chargeSource, band) // ainda NÃO inclui esta sessão
            if (BatteryMath.isBelowBest(avg, best)) suspect = true
            bandStats += BandStatEntity(
                sessionId = 0, source = chargeSource, band = band, avgW = avg, maxW = g.maxOf { it.w },
            )
        }

        val sessionId = dao.insertSession(
            SessionEntity(
                kind = "CHARGE",
                startMs = chargeStartMs,
                endMs = endMs,
                source = chargeSource,
                startPct = chargeStartPct,
                endPct = list.last().pct,
                avgW = list.map { it.w }.average(),
                maxW = list.maxOf { it.w },
                avgV = list.map { it.v }.average(),
                avgMa = list.map { it.ma }.average(),
                maxTempC = maxTemp,
                suspect = suspect,
            )
        )
        dao.insertSamples(list.map {
            SampleEntity(
                sessionId = sessionId, tMs = it.t, pct = it.pct,
                watts = it.w, volts = it.v, milliAmps = it.ma, tempC = it.temp,
            )
        })
        dao.insertBandStats(bandStats.map { it.copy(sessionId = sessionId) })

        if (suspect && st.alertCable) {
            notifier.alert(
                Notifier.ALERT_CABLE,
                "Carregamento mais fraco que o seu melhor",
                "A potência média ficou mais de 25% abaixo do melhor registrado. " +
                    "Cabo, carregador ou tomada podem estar ruins. Veja o histórico e teste outro cabo.",
            )
        }
    }

    private suspend fun finishDischarge() {
        discharging = false
        val durationS = (disEndMs - disStartMs) / 1000
        if (durationS < Config.MIN_DISCHARGE_SECONDS || disStartPct - disEndPct < 1) return
        dao.insertSession(
            SessionEntity(
                kind = "DISCHARGE",
                startMs = disStartMs,
                endMs = disEndMs,
                source = "BATTERY",
                startPct = disStartPct,
                endPct = disEndPct,
            )
        )
    }

    private fun fmt(v: Double): String = String.format(Locale("pt", "BR"), "%.1f", v)
}
