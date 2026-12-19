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
import com.system.plantbuddy.R
import com.system.plantbuddy.feature.auth.signup.SignupActivity
import com.system.plantbuddy.feature.dashboard.DashboardActivity
import com.system.plantbuddy.ui.applyEdgeToEdgePadding
import com.system.plantbuddy.ui.configureEdgeToEdge
import com.system.plantbuddy.ui.hideKeyboard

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

        presenter = LoginPresenter(this)

        rootContainer = findViewById(R.id.main)
        val scrollContainer = findViewById<View>(R.id.scrollLogin)
        scrollContainer.applyEdgeToEdgePadding(includeIme = true)

        llInputs = findViewById(R.id.llInputs)
        etEmail = findViewById(R.id.etEmail)
        etPassword = findViewById(R.id.etPassword)
        btnLogin = findViewById(R.id.btnLogin)
        btnSignup = findViewById(R.id.btnSignup)
        val tvSignupLink = findViewById<TextView>(R.id.tvSignupLink)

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
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(KEY_IS_LOGIN_MODE, isLoginMode)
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

    override fun showLoginSuccess() {
        Toast.makeText(this, R.string.msg_login_success, Toast.LENGTH_SHORT).show()
        startActivity(Intent(this, DashboardActivity::class.java))
        finish()
    }

    override fun showLoginError(message: String) {
        isSubmitting = false
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val KEY_IS_LOGIN_MODE = "key_is_login_mode"
    }
}
