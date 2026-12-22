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

@Composable
fun SessionError(code: Int, retry: () -> Unit, login: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(gutter),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ErrorPanel(code, Screen.PROFILE, retry = retry)
        TextButton(onClick = login) { Text(stringResource(R.string.login_again)) }
    }
}

@Composable
fun ErrorPanel(code: Int, page: Screen, compact: Boolean = false, retry: (() -> Unit)? = null) {
    val icon = when (code) {
        0 -> Icons.Outlined.CloudOff
        401, 403 -> Icons.Outlined.Lock
        else -> Icons.Outlined.ErrorOutline
    }
    val message = when (code) {
        0 -> if (compact) R.string.network else R.string.error_connection
        408, 504 -> R.string.timeout
        400 -> R.string.bad
        401 -> R.string.unauthorized
        403 -> if (page == Screen.EDIT) R.string.wrong else R.string.forbidden
        409 -> R.string.duplicate
        422 -> R.string.invalid
        in 500..599 -> R.string.unavailable
        else -> if (compact) R.string.failure else R.string.error_retry
    }
    val announce = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
    if (compact) {
        val saved = page == Screen.SCHEDULE || page == Screen.NEWS
        Row(
            announce
                .fillMaxWidth()
                .background(if (saved) Mist else MaterialTheme.colorScheme.errorContainer, control)
                .padding(inset),
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            val color = if (saved) Ink else MaterialTheme.colorScheme.onErrorContainer
            Icon(icon, null, tint = color)
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(if (saved) R.string.error_saved else message),
                    style = MaterialTheme.typography.bodyMedium, color = color
                )
                if (retry != null) TextButton(onClick = retry) { Text(stringResource(R.string.retry)) }
            }
        }
        return
    }

    val (symbol, title, description) = when (page) {
        Screen.PROFILE -> Triple(
            Icons.Outlined.Person, "Профиль недоступен",
            "Не удалось загрузить ваши данные.\nПопробуйте ещё раз."
        )

        Screen.NEWS -> Triple(
            Icons.Outlined.Newspaper, "Новости недоступны",
            "Не удалось получить публикации.\nПопробуйте обновить ленту."
        )

        Screen.GROUPS -> Triple(
            Icons.Outlined.Person, "Не удалось загрузить группы",
            "Список доступных групп временно недоступен."
        )

        else -> when (code) {
            0 -> Triple(
                Icons.Outlined.Schedule,
                "Не удалось подключиться к серверу",
                "Попробуйте загрузить расписание ещё раз."
            )

            408, 504 -> Triple(
                Icons.Outlined.Schedule, "Не удалось загрузить",
                "Сервер слишком долго отвечает.\nПопробуйте загрузить данные снова."
            )

            else -> Triple(
                Icons.Outlined.Dns, "Расписание недоступно",
                "Сервер временно не отвечает.\nПопробуйте ещё раз чуть позже."
            )
        }
    }
    StatePanel(symbol, title, description, stringResource(R.string.retry), retry ?: {})
}
