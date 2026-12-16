package com.example.shedule_viewer

enum class AccountAction { LOGIN, REGISTER, EDIT }
enum class InvalidField { EMAIL, FIRST, LAST, MIDDLE, GROUP, PASSWORD, NEW_PASSWORD }

private val emailPattern = Regex("""[^\s@]+@[^\s@]+\.[^\s@]+""")
private val groupPattern = Regex("""\d{3}-\d{2}(?:/\d{2})*""")

// The server counts Unicode code points, including supplementary characters.
private fun CharSequence.characterCount() = count { !it.isLowSurrogate() }

fun Fields.invalidFields(
    action: AccountAction,
    password: CharSequence,
    replacement: CharSequence = ""
): Set<InvalidField> = buildSet {
    val address = email.trim()
    if (action == AccountAction.EDIT) {
        if (address.isNotEmpty() && (address.characterCount() > 254 || !emailPattern.matches(address))) {
            add(InvalidField.EMAIL)
        }
        if (first.trim().isNotEmpty() && first.trim().characterCount() !in 1..100) add(InvalidField.FIRST)
        if (last.trim().isNotEmpty() && last.trim().characterCount() !in 1..100) add(InvalidField.LAST)
        if (middle.trim().isNotEmpty() && middle.trim().characterCount() > 100) add(InvalidField.MIDDLE)
    } else {
        if (address.characterCount() > 254 || !emailPattern.matches(address)) add(InvalidField.EMAIL)
        if (action == AccountAction.REGISTER) {
            if (first.trim().characterCount() !in 1..100) add(InvalidField.FIRST)
            if (last.trim().characterCount() !in 1..100) add(InvalidField.LAST)
            if (middle.trim().characterCount() > 100) add(InvalidField.MIDDLE)
        }
    }
    if (action == AccountAction.REGISTER && (group.trim().length > 50 || !groupPattern.matches(group.trim()))) {
        add(InvalidField.GROUP)
    }
    val minimum = if (action == AccountAction.REGISTER) 12 else 1
    if (password.characterCount() !in minimum..128) add(InvalidField.PASSWORD)
    if (action == AccountAction.EDIT && replacement.isNotEmpty() && replacement.characterCount() !in 12..128) {
        add(InvalidField.NEW_PASSWORD)
    }
}
