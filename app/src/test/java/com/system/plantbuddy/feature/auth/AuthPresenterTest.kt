package com.system.plantbuddy.feature.auth

import com.system.plantbuddy.data.DatabaseMock
import com.system.plantbuddy.feature.auth.login.LoginContract
import com.system.plantbuddy.feature.auth.login.LoginPresenter
import com.system.plantbuddy.feature.auth.signup.SignupContract
import com.system.plantbuddy.feature.auth.signup.SignupPresenter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AuthPresenterTest {

    private class FakeSignupView : SignupContract.View {
        var succeeded = false
        var lastError: String? = null

        override fun showSignupSuccess() {
            succeeded = true
        }

        override fun showSignupError(message: String) {
            lastError = message
        }
    }

    private class FakeLoginView : LoginContract.View {
        var succeeded = false
        var lastError: String? = null

        override fun showLoginSuccess() {
            succeeded = true
        }

        override fun showLoginError(message: String) {
            lastError = message
        }
    }

    @Before
    fun setUp() {
        DatabaseMock.clear()
    }

    @Test
    fun signup_rejectsEmptyFields() {
        val view = FakeSignupView()
        val presenter = SignupPresenter(view)

        presenter.attemptSignup("   ", "secret", "secret")

        assertFalse(view.succeeded)
        assertEquals("Please fill in all fields", view.lastError)
    }

    @Test
    fun signup_rejectsInvalidEmail() {
        val view = FakeSignupView()
        val presenter = SignupPresenter(view)

        presenter.attemptSignup("not-an-email", "secret", "secret")

        assertFalse(view.succeeded)
        assertEquals("Please enter a valid email address", view.lastError)
    }

    @Test
    fun signup_rejectsPasswordMismatch() {
        val view = FakeSignupView()
        val presenter = SignupPresenter(view)

        presenter.attemptSignup("user@example.com", "secret1", "secret2")

        assertFalse(view.succeeded)
        assertEquals("Passwords do not match", view.lastError)
    }

    @Test
    fun signup_rejectsDuplicateEmailIgnoringCase() {
        val firstView = FakeSignupView()
        SignupPresenter(firstView).attemptSignup("Alice@Example.com", "secret", "secret")
        assertTrue(firstView.succeeded)

        val secondView = FakeSignupView()
        SignupPresenter(secondView).attemptSignup("  alice@example.com ", "other", "other")
        assertFalse(secondView.succeeded)
        assertEquals("Email is already registered. Please log in.", secondView.lastError)
    }

    @Test
    fun login_acceptsRegisteredEmailIgnoringCaseAndWhitespace() {
        SignupPresenter(FakeSignupView()).attemptSignup("Alice@Example.com", "secret", "secret")

        val loginView = FakeLoginView()
        LoginPresenter(loginView).attemptLogin("  alice@example.com ", "secret")

        assertTrue(loginView.succeeded)
    }

    @Test
    fun login_rejectsWrongPassword() {
        SignupPresenter(FakeSignupView()).attemptSignup("alice@example.com", "secret", "secret")

        val loginView = FakeLoginView()
        LoginPresenter(loginView).attemptLogin("alice@example.com", "wrong")

        assertFalse(loginView.succeeded)
        assertEquals("Invalid credentials. Please sign up.", loginView.lastError)
    }
}
