package com.example.shedule_viewer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.example.shedule_viewer.R
import com.example.shedule_viewer.monday
import com.example.shedule_viewer.shift
import com.example.shedule_viewer.ui.theme.*
import kotlinx.datetime.LocalDate

@Composable
internal fun MonthPicker(
    day: LocalDate,
    today: LocalDate,
    select: (LocalDate) -> Unit,
    modifier: Modifier
) {
    var expanded by rememberSaveable(day.toString()) { mutableStateOf(false) }
    val months = stringArrayResource(R.array.months)
    fun label(date: LocalDate) = "${months[date.month.ordinal]} ${date.year}"
    fun choose(date: LocalDate) {
        expanded = false
        select(date)
    }

    Box(modifier) {
        Row(
            Modifier
                .clip(control)
                .clickable(onClickLabel = stringResource(R.string.choose_date)) {
                    expanded = !expanded
                }
                .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                label(day),
                Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.labelLarge
            )
            Icon(
                if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                null,
                tint = Green
            )
        }
        DropdownMenu(
            expanded = expanded, onDismissRequest = { expanded = false },
            modifier = Modifier.width(352.dp), shape = tile, containerColor = Color.White
        ) {
            var start by rememberSaveable { mutableStateOf(day.shift(1 - day.day).toString()) }
            val first = LocalDate.parse(start)
            val next = first.shift(32).let { it.shift(1 - it.day) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = {
                    first.shift(-1).let { start = it.shift(1 - it.day).toString() }
                }) {
                    Icon(Icons.Outlined.ChevronLeft, stringResource(R.string.previous_month))
                }
                Box(
                    Modifier.weight(1f),
                    contentAlignment = Alignment.Center
                ) { Heading(label(first)) }
                IconButton(onClick = { start = next.toString() }) {
                    Icon(Icons.Outlined.ChevronRight, stringResource(R.string.next_month))
                }
            }
            Row(Modifier.fillMaxWidth()) {
                stringArrayResource(R.array.weekdays).forEach {
                    Box(
                        Modifier
                            .weight(1f)
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Caption(it)
                    }
                }
            }
            val monday = first.monday()
            repeat(6) { row ->
                val from = monday.shift(7 * row)
                if (from < next) Row(Modifier.fillMaxWidth()) {
                    repeat(7) { col ->
                        val date = from.shift(col)
                        val selected = day == date
                        val background = when (date) {
                            day -> Green
                            today -> Mint
                            else -> Color.White
                        }
                        val name = date.format("d MMMM yyyy")
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(control)
                                .background(background)
                                .selectable(selected) { choose(date) }
                                .semantics { contentDescription = name }
                                .heightIn(min = 46.dp), contentAlignment = Alignment.Center) {
                            Text(
                                date.day.toString(), style = MaterialTheme.typography.labelLarge,
                                color = when {
                                    selected -> Color.White
                                    date == today -> Green
                                    date.month == first.month -> Ink
                                    else -> Muted
                                }
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = Line)
            TextButton(onClick = { choose(today) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.today))
            }
        }
    }
}
