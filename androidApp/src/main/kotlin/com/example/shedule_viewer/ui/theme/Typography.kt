package com.example.shedule_viewer.ui.theme

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.sp
import com.example.shedule_viewer.R

private val inter = FontFamily(
    Font(R.font.inter_regular), Font(R.font.inter_semibold, FontWeight.SemiBold)
)

private fun style(size: Int, height: Int, bold: Boolean = false) = TextStyle(
    fontFamily = inter,
    fontSize = size.sp,
    lineHeight = height.sp,
    fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal
)

private val type = Typography(
    headlineLarge = style(30, 36, true),
    headlineSmall = style(23, 29, true),
    titleLarge = style(20, 26, true),
    titleMedium = style(17, 23, true),
    bodyLarge = style(16, 24),
    bodyMedium = style(14, 20),
    bodySmall = style(12, 17),
    labelLarge = style(15, 20, true),
    labelMedium = style(12, 16, true),
    labelSmall = style(11, 14)
)

@Composable
fun PlannerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = palette, typography = type, content = content)
}
