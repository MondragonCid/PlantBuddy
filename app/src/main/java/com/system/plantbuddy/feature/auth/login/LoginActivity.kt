package com.system.plantbuddy.feature.auth.login

import android.content.Intent
import android.os.Bundle
import android.transition.TransitionManager
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import com.system.plantbuddy.R
import com.system.plantbuddy.data.RepositoryProvider
import com.system.plantbuddy.data.repository.AuthProvider
import com.system.plantbuddy.data.supabase.SupabaseClientProvider
import com.system.plantbuddy.feature.auth.signup.SignupActivity
import com.system.plantbuddy.feature.dashboard.DashboardActivity
import com.system.plantbuddy.ui.applyEdgeToEdgePadding
import com.system.plantbuddy.ui.configureEdgeToEdge
import com.system.plantbuddy.ui.hideKeyboard
import io.github.jan.supabase.auth.handleDeeplinks

class LoginActivity : AppCompatActivity(), LoginContract.View {

    private lateinit var presenter: LoginContract.Presenter
    private lateinit var rootContainer: ViewGroup
    private lateinit var llInputs: LinearLayout
    private lateinit var etEmail: EditText
    private lateinit var etPassword: EditText
    private lateinit var btnLogin: Button
    private lateinit var btnSignup: Button
    private lateinit var btnBackLogin: View

    private var isLoginMode = false
    private var isSubmitting = false
    private var hasNavigatedToDashboard = false

    private val backPressedCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            hideKeyboard(rootContainer)
            setLoginMode(enabled = false, animate = true)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureEdgeToEdge(isDarkBackground = false)
        setContentView(R.layout.activity_login)

        presenter = LoginPresenter(
            view = this,
            scope = lifecycleScope,
            authRepository = RepositoryProvider.authRepository(),
        )

        rootContainer = findViewById(R.id.main)
        val scrollContainer = findViewById<View>(R.id.scrollLogin)
        scrollContainer.applyEdgeToEdgePadding(includeIme = true)

        llInputs = findViewById(R.id.llInputs)
        etEmail = findViewById(R.id.etEmail)
        etPassword = findViewById(R.id.etPassword)
        btnLogin = findViewById(R.id.btnLogin)
        btnSignup = findViewById(R.id.btnSignup)
        btnBackLogin = findViewById(R.id.btnBackLogin)
        val tvSignupLink = findViewById<TextView>(R.id.tvSignupLink)
        val btnGoogleLogin = findViewById<Button>(R.id.btnGoogleLogin)
        val btnFacebookLogin = findViewById<Button>(R.id.btnFacebookLogin)

        onBackPressedDispatcher.addCallback(this, backPressedCallback)

        btnBackLogin.setOnClickListener {
            hideKeyboard(rootContainer)
            setLoginMode(enabled = false, animate = true)
        }

        isLoginMode = savedInstanceState?.getBoolean(KEY_IS_LOGIN_MODE, false) ?: false
        setLoginMode(enabled = isLoginMode, animate = false)

        btnLogin.setOnClickListener {
            if (!isLoginMode) {
                setLoginMode(enabled = true, animate = true)
            } else {
                submitLogin()
            }
        }

        etPassword.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submitLogin()
                true
            } else {
                false
            }
        }

        val openSignup = View.OnClickListener {
            startActivity(Intent(this, SignupActivity::class.java))
        }
        btnSignup.setOnClickListener(openSignup)
        tvSignupLink.setOnClickListener(openSignup)

        btnGoogleLogin.setOnClickListener { submitProviderLogin(AuthProvider.GOOGLE) }
        btnFacebookLogin.setOnClickListener { submitProviderLogin(AuthProvider.FACEBOOK) }

        val isHandlingOAuth = handleOAuthCallback(intent)
        if (!isHandlingOAuth) {
            presenter.checkExistingSession()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOAuthCallback(intent)
    }

    override fun onResume() {
        super.onResume()
        isSubmitting = false
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_IS_LOGIN_MODE, isLoginMode)
    }

    private fun handleOAuthCallback(incomingIntent: Intent?): Boolean {
        val data = incomingIntent?.data ?: return false
        if ((data.scheme != SupabaseClientProvider.OAUTH_SCHEME) ||
            (data.host != SupabaseClientProvider.OAUTH_HOST)
        ) {
            return false
        }

        val callbackIntent = Intent(incomingIntent)
        setIntent(Intent(this, LoginActivity::class.java))

        val fragmentUri = data.encodedFragment
            ?.takeIf { it.isNotBlank() }
            ?.let { "plantbuddy://callback?$it".toUri() }
        val oauthError = data.getQueryParameter("error")
            ?: fragmentUri?.getQueryParameter("error")
        if (oauthError != null) {
            val message = if (oauthError.equals("access_denied", ignoreCase = true)) {
                getString(R.string.msg_oauth_cancelled)
            } else {
                val description = data.getQueryParameter("error_description")
                    ?: fragmentUri?.getQueryParameter("error_description")
                description?.replace('+', ' ')?.takeIf { it.isNotBlank() }
                    ?: getString(R.string.msg_oauth_failed)
            }
            showLoginError(message)
            return true
        }

        if (!SupabaseClientProvider.isConfigured) return false
        SupabaseClientProvider.client.handleDeeplinks(
            intent = callbackIntent,
            onSessionSuccess = {
                runOnUiThread {
                    if (!hasNavigatedToDashboard) {
                        Toast.makeText(this, R.string.msg_login_success, Toast.LENGTH_SHORT).show()
                        navigateToDashboard()
                    }
                }
            },
            onError = { error ->
                runOnUiThread {
                    val message = error.message?.lineSequence()?.firstOrNull()?.take(120)
                        ?.takeIf { it.isNotBlank() }
                        ?: getString(R.string.msg_oauth_failed)
                    showLoginError(message)
                }
            },
        )
        return true
    }

    private fun setLoginMode(enabled: Boolean, animate: Boolean) {
        isLoginMode = enabled
        backPressedCallback.isEnabled = enabled
        if (animate) {
            TransitionManager.beginDelayedTransition(rootContainer)
        }
        llInputs.visibility = if (enabled) View.VISIBLE else View.GONE
        btnSignup.visibility = if (enabled) View.GONE else View.VISIBLE
        btnBackLogin.visibility = if (enabled) View.VISIBLE else View.GONE
        btnLogin.setText(if (enabled) R.string.btn_sign_in else R.string.btn_login)
    }

    private fun submitLogin() {
        if (isSubmitting) return
        isSubmitting = true
        val email = etEmail.text?.toString().orEmpty()
        val password = etPassword.text?.toString().orEmpty()
        presenter.attemptLogin(email, password)
    }

    private fun submitProviderLogin(provider: AuthProvider) {
        if (isSubmitting) return
        isSubmitting = true
        presenter.attemptProviderLogin(provider)
    }

    override fun showLoginSuccess(provider: AuthProvider) {
        if (hasNavigatedToDashboard) return
        val message = if (provider == AuthProvider.EMAIL) {
            getString(R.string.msg_login_success)
        } else {
            getString(R.string.msg_provider_login_success, provider.displayName)
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        navigateToDashboard()
    }

    override fun onExistingSessionFound() {
        navigateToDashboard()
    }

    override fun onOAuthFlowLaunched() {
        isSubmitting = false
    }

    override fun showLoginError(message: String) {
        isSubmitting = false
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun navigateToDashboard() {
        if (hasNavigatedToDashboard) return
        hasNavigatedToDashboard = true
        val intent = Intent(this, DashboardActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }

    companion object {
        private const val KEY_IS_LOGIN_MODE = "key_is_login_mode"
    }
}
