package com.example.shedule_viewer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.shedule_viewer.R
import com.example.shedule_viewer.presentation.Screen
import com.example.shedule_viewer.ui.theme.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import kotlinx.datetime.LocalDate
import java.util.Locale

internal fun LocalDate.format(pattern: String): String =
    java.time.LocalDate.parse(toString()).format(
        java.time.format.DateTimeFormatter.ofPattern(pattern, Locale.forLanguageTag("ru"))
    )

@Composable
fun Brand(size: Dp = 56.dp) {
    Icon(
        Icons.Outlined.EventNote, null, Modifier
            .size(size)
            .background(Pine, androidx.compose.foundation.shape.RoundedCornerShape(28))
            .padding(size * .23f), tint = Color.White
    )
}

@Composable
fun Launch() {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(gutter),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Brand(96.dp)
        Spacer(Modifier.height(28.dp))
        Text(stringResource(R.string.schedule), style = MaterialTheme.typography.headlineLarge)
        Caption("Ивантеевский филиал")
        Spacer(Modifier.height(68.dp))
        CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp)
        Spacer(Modifier.height(inset))
        Caption("Проверяем сессию…")
    }
}

@Composable
fun Ornament(modifier: Modifier = Modifier, color: Color = Green) {
    Canvas(modifier.size(116.dp)) {
        repeat(18) {
            rotate(it * 10f) {
                drawOval(
                    color.copy(alpha = .45f), Offset(0f, size.height * .30f),
                    Size(size.width, size.height * .40f), style = Stroke(.85.dp.toPx())
                )
            }
        }
    }
}

@Composable
fun Badge(value: String, background: Color = Mist, color: Color = Ink) {
    Text(
        value,
        Modifier
            .background(background, CircleShape)
            .padding(horizontal = 16.dp, vertical = 5.dp),
        color = color,
        style = MaterialTheme.typography.labelMedium,
        fontSize = 13.sp
    )
}

@Composable
fun MenuRow(icon: ImageVector, label: String, value: String? = null, click: (() -> Unit)? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(control)
            .background(Mist)
            .then(if (click == null) Modifier else Modifier.clickable(onClick = click))
            .heightIn(min = 62.dp)
            .padding(horizontal = inset, vertical = gap),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap)
    ) {
        Icon(icon, null, Modifier.size(21.dp), tint = Green)
        Text(
            label,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            fontSize = 15.sp
        )
        if (value != null) Caption(value)
        if (click != null) Icon(
            Icons.Outlined.ChevronRight,
            null,
            Modifier.size(20.dp),
            tint = Muted
        )
    }
}

@Composable
fun Notice(icon: ImageVector, title: String, body: String, warning: Boolean = true) {
    val color = if (warning) Amber else Green
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (warning) Cream else Mint, control)
            .padding(inset, gap)
            .semantics { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap)
    ) {
        Icon(icon, null, Modifier.size(22.dp), tint = color)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = color, style = MaterialTheme.typography.labelLarge)
            Text(body, color = color, style = MaterialTheme.typography.bodySmall, fontSize = 13.sp)
        }
    }
}

@Composable
fun Placeholder(width: Float, height: Dp = 14.dp) {
    Box(Modifier
        .fillMaxWidth(width)
        .height(height)
        .background(Line, control))
}

@Composable
fun Skeleton(hero: Boolean = false, plain: Boolean = false) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(if (plain) Color.White else Mist, tile)
            .padding(inset),
        verticalArrangement = Arrangement.spacedBy(inset)
    ) {
        Placeholder(.34f, if (hero) 26.dp else 14.dp)
        if (hero) Spacer(Modifier.height(10.dp))
        Placeholder(.68f, if (hero) 26.dp else 21.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Placeholder(.47f)
            Spacer(Modifier.weight(1f))
            if (!plain && !hero) Box(Modifier.width(80.dp)) { Placeholder(1f, 26.dp) }
        }
        if (hero) Placeholder(.36f)
    }
}

@Composable
fun StatePanel(
    icon: ImageVector, title: String, body: String, action: String? = null,
    onAction: () -> Unit = {}, modifier: Modifier = Modifier, festive: Boolean = false
) {
    Column(
        modifier
            .fillMaxWidth()
            .padding(vertical = gutter)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Box {
            val shape = androidx.compose.foundation.shape.RoundedCornerShape(30)
            Icon(
                icon, null, Modifier
                    .size(if (festive) 124.dp else 94.dp)
                    .background(Mint, shape)
                    .then(
                        if (festive) Modifier
                            .padding(10.dp)
                            .background(Color(0xFFE9F8EF), shape) else Modifier
                    )
                    .padding(23.dp), tint = Green
            )
            if (festive) Icon(
                Icons.Outlined.AutoAwesome,
                null,
                Modifier
                    .align(Alignment.TopEnd)
                    .size(20.dp),
                tint = Green
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(
            title, Modifier.semantics { heading() }, textAlign = TextAlign.Center,
            style = MaterialTheme.typography.headlineSmall, fontSize = 24.sp
        )
        Spacer(Modifier.height(10.dp))
        Text(
            body,
            color = Muted,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge
        )
        if (action != null) {
            Spacer(Modifier.height(28.dp))
            Button(
                onClick = onAction,
                shape = control,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 54.dp)
            ) {
                Text(action, fontSize = 16.sp)
            }
        }
    }
}
