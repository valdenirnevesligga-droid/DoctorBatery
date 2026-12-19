package com.bateriadoctor.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.bateriadoctor.data.ChargeTier

@Composable
fun BateriaTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 ->
            if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

fun tierColor(tier: ChargeTier): Color = when (tier) {
    ChargeTier.SLOW -> Color(0xFF9E9E9E)
    ChargeTier.NORMAL -> Color(0xFF1E88E5)
    ChargeTier.FAST -> Color(0xFFFB8C00)
    ChargeTier.TURBO -> Color(0xFF43A047)
}
