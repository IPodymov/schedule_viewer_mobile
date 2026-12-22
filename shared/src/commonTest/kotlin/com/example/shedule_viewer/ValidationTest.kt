package com.example.shedule_viewer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ValidationTest {
    private val fields = Fields("user@example.org", "Иван", "Иванов", group = "123-45/67")

    @Test
    fun loginAcceptsExistingShortPassword() {
        assertTrue(Fields(" user@example.org ").invalidFields(AccountAction.LOGIN, "x").isEmpty())
    }

    @Test
    fun registrationChecksMultipleFields() {
        val invalid = fields.copy(first = " ", group = "123", email = "bad")
        assertEquals(
            setOf(InvalidField.FIRST, InvalidField.EMAIL, InvalidField.GROUP, InvalidField.PASSWORD),
            invalid.invalidFields(AccountAction.REGISTER, "short"),
        )
        assertTrue(fields.invalidFields(AccountAction.REGISTER, "0123456789ab").isEmpty())
    }

    @Test
    fun replacementIsOptionalAndCountsCodePoints() {
        assertTrue(fields.invalidFields(AccountAction.EDIT, "old").isEmpty())
        assertEquals(
            setOf(InvalidField.NEW_PASSWORD),
            fields.invalidFields(AccountAction.EDIT, "old", "😀".repeat(6)),
        )
    }

    @Test
    fun editAllowsPartialFieldsSuchAsOnlyMiddleName() {
        val partial = Fields(email = "", first = "", last = "", middle = "Петрович")
        assertTrue(partial.invalidFields(AccountAction.EDIT, "currentPassword123").isEmpty())
    }
}
