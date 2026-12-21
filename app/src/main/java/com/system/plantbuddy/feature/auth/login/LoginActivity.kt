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
import androidx.lifecycle.lifecycleScope
import com.system.plantbuddy.R
import com.system.plantbuddy.data.AuthProvider
import com.system.plantbuddy.data.RepositoryProvider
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
        configureEdgeToEdge(isDarkBackground = true)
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
        val tvSignupLink = findViewById<TextView>(R.id.tvSignupLink)
        val btnGoogleLogin = findViewById<Button>(R.id.btnGoogleLogin)
        val btnFacebookLogin = findViewById<Button>(R.id.btnFacebookLogin)

        onBackPressedDispatcher.addCallback(this, backPressedCallback)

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

        handleOAuthCallback(intent)
        presenter.checkExistingSession()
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

    private fun handleOAuthCallback(incomingIntent: Intent?) {
        if (!SupabaseClientProvider.isConfigured || incomingIntent?.data == null) return
        SupabaseClientProvider.client.handleDeeplinks(incomingIntent) {
            runOnUiThread {
                if (!hasNavigatedToDashboard) {
                    Toast.makeText(this, R.string.msg_login_success, Toast.LENGTH_SHORT).show()
                    navigateToDashboard()
                }
            }
        }
    }

    private fun setLoginMode(enabled: Boolean, animate: Boolean) {
        isLoginMode = enabled
        backPressedCallback.isEnabled = enabled
        if (animate) {
            TransitionManager.beginDelayedTransition(rootContainer)
        }
        llInputs.visibility = if (enabled) View.VISIBLE else View.GONE
        btnSignup.visibility = if (enabled) View.GONE else View.VISIBLE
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
        startActivity(Intent(this, DashboardActivity::class.java))
        finish()
    }

    companion object {
        private const val KEY_IS_LOGIN_MODE = "key_is_login_mode"
    }
}
