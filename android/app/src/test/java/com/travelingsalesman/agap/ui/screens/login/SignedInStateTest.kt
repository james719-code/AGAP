package com.travelingsalesman.agap.ui.screens.login

import com.travelingsalesman.agap.ui.screens.register.RegisterUiState
import com.travelingsalesman.agap.ui.screens.register.afterRegistration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Both pages keep their state while someone is signed in, so it must not hold what they typed. */
class SignedInStateTest {
    @Test
    fun signingInLeavesNothingTypedForTheNextPersonOnThisPhone() {
        val typed = LoginUiState(username = "maria.santos", password = "not-a-real-password", isLoading = true)

        assertEquals(LoginUiState(loginSuccessRole = "CITIZEN"), typed.afterSignIn("CITIZEN"))
    }

    @Test
    fun registeringLeavesNothingTypedForTheNextPersonOnThisPhone() {
        val typed = RegisterUiState(
            username = "maria.santos",
            name = "Maria Santos",
            phoneNumber = "0000 000 0000",
            password = "not-a-real-password",
            confirmPassword = "not-a-real-password",
            isLoading = true
        )

        val after = typed.afterRegistration("CITIZEN")

        assertEquals("CITIZEN", after.registerSuccessRole)
        assertFalse(after.isLoading)
        listOf("maria", "Maria", "0000", "not-a-real-password").forEach {
            assertFalse("still holds $it", after.toString().contains(it))
        }
    }
}
