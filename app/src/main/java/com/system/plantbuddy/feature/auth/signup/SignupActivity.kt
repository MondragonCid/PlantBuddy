package com.system.plantbuddy.feature.auth.signup

import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.system.plantbuddy.R
import com.system.plantbuddy.data.RepositoryProvider
import com.system.plantbuddy.data.repository.AuthProvider
import com.system.plantbuddy.domain.validator.PasswordValidationResult
import com.system.plantbuddy.feature.dashboard.DashboardActivity
import com.system.plantbuddy.ui.applyEdgeToEdgePadding
import com.system.plantbuddy.ui.configureEdgeToEdge

class SignupActivity : AppCompatActivity(), SignupContract.View {

    private lateinit var presenter: SignupContract.Presenter
    private lateinit var etEmail: EditText
    private lateinit var etPassword: EditText
    private lateinit var etConfirmPassword: EditText
    private lateinit var tvReqLength: TextView
    private lateinit var tvReqUpper: TextView
    private lateinit var tvReqLower: TextView
    private lateinit var tvReqDigit: TextView
    private lateinit var tvReqSpecial: TextView
    private var isSubmitting = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureEdgeToEdge(isDarkBackground = false)
        setContentView(R.layout.activity_signup)

        presenter = SignupPresenter(
            view = this,
            scope = lifecycleScope,
            authRepository = RepositoryProvider.authRepository(),
        )

        findViewById<View>(R.id.scrollSignup).applyEdgeToEdgePadding(includeIme = true)

        etEmail = findViewById(R.id.etSignupEmail)
        etPassword = findViewById(R.id.etSignupPassword)
        etConfirmPassword = findViewById(R.id.etSignupConfirmPassword)
        tvReqLength = findViewById(R.id.tvReqLength)
        tvReqUpper = findViewById(R.id.tvReqUpper)
        tvReqLower = findViewById(R.id.tvReqLower)
        tvReqDigit = findViewById(R.id.tvReqDigit)
        tvReqSpecial = findViewById(R.id.tvReqSpecial)
        val btnRegister = findViewById<Button>(R.id.btnRegister)
        val btnGoogleSignup = findViewById<Button>(R.id.btnGoogleSignup)
        val btnFacebookSignup = findViewById<Button>(R.id.btnFacebookSignup)
        findViewById<View>(R.id.btnBackSignup).setOnClickListener { finish() }

        presenter.onPasswordChanged(etPassword.text?.toString().orEmpty())

        etPassword.addTextChangedListener(
            object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    presenter.onPasswordChanged(s?.toString().orEmpty())
                }
                override fun afterTextChanged(s: Editable?) = Unit
            },
        )

        btnRegister.setOnClickListener { submitSignup() }

        etConfirmPassword.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submitSignup()
                true
            } else {
                false
            }
        }

        btnGoogleSignup.setOnClickListener { submitProviderSignup(AuthProvider.GOOGLE) }
        btnFacebookSignup.setOnClickListener { submitProviderSignup(AuthProvider.FACEBOOK) }
    }

    override fun onResume() {
        super.onResume()
        isSubmitting = false
    }

    private fun submitSignup() {
        if (isSubmitting) return
        isSubmitting = true
        val email = etEmail.text?.toString().orEmpty()
        val password = etPassword.text?.toString().orEmpty()
        val confirm = etConfirmPassword.text?.toString().orEmpty()
        presenter.attemptSignup(email, password, confirm)
    }

    private fun submitProviderSignup(provider: AuthProvider) {
        if (isSubmitting) return
        isSubmitting = true
        presenter.attemptProviderSignup(provider)
    }

    override fun updatePasswordRequirements(result: PasswordValidationResult) {
        bindRequirement(tvReqLength, R.string.pwd_req_min_length, result.hasMinLength)
        bindRequirement(tvReqUpper, R.string.pwd_req_uppercase, result.hasUppercase)
        bindRequirement(tvReqLower, R.string.pwd_req_lowercase, result.hasLowercase)
        bindRequirement(tvReqDigit, R.string.pwd_req_digit, result.hasDigit)
        bindRequirement(tvReqSpecial, R.string.pwd_req_special, result.hasSpecialChar)
    }

    private fun bindRequirement(view: TextView, @StringRes labelRes: Int, satisfied: Boolean) {
        val formatRes = if (satisfied) R.string.pwd_req_met_format else R.string.pwd_req_unmet_format
        view.text = getString(formatRes, getString(labelRes))
        val colorRes = if (satisfied) R.color.requirement_met else R.color.requirement_unmet
        view.setTextColor(ContextCompat.getColor(this, colorRes))
    }

    override fun showSignupSuccess(requiresEmailConfirmation: Boolean) {
        if (requiresEmailConfirmation) {
            Toast.makeText(this, R.string.msg_signup_confirm_email, Toast.LENGTH_LONG).show()
            finish()
        } else {
            Toast.makeText(this, R.string.msg_signup_success, Toast.LENGTH_SHORT).show()
            val intent = Intent(this, DashboardActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            }
            startActivity(intent)
            finish()
        }
    }

    override fun showProviderSignupSuccess(provider: AuthProvider) {
        Toast.makeText(
            this,
            getString(R.string.msg_provider_login_success, provider.displayName),
            Toast.LENGTH_SHORT,
        ).show()
        val intent = Intent(this, DashboardActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }

    override fun onOAuthFlowLaunched() {
        isSubmitting = false
    }

    override fun showSignupError(message: String) {
        isSubmitting = false
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
