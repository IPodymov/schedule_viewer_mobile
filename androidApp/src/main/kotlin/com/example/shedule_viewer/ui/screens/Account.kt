package com.example.shedule_viewer.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.RemoveRedEye
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.shedule_viewer.AccountAction
import com.example.shedule_viewer.Fields
import com.example.shedule_viewer.InvalidField
import com.example.shedule_viewer.R
import com.example.shedule_viewer.invalidFields
import com.example.shedule_viewer.presentation.Screen
import com.example.shedule_viewer.presentation.Screen.*
import com.example.shedule_viewer.presentation.UiState
import com.example.shedule_viewer.ui.theme.*

@Composable
private fun Field(label: Int, value: String, invalid: Boolean, rejected: Boolean = false, change: (String) -> Unit) {
    val hint = when {
        value.isBlank() -> R.string.required_field
        label == R.string.email -> R.string.invalid_email
        label == R.string.group -> R.string.invalid_group
        else -> R.string.invalid_name
    }
    Text(if (label == R.string.email) "Email" else stringResource(label),
        color = Muted, style = MaterialTheme.typography.labelLarge)
    OutlinedTextField(
        placeholder = if (label == R.string.email) { { Text("name@example.com") } } else null,
        value = value,
        onValueChange = change,
        modifier = Modifier.fillMaxWidth(),
        supportingText = if (invalid) {
            { Text(stringResource(hint)) }
        } else null,
        singleLine = true,
        isError = invalid || rejected,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Mist, unfocusedContainerColor = Mist,
            errorContainerColor = Mist, unfocusedBorderColor = Color.Transparent
        ),
        shape = control,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (label == R.string.email) KeyboardType.Email else KeyboardType.Text
        )
    )
}

@Composable
private fun PasswordField(label: Int, state: TextFieldState, invalid: Boolean, newPassword: Boolean, rejected: Boolean = false) {
    var visible by remember(state) { mutableStateOf(false) }
    Text(stringResource(label), color = Muted, style = MaterialTheme.typography.labelLarge)
    OutlinedSecureTextField(
        placeholder = if (!newPassword) { { Text("Введите пароль") } } else null,
        state = state,
        supportingText = if (invalid) {
            {
                val hint = when {
                    state.text.isEmpty() -> R.string.required_field
                    newPassword -> R.string.password_hint
                    else -> R.string.invalid_password
                }
                Text(stringResource(hint))
            }
        } else null,
        textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    if (visible) Icons.Filled.VisibilityOff else Icons.Filled.RemoveRedEye,
                    stringResource(if (visible) R.string.hide_password else R.string.show_password)
                )
            }
        },
        isError = invalid || rejected,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Mist, unfocusedContainerColor = Mist,
            errorContainerColor = Mist, unfocusedBorderColor = Color.Transparent
        ),
        modifier = Modifier.fillMaxWidth(),
        shape = control
    )
}

@Composable
fun AccountForm(
    page: Screen, state: UiState, go: (Screen) -> Unit,
    dismiss: () -> Unit = {}, submit: (Fields, String, String, Boolean) -> Unit
) {
    val rejected = page == LOGIN && state.error == 401 && !state.expired
    val profile = state.user
    var fields by remember(page) {
        mutableStateOf(profile?.let { Fields(it.email, it.first, it.last, it.middle) }
            ?: Fields(""))
    }
    val password = remember(page) {
        TextFieldState()
    }
    val replacement = remember(page) { TextFieldState() }
    var rememberLogin by remember(page) { mutableStateOf(false) }
    var attempted by remember(page) { mutableStateOf(false) }
    LaunchedEffect(fields, password.text, replacement.text) {
        if (attempted && state.error != null) dismiss()
    }
    val action = when (page) {
        REGISTER -> AccountAction.REGISTER
        EDIT -> AccountAction.EDIT
        else -> AccountAction.LOGIN
    }
    val errors =
        if (attempted) fields.invalidFields(action, password.text, replacement.text) else emptySet()
    Column(
        Modifier
            .verticalScroll(rememberScrollState())
            .padding(gutter), verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        if (page == LOGIN) {
            Spacer(Modifier.height(6.dp))
            Brand()
            Spacer(Modifier.height(6.dp))
            Text("Вход", style = MaterialTheme.typography.headlineLarge)
            Text("Войдите, чтобы увидеть расписание", color = Muted)
            if (state.expired) Notice(Icons.Outlined.Lock, "Сессия истекла", "Войдите снова, чтобы продолжить")
            Spacer(Modifier.height(4.dp))
        }
        if (page != LOGIN) {
            Field(R.string.last, fields.last, InvalidField.LAST in errors) {
                fields = fields.copy(last = it)
            }
            Field(R.string.first, fields.first, InvalidField.FIRST in errors) {
                fields = fields.copy(first = it)
            }
            Field(R.string.middle, fields.middle, InvalidField.MIDDLE in errors) {
                fields = fields.copy(middle = it)
            }
        }
        if (page == REGISTER) Field(R.string.group, fields.group, InvalidField.GROUP in errors) {
            fields = fields.copy(group = it)
        }
        Field(R.string.email, fields.email, InvalidField.EMAIL in errors, rejected) {
            fields = fields.copy(email = it)
        }
        PasswordField(
            if (page == EDIT) R.string.current_password else R.string.password,
            password,
            InvalidField.PASSWORD in errors, newPassword = page == REGISTER, rejected = rejected
        )
        if (page == EDIT) PasswordField(
            R.string.new_password,
            replacement,
            InvalidField.NEW_PASSWORD in errors, newPassword = true
        )
        if (page != LOGIN && InvalidField.NEW_PASSWORD !in errors &&
            !(page == REGISTER && InvalidField.PASSWORD in errors)
        ) Caption(stringResource(R.string.password_hint))
        if (page != EDIT) {
            Row(Modifier.fillMaxWidth().toggleable(rememberLogin, enabled = !state.busy,
                role = Role.Checkbox, onValueChange = { rememberLogin = it }),
                verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = rememberLogin, onCheckedChange = null)
                Spacer(Modifier.width(gap))
                Column(Modifier.padding(vertical = 6.dp)) {
                    Text(stringResource(R.string.remember_login), style = MaterialTheme.typography.labelLarge)
                    Caption(stringResource(R.string.remember_hint))
                }
            }
        }
        if (rejected) Text("Неверный email или пароль", color = MaterialTheme.colorScheme.error)
        else if (!state.expired) state.error?.let { ErrorPanel(it, page, compact = true) }
        if (errors.isNotEmpty()) {
            Text(stringResource(R.string.invalid), color = MaterialTheme.colorScheme.error)
        }
        Button(
            onClick = {
                attempted = true
                if (fields.invalidFields(action, password.text, replacement.text).isEmpty()) {
                    submit(fields, password.text.toString(), replacement.text.toString(), rememberLogin)
                }
            }, enabled = !state.busy, shape = control,
            colors = ButtonDefaults.buttonColors(disabledContainerColor = Green.copy(alpha = .55f),
                disabledContentColor = Color.White), modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
        ) {
            if (state.busy) {
                CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
                Spacer(Modifier.width(gap))
                Text(if (page == LOGIN) "Входим…" else "Сохраняем…")
            } else Text(
                stringResource(
                    when (page) {
                        EDIT -> R.string.save
                        REGISTER -> R.string.create
                        else -> if (state.error == 0 || state.error == 408 || state.error in 500..599) R.string.retry else R.string.login
                    }
                )
            )
        }
        if (page == LOGIN) TextButton(
            onClick = { go(REGISTER) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.create)) }
    }
}

@Preview(showBackground = true)
@Composable
private fun LoginPreview() {
    PlannerTheme { AccountForm(LOGIN, UiState(), {}) { _, _, _, _ -> } }
}
