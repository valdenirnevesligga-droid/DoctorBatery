package com.bateriadoctor.data

import kotlin.math.abs

/** Faixa estimada do carregamento, a partir da potência medida. */
enum class ChargeTier(val label: String) {
    SLOW("Lento"),
    NORMAL("Normal"),
    FAST("Rápido"),
    TURBO("Turbo"),
}

/** Funções puras (sem Android) para poderem ser testadas na unha. */
object BatteryMath {

    /**
     * Decide se o valor cru de CURRENT_NOW está em microampères.
     *
     * Pela documentação do Android seria sempre µA, mas vários aparelhos devolvem mA.
     * Raciocínio: nenhum celular passa de ~30 A, então um valor absoluto >= 30.000 só faz
     * sentido em µA (30.000 µA = 30 mA). Já valores menores são ambíguos e tratamos como mA,
     * o que só pode errar quando o celular está quase parado (consumo minúsculo), sem
     * importância para o diagnóstico de carregamento.
     */
    fun looksLikeMicroAmps(raw: Long): Boolean = abs(raw) >= Config.MICRO_AMP_THRESHOLD

    /**
     * Converte a corrente crua para mA com sinal "do ponto de vista da bateria":
     * positivo = entrando (carregando), negativo = saindo (descarregando).
     *
     * O sinal que o Android devolve varia de fabricante para fabricante (alguns usam
     * positivo ao carregar, outros negativo). Por isso ignoramos o sinal cru e usamos
     * o ESTADO da bateria para decidir o sinal final.
     */
    fun normalizeCurrentMa(
        raw: Long,
        isCharging: Boolean,
        isDischarging: Boolean,
        assumeMicro: Boolean,
    ): Double {
        val magnitude = abs(raw.toDouble())
        val ma = if (assumeMicro) magnitude / 1000.0 else magnitude
        return when {
            isCharging -> ma
            isDischarging -> -ma
            else -> 0.0 // plugado mas sem carregar / cheia: corrente desprezível
        }
    }

    /** Tensão: o Android normalmente entrega mV; alguns raros entregam V. */
    fun normalizeVoltageV(raw: Int): Double = when {
        raw >= 1000 -> raw / 1000.0
        raw in 1..99 -> raw.toDouble()
        else -> 0.0
    }

    /** Potência em watts = volts x ampères. [milliAmps] vem em mA. */
    fun watts(volts: Double, milliAmps: Double): Double = volts * milliAmps / 1000.0

    fun classify(watts: Double): ChargeTier = when {
        watts <= Config.SLOW_MAX_W -> ChargeTier.SLOW
        watts <= Config.NORMAL_MAX_W -> ChargeTier.NORMAL
        watts <= Config.FAST_MAX_W -> ChargeTier.FAST
        else -> ChargeTier.TURBO
    }

    /**
     * Faixa de porcentagem usada na comparação entre carregamentos.
     * 0 = 0..19%, 1 = 20..49%, 2 = 50..79%, -1 = 80%+ (potência cai naturalmente, não compara).
     */
    fun bandOf(pct: Int): Int = when {
        pct < 20 -> 0
        pct < 50 -> 1
        pct < 80 -> 2
        else -> -1
    }

    fun bandLabel(band: Int): String = when (band) {
        0 -> "0–20%"
        1 -> "20–50%"
        2 -> "50–80%"
        else -> "80%+"
    }

    /**
     * Regra do cabo/carregador suspeito: a potência média ficou mais de 25% abaixo do melhor
     * valor já visto na mesma fonte e na mesma faixa de bateria.
     * Se ainda não existe um "melhor" confiável, não acusa nada.
     */
    fun isBelowBest(
        avgWatts: Double,
        bestWatts: Double?,
        dropFraction: Double = Config.BAD_DROP_FRACTION,
    ): Boolean {
        if (bestWatts == null || bestWatts < Config.MIN_BEST_W_FOR_COMPARE) return false
        return avgWatts < bestWatts * (1.0 - dropFraction)
    }

    /** Saúde estimada = capacidade cheia estimada / capacidade de projeto. */
    fun healthPercent(estimatedFullMah: Double?, designMah: Double?): Int? {
        if (estimatedFullMah == null || designMah == null || designMah <= 0.0) return null
        return (estimatedFullMah / designMah * 100.0).toInt().coerceIn(1, 120)
    }
}
