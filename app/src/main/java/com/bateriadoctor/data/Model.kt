package com.bateriadoctor.data

enum class ChargeState(val label: String) {
    CHARGING("Carregando"),
    DISCHARGING("Descarregando"),
    FULL("Cheia"),
    NOT_CHARGING("Sem carregar"),
    UNKNOWN("Desconhecido"),
}

enum class PowerSource(val label: String) {
    AC("Tomada (AC)"),
    USB("USB"),
    WIRELESS("Sem fio"),
    BATTERY("Bateria"),
    OTHER("Outra"),
}

/**
 * Uma leitura completa da bateria. Todo dado que o fabricante pode não fornecer é nulo,
 * e a interface mostra "indisponível neste aparelho" nesses casos.
 */
data class Snapshot(
    val timeMs: Long,
    val pct: Int,
    val state: ChargeState,
    val source: PowerSource,
    val volts: Double?,
    val milliAmps: Double?,
    val watts: Double?,
    val tempC: Double?,
    val technology: String?,
    val androidHealth: String,
    val cycles: Int?,
    val estimatedFullMah: Double?,
    val designMah: Double?,
    val healthPct: Int?,
)

data class Settings(
    val alertTemp: Boolean = true,
    val alertHigh: Boolean = true,
    val highPct: Int = 80,
    val alertLow: Boolean = true,
    val alertCable: Boolean = true,
    val continuous: Boolean = false,
)

data class AlertItem(val timeMs: Long, val title: String, val text: String)
