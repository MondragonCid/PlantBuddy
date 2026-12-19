package com.system.plantbuddy.feature.auth.signup

import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.system.plantbuddy.R
import com.system.plantbuddy.ui.applyEdgeToEdgePadding
import com.system.plantbuddy.ui.configureEdgeToEdge

class SignupActivity : AppCompatActivity(), SignupContract.View {

    private lateinit var presenter: SignupContract.Presenter
    private lateinit var etEmail: EditText
    private lateinit var etPassword: EditText
    private lateinit var etConfirmPassword: EditText
    private var isSubmitting = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureEdgeToEdge(isDarkBackground = true)
        setContentView(R.layout.activity_signup)

        presenter = SignupPresenter(this)

        findViewById<View>(R.id.scrollSignup).applyEdgeToEdgePadding(includeIme = true)

        etEmail = findViewById(R.id.etSignupEmail)
        etPassword = findViewById(R.id.etSignupPassword)
        etConfirmPassword = findViewById(R.id.etSignupConfirmPassword)
        val btnRegister = findViewById<Button>(R.id.btnRegister)

        btnRegister.setOnClickListener {
            submitSignup()
        }

        etConfirmPassword.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submitSignup()
                true
            } else {
                false
            }
        }
    }

    private fun submitSignup() {
        if (isSubmitting) return
        isSubmitting = true
        val email = etEmail.text?.toString().orEmpty()
        val password = etPassword.text?.toString().orEmpty()
        val confirm = etConfirmPassword.text?.toString().orEmpty()
        presenter.attemptSignup(email, password, confirm)
    }

    override fun showSignupSuccess() {
        Toast.makeText(this, R.string.msg_signup_success, Toast.LENGTH_LONG).show()
        finish()
    }

    override fun showSignupError(message: String) {
        isSubmitting = false
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
