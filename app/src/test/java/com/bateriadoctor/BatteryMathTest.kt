package com.bateriadoctor

import com.bateriadoctor.data.BatteryMath
import com.bateriadoctor.data.ChargeTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryMathTest {

    // ---------- normalização de corrente ----------

    @Test
    fun microAmps_sao_convertidos_para_mA() {
        val raw = 8_000_000L // 8 A em µA
        assertTrue(BatteryMath.looksLikeMicroAmps(raw))
        val ma = BatteryMath.normalizeCurrentMa(raw, isCharging = true, isDischarging = false, assumeMicro = true)
        assertEquals(8000.0, ma, 0.001)
    }

    @Test
    fun milliAmps_pequenos_nao_sao_tratados_como_micro() {
        assertFalse(BatteryMath.looksLikeMicroAmps(2500L)) // 2,5 A em mA
        val ma = BatteryMath.normalizeCurrentMa(2500L, isCharging = true, isDischarging = false, assumeMicro = false)
        assertEquals(2500.0, ma, 0.001)
    }

    @Test
    fun sinal_vem_do_estado_e_nao_do_valor_cru() {
        // Alguns aparelhos entregam negativo ao carregar; o resultado deve ser positivo.
        val carregando = BatteryMath.normalizeCurrentMa(-3_000_000L, true, false, true)
        assertEquals(3000.0, carregando, 0.001)
        // E descarregando sempre negativo, mesmo se vier positivo.
        val descarregando = BatteryMath.normalizeCurrentMa(400_000L, false, true, true)
        assertEquals(-400.0, descarregando, 0.001)
        // Cheia / sem carregar: zero.
        assertEquals(0.0, BatteryMath.normalizeCurrentMa(5_000L, false, false, true), 0.001)
    }

    @Test
    fun tensao_em_mV_ou_V() {
        assertEquals(4.2, BatteryMath.normalizeVoltageV(4200), 0.0001)
        assertEquals(4.0, BatteryMath.normalizeVoltageV(4), 0.0001)
        assertEquals(0.0, BatteryMath.normalizeVoltageV(0), 0.0001)
    }

    // ---------- watts ----------

    @Test
    fun watts_e_tensao_vezes_corrente() {
        assertEquals(36.0, BatteryMath.watts(4.0, 9000.0), 0.0001) // 4 V x 9 A
        assertEquals(0.0, BatteryMath.watts(4.0, 0.0), 0.0001)
        assertEquals(-2.0, BatteryMath.watts(4.0, -500.0), 0.0001)
    }

    // ---------- classificação por faixa ----------

    @Test
    fun classificacao_nos_limites() {
        assertEquals(ChargeTier.SLOW, BatteryMath.classify(5.0))
        assertEquals(ChargeTier.SLOW, BatteryMath.classify(7.5))
        assertEquals(ChargeTier.NORMAL, BatteryMath.classify(7.6))
        assertEquals(ChargeTier.NORMAL, BatteryMath.classify(15.0))
        assertEquals(ChargeTier.FAST, BatteryMath.classify(15.1))
        assertEquals(ChargeTier.FAST, BatteryMath.classify(30.0))
        assertEquals(ChargeTier.TURBO, BatteryMath.classify(30.1))
        assertEquals(ChargeTier.TURBO, BatteryMath.classify(45.0))
    }

    @Test
    fun faixas_de_porcentagem() {
        assertEquals(0, BatteryMath.bandOf(0))
        assertEquals(0, BatteryMath.bandOf(19))
        assertEquals(1, BatteryMath.bandOf(20))
        assertEquals(1, BatteryMath.bandOf(49))
        assertEquals(2, BatteryMath.bandOf(50))
        assertEquals(2, BatteryMath.bandOf(79))
        assertEquals(-1, BatteryMath.bandOf(80)) // acima de 80% não compara
        assertEquals(-1, BatteryMath.bandOf(100))
    }

    // ---------- regra do cabo/carregador ruim ----------

    @Test
    fun cabo_ruim_quando_mais_de_25_por_cento_abaixo_do_melhor() {
        assertTrue(BatteryMath.isBelowBest(avgWatts = 20.0, bestWatts = 30.0)) // -33%
        assertTrue(BatteryMath.isBelowBest(avgWatts = 22.4, bestWatts = 30.0)) // -25,3%
    }

    @Test
    fun cabo_ok_quando_dentro_da_tolerancia() {
        assertFalse(BatteryMath.isBelowBest(avgWatts = 22.5, bestWatts = 30.0)) // exatamente -25%
        assertFalse(BatteryMath.isBelowBest(avgWatts = 28.0, bestWatts = 30.0))
        assertFalse(BatteryMath.isBelowBest(avgWatts = 35.0, bestWatts = 30.0)) // melhor que o melhor
    }

    @Test
    fun sem_historico_ou_melhor_irrelevante_nao_acusa() {
        assertFalse(BatteryMath.isBelowBest(avgWatts = 5.0, bestWatts = null))
        assertFalse(BatteryMath.isBelowBest(avgWatts = 1.0, bestWatts = 4.0)) // melhor < 5 W
    }

    // ---------- saúde ----------

    @Test
    fun saude_estimada() {
        assertEquals(90, BatteryMath.healthPercent(4500.0, 5000.0))
        assertNull(BatteryMath.healthPercent(null, 5000.0))
        assertNull(BatteryMath.healthPercent(4500.0, null))
        assertNull(BatteryMath.healthPercent(4500.0, 0.0))
    }
}
