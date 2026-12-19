package com.bateriadoctor.data

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build

/** Lê tudo que o Android oferece sobre a bateria. Nenhuma leitura pode derrubar o app. */
class BatteryReader(private val context: Context) {

    private val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager

    // Depois que vemos um valor grande, sabemos que este aparelho usa µA e travamos nisso.
    @Volatile
    private var deviceUsesMicroAmps = false

    private val designCapacityMah: Double? by lazy { readDesignCapacityMah() }

    fun read(): Snapshot {
        val intent: Intent? = try {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (e: Exception) {
            null
        }

        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val pct = when {
            level >= 0 && scale > 0 -> level * 100 / scale
            else -> safeInt { bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) }
                ?.takeIf { it in 0..100 } ?: 0
        }

        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val state = when (status) {
            BatteryManager.BATTERY_STATUS_CHARGING -> ChargeState.CHARGING
            BatteryManager.BATTERY_STATUS_DISCHARGING -> ChargeState.DISCHARGING
            BatteryManager.BATTERY_STATUS_FULL -> ChargeState.FULL
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> ChargeState.NOT_CHARGING
            else -> ChargeState.UNKNOWN
        }

        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val source = when {
            plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS != 0 -> PowerSource.WIRELESS
            plugged and BatteryManager.BATTERY_PLUGGED_AC != 0 -> PowerSource.AC
            plugged and BatteryManager.BATTERY_PLUGGED_USB != 0 -> PowerSource.USB
            plugged != 0 -> PowerSource.OTHER
            else -> PowerSource.BATTERY
        }

        val voltageRaw = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val volts = BatteryMath.normalizeVoltageV(voltageRaw).takeIf { it > 0.0 }

        val tempRaw = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE) ?: Int.MIN_VALUE
        val tempC = if (tempRaw == Int.MIN_VALUE) null else tempRaw / 10.0 // vem em décimos de °C

        // ---- Corrente instantânea ----
        val rawCurrent = safeLong { bm.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) }
            ?.takeIf { it != Long.MIN_VALUE }
        if (rawCurrent != null && BatteryMath.looksLikeMicroAmps(rawCurrent)) {
            deviceUsesMicroAmps = true
        }
        val milliAmps = rawCurrent?.let {
            BatteryMath.normalizeCurrentMa(
                raw = it,
                isCharging = state == ChargeState.CHARGING,
                isDischarging = state == ChargeState.DISCHARGING,
                assumeMicro = deviceUsesMicroAmps,
            )
        }
        val watts = if (volts != null && milliAmps != null) BatteryMath.watts(volts, milliAmps) else null

        val health = when (intent?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Boa"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Superaquecida"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Falha"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Sobretensão"
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Falha não especificada"
            BatteryManager.BATTERY_HEALTH_COLD -> "Fria"
            else -> "Desconhecida"
        }

        // ---- Ciclos (Android 14+, e só se o fabricante preencher) ----
        val cycles = if (Build.VERSION.SDK_INT >= 34) {
            intent?.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)?.takeIf { it > 0 }
        } else {
            null
        }

        // ---- Capacidade cheia estimada: carga restante / porcentagem atual ----
        val counterUah = safeInt { bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) }
            ?.takeIf { it != Int.MIN_VALUE && it > 0 }
        val estimatedFull = if (counterUah != null && pct >= 15) {
            counterUah / 1000.0 / (pct / 100.0)
        } else {
            null
        }

        // ---- Saúde: valor direto do Android 14+ se existir, senão estimativa por capacidade ----
        val directHealth = if (Build.VERSION.SDK_INT >= 34) {
            safeInt { bm.getIntProperty(10 /* BATTERY_PROPERTY_STATE_OF_HEALTH (API 34), valor literal para compilar em qualquer SDK */) }
                ?.takeIf { it in 1..100 }
        } else {
            null
        }
        val healthPct = directHealth ?: BatteryMath.healthPercent(estimatedFull, designCapacityMah)

        return Snapshot(
            timeMs = System.currentTimeMillis(),
            pct = pct,
            state = state,
            source = source,
            volts = volts,
            milliAmps = milliAmps,
            watts = watts,
            tempC = tempC,
            technology = intent?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY)?.takeIf { it.isNotBlank() },
            androidHealth = health,
            cycles = cycles,
            estimatedFullMah = estimatedFull,
            designMah = designCapacityMah,
            healthPct = healthPct,
        )
    }

    /**
     * Capacidade de projeto via classe interna PowerProfile. Não é API pública, então em
     * alguns aparelhos/versões pode falhar: nesse caso devolvemos null e o app segue normal.
     */
    private fun readDesignCapacityMah(): Double? = try {
        val clazz = Class.forName("com.android.internal.os.PowerProfile")
        val profile = clazz.getConstructor(Context::class.java).newInstance(context)
        val value = clazz.getMethod("getBatteryCapacity").invoke(profile) as Double
        value.takeIf { it > 500.0 }
    } catch (e: Throwable) {
        null
    }

    private inline fun safeInt(block: () -> Int): Int? = try { block() } catch (e: Throwable) { null }
    private inline fun safeLong(block: () -> Long): Long? = try { block() } catch (e: Throwable) { null }
}
