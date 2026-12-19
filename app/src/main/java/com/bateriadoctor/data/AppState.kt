package com.bateriadoctor.data

import kotlinx.coroutines.flow.MutableStateFlow

/** Estado compartilhado entre o serviço e a tela (os dois rodam no mesmo processo). */
object AppState {
    val alerts = MutableStateFlow<List<AlertItem>>(emptyList())
    val serviceRunning = MutableStateFlow(false)

    fun pushAlert(title: String, text: String) {
        val item = AlertItem(System.currentTimeMillis(), title, text)
        alerts.value = (listOf(item) + alerts.value).take(20)
    }
}
