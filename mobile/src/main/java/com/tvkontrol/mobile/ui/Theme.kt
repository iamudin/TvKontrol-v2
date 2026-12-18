package com.tvkontrol.mobile.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val OnGreen = Color(0xFF2E7D32)
val OffGray = Color(0xFF616161)
val WarnRed = Color(0xFFC62828)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme())
        darkColorScheme(primary = Color(0xFF81C784), secondaryContainer = Color(0xFF2E4A30))
    else
        lightColorScheme(primary = OnGreen, secondaryContainer = Color(0xFFC8E6C9))
    MaterialTheme(colorScheme = colors, content = content)
}
