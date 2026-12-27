package com.system.plantbuddy.feature.auth

import com.system.plantbuddy.data.mock.DatabaseMock
import com.system.plantbuddy.data.model.User
import com.system.plantbuddy.data.repository.AuthProvider
import com.system.plantbuddy.data.repository.AuthRepository
import com.system.plantbuddy.data.repository.AuthResult
import com.system.plantbuddy.data.repository.MockAuthRepository
import com.system.plantbuddy.domain.validator.PasswordValidationResult
import com.system.plantbuddy.feature.auth.login.LoginContract
import com.system.plantbuddy.feature.auth.login.LoginPresenter
import com.system.plantbuddy.feature.auth.signup.SignupContract
import com.system.plantbuddy.feature.auth.signup.SignupPresenter
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthPresenterTest {

    private class FakeSignupView : SignupContract.View {
        var succeeded = false
        var requiresConfirmation = false
        var providerSucceeded: AuthProvider? = null
        var oauthLaunched = false
        var lastError: String? = null
        var lastRequirements: PasswordValidationResult? = null

        override fun updatePasswordRequirements(result: PasswordValidationResult) {
            lastRequirements = result
        }

        override fun showSignupSuccess(requiresEmailConfirmation: Boolean) {
            succeeded = true
            requiresConfirmation = requiresEmailConfirmation
        }

        override fun showProviderSignupSuccess(provider: AuthProvider) {
            providerSucceeded = provider
        }

        override fun onOAuthFlowLaunched() {
            oauthLaunched = true
        }

        override fun showSignupError(message: String) {
            lastError = message
        }
    }

    private class FakeLoginView : LoginContract.View {
        var succeededProvider: AuthProvider? = null
        var existingSessionFound = false
        var oauthLaunched = false
        var lastError: String? = null

        val succeeded: Boolean
            get() = succeededProvider != null

        override fun showLoginSuccess(provider: AuthProvider) {
            succeededProvider = provider
        }

        override fun onExistingSessionFound() {
            existingSessionFound = true
        }

        override fun onOAuthFlowLaunched() {
            oauthLaunched = true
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
    fun signup_rejectsEmptyFields() = runTest {
        val view = FakeSignupView()
        val presenter = SignupPresenter(view, this)

        presenter.attemptSignup("   ", "Plant@123", "Plant@123")
        advanceUntilIdle()

        assertFalse(view.succeeded)
        assertEquals("Please fill in all fields", view.lastError)
    }

    @Test
    fun signup_rejectsInvalidEmail() = runTest {
        val view = FakeSignupView()
        val presenter = SignupPresenter(view, this)

        presenter.attemptSignup("not-an-email", "Plant@123", "Plant@123")
        advanceUntilIdle()

        assertFalse(view.succeeded)
        assertEquals("Please enter a valid email address", view.lastError)
    }

    @Test
    fun signup_rejectsWeakPasswordAndUpdatesChecklist() = runTest {
        val view = FakeSignupView()
        val presenter = SignupPresenter(view, this)

        presenter.attemptSignup("user@example.com", "weakpass", "weakpass")
        advanceUntilIdle()

        assertFalse(view.succeeded)
        assertNotNull(view.lastRequirements)
        assertFalse(view.lastRequirements!!.isValid)
        assertEquals("Password must include at least 1 uppercase letter", view.lastError)
    }

    @Test
    fun signup_onPasswordChangedUpdatesRequirementsLive() = runTest {
        val view = FakeSignupView()
        val presenter = SignupPresenter(view, this)

        presenter.onPasswordChanged("Plant@123")

        assertNotNull(view.lastRequirements)
        assertTrue(view.lastRequirements!!.isValid)
    }

    @Test
    fun signup_rejectsPasswordMismatch() = runTest {
        val view = FakeSignupView()
        val presenter = SignupPresenter(view, this)

        presenter.attemptSignup("user@example.com", "Plant@123", "Plant@456")
        advanceUntilIdle()

        assertFalse(view.succeeded)
        assertEquals("Passwords do not match", view.lastError)
    }

    @Test
    fun signup_rejectsDuplicateEmailIgnoringCase() = runTest {
        val firstView = FakeSignupView()
        SignupPresenter(firstView, this).attemptSignup("Alice@Example.com", "Plant@123", "Plant@123")
        advanceUntilIdle()
        assertTrue(firstView.succeeded)

        val secondView = FakeSignupView()
        SignupPresenter(secondView, this).attemptSignup("  alice@example.com ", "Other@123", "Other@123")
        advanceUntilIdle()
        assertFalse(secondView.succeeded)
        assertEquals("Email is already registered. Please log in.", secondView.lastError)
    }

    @Test
    fun login_acceptsRegisteredEmailIgnoringCaseAndWhitespace() = runTest {
        SignupPresenter(FakeSignupView(), this).attemptSignup("Alice@Example.com", "Plant@123", "Plant@123")
        advanceUntilIdle()

        val loginView = FakeLoginView()
        LoginPresenter(loginView, this).attemptLogin("  alice@example.com ", "Plant@123")
        advanceUntilIdle()

        assertTrue(loginView.succeeded)
        assertEquals(AuthProvider.EMAIL, loginView.succeededProvider)
    }

    @Test
    fun login_rejectsWrongPassword() = runTest {
        SignupPresenter(FakeSignupView(), this).attemptSignup("alice@example.com", "Plant@123", "Plant@123")
        advanceUntilIdle()

        val loginView = FakeLoginView()
        LoginPresenter(loginView, this).attemptLogin("alice@example.com", "Wrong@123")
        advanceUntilIdle()

        assertFalse(loginView.succeeded)
        assertEquals("Invalid credentials. Please sign up.", loginView.lastError)
    }

    @Test
    fun socialProviders_andOAuthFlow_delegateThroughAuthRepository() = runTest {
        val oauthRepo = object : AuthRepository {
            override suspend fun registerUser(user: User): AuthResult =
                AuthResult.EmailConfirmationRequired(user.email)
            override suspend fun loginWithEmail(email: String, password: String): AuthResult =
                AuthResult.Authenticated(AuthProvider.EMAIL)
            override suspend fun signInWithProvider(provider: AuthProvider): AuthResult =
                AuthResult.OAuthLaunched
            override suspend fun hasActiveSession(): Boolean = true
            override suspend fun signOut() = Unit
        }

        val loginView = FakeLoginView()
        val loginPresenter = LoginPresenter(loginView, this, oauthRepo)
        loginPresenter.checkExistingSession()
        loginPresenter.attemptProviderLogin(AuthProvider.GOOGLE)
        advanceUntilIdle()
        assertTrue(loginView.existingSessionFound)
        assertTrue(loginView.oauthLaunched)

        val signupView = FakeSignupView()
        val signupPresenter = SignupPresenter(signupView, this, oauthRepo)
        signupPresenter.attemptSignup("new@example.com", "Plant@123", "Plant@123")
        signupPresenter.attemptProviderSignup(AuthProvider.FACEBOOK)
        advanceUntilIdle()
        assertTrue(signupView.succeeded)
        assertTrue(signupView.requiresConfirmation)
        assertTrue(signupView.oauthLaunched)
    }

    @Test
    fun mockAuthRepository_tracksActiveSessionAcrossLoginSignupProviderAndSignOut() = runTest {
        val repo = MockAuthRepository()
        assertFalse(repo.hasActiveSession())

        val signupResult = repo.registerUser(User("alice@example.com", "Plant@123"))
        assertTrue(signupResult is AuthResult.Authenticated)
        assertTrue(repo.hasActiveSession())

        repo.signOut()
        assertFalse(repo.hasActiveSession())

        val loginResult = repo.loginWithEmail("alice@example.com", "Plant@123")
        assertTrue(loginResult is AuthResult.Authenticated)
        assertTrue(repo.hasActiveSession())

        repo.signOut()
        assertFalse(repo.hasActiveSession())

        val providerResult = repo.signInWithProvider(AuthProvider.GOOGLE)
        assertTrue(providerResult is AuthResult.Authenticated)
        assertTrue(repo.hasActiveSession())

        repo.signOut()
        assertFalse(repo.hasActiveSession())
    }
}
