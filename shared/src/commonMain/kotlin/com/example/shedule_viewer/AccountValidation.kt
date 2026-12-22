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
    replacement: CharSequence = "",
): Set<InvalidField> =
    buildSet {
        val address = email.trim()
        val editing = action == AccountAction.EDIT
        if ((!editing || address.isNotEmpty()) && (address.characterCount() > 254 || !emailPattern.matches(address))) {
            add(InvalidField.EMAIL)
        }
        if (action != AccountAction.LOGIN) {
            val givenName = first.trim()
            val familyName = last.trim()
            if ((!editing || givenName.isNotEmpty()) && givenName.characterCount() !in 1..100) add(InvalidField.FIRST)
            if ((!editing || familyName.isNotEmpty()) && familyName.characterCount() !in 1..100) add(InvalidField.LAST)
            if (middle.trim().characterCount() > 100) add(InvalidField.MIDDLE)
        }
        if (action == AccountAction.REGISTER) {
            val number = group.trim()
            if (number.length > 50 || !groupPattern.matches(number)) add(InvalidField.GROUP)
        }
        val minimum = if (action == AccountAction.REGISTER) 12 else 1
        if (password.characterCount() !in minimum..128) add(InvalidField.PASSWORD)
        if (action == AccountAction.EDIT && replacement.isNotEmpty() && replacement.characterCount() !in 12..128) {
            add(InvalidField.NEW_PASSWORD)
        }
    }
