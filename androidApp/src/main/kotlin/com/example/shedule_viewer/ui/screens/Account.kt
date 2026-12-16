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
private fun Field(label: Int, value: String, invalid: Boolean, change: (String) -> Unit) {
    OutlinedTextField(
        value, change, Modifier.fillMaxWidth(), singleLine = true, isError = invalid,
        label = { Text(stringResource(label)) }, shape = control,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (label == R.string.email) KeyboardType.Email else KeyboardType.Text
        )
    )
}

@Composable
private fun PasswordField(label: Int, state: TextFieldState, invalid: Boolean) {
    var visible by remember(state) { mutableStateOf(false) }
    OutlinedSecureTextField(
        state = state,
        textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    if (visible) Icons.Filled.VisibilityOff else Icons.Filled.RemoveRedEye,
                    stringResource(if (visible) R.string.hide_password else R.string.show_password)
                )
            }
        },
        isError = invalid,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(stringResource(label)) },
        shape = control
    )
}

@Composable
fun AccountForm(
    page: Screen, state: UiState, go: (Screen) -> Unit,
    submit: (Fields, String, String) -> Unit
) {
    val profile = state.user
    var fields by remember(page) {
        mutableStateOf(profile?.let { Fields(it.email, it.first, it.last, it.middle) }
            ?: Fields(""))
    }
    val password = remember(page) {
        TextFieldState()
    }
    val replacement = remember(page) { TextFieldState() }
    var attempted by remember(page) { mutableStateOf(false) }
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
            .padding(gutter),
        verticalArrangement = Arrangement.spacedBy(gap)
    ) {
        if (page == LOGIN) {
            Caption(stringResource(R.string.college))
            Spacer(Modifier.height(gutter))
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
        Field(R.string.email, fields.email, InvalidField.EMAIL in errors) {
            fields = fields.copy(email = it)
        }
        PasswordField(
            if (page == EDIT) R.string.current_password else R.string.password,
            password,
            InvalidField.PASSWORD in errors,
        )
        if (page == EDIT) PasswordField(
            R.string.new_password,
            replacement,
            InvalidField.NEW_PASSWORD in errors,
        )
        if (page != LOGIN) Caption(stringResource(R.string.password_hint))
        if (errors.isNotEmpty()) {
            Text(stringResource(R.string.invalid), color = MaterialTheme.colorScheme.error)
        }
        Button(
            onClick = {
                attempted = true
                if (fields.invalidFields(action, password.text, replacement.text).isEmpty()) {
                    submit(fields, password.text.toString(), replacement.text.toString())
                }
            },
            enabled = !state.busy,
            shape = control, modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 54.dp)
        ) {
            Text(
                stringResource(
                    when (page) {
                        EDIT -> R.string.save
                        REGISTER -> R.string.create
                        else -> R.string.login
                    }
                )
            )
        }
        if (page == LOGIN) TextButton(
            onClick = { go(REGISTER) }, enabled = !state.busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.register)) }
        if (state.busy) Loading()
    }
}

@Preview(showBackground = true)
@Composable
private fun LoginPreview() {
    PlannerTheme { AccountForm(LOGIN, UiState(), {}, { _, _, _ -> }) }
}
