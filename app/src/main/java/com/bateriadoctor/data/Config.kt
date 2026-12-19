package com.bateriadoctor.data

/**
 * Todas as constantes ajustáveis do app ficam aqui.
 * Quer mudar o que é "Turbo" ou a sensibilidade do alerta de cabo? Mexa só neste arquivo.
 */
object Config {
    // ---- Faixas de potência (em watts) ----
    const val SLOW_MAX_W = 7.5      // até aqui = Lento
    const val NORMAL_MAX_W = 15.0   // até aqui = Normal
    const val FAST_MAX_W = 30.0     // até aqui = Rápido; acima = Turbo

    // ---- Detecção de cabo/carregador ruim ----
    const val BAD_DROP_FRACTION = 0.25      // 25% abaixo do melhor registrado = suspeito
    const val MIN_BEST_W_FOR_COMPARE = 5.0  // só compara se o melhor valor for relevante
    const val MIN_SAMPLES_PER_BAND = 3      // mínimo de amostras para uma faixa de % valer
    const val LIVE_WINDOW_SAMPLES = 12      // alerta ao vivo usa ~1 min de amostras (12 x 5 s)

    // ---- Sessões ----
    const val MIN_SESSION_SECONDS = 120L    // sessões mais curtas que 2 min são descartadas
    const val MIN_DISCHARGE_SECONDS = 600L  // consumo só conta com 10+ min de descarga

    // ---- Alertas ----
    const val HIGH_TEMP_C = 40.0
    const val LOW_BATTERY_PCT = 20
    const val TEMP_ALERT_COOLDOWN_MS = 10 * 60 * 1000L
    const val LOW_ALERT_COOLDOWN_MS = 30 * 60 * 1000L

    // ---- Intervalos ----
    const val SAMPLE_INTERVAL_MS = 5_000L   // serviço em segundo plano (economiza bateria)
    const val UI_INTERVAL_MS = 1_500L       // tela aberta
    const val IDLE_STOP_MS = 2 * 60 * 1000L // serviço se desliga 2 min após desconectar

    // ---- Unidade da corrente ----
    // Valores absolutos a partir daqui são tratados como microampères (veja BatteryMath).
    const val MICRO_AMP_THRESHOLD = 30_000L
}
