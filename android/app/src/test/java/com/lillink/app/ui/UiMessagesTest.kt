package com.lillink.app.ui

import com.lillink.app.connection.InputError
import com.lillink.app.network.ConnectionFailure
import org.junit.Assert.assertTrue
import org.junit.Test

class UiMessagesTest {

    @Test
    fun everyFailureHasAMessage() {
        for (failure in ConnectionFailure.values()) {
            assertTrue("$failure has no message", failure.userMessage().isNotBlank())
        }
    }

    @Test
    fun everyInputErrorHasAMessage() {
        for (error in InputError.values()) {
            assertTrue("$error has no message", error.userMessage().isNotBlank())
        }
    }
}