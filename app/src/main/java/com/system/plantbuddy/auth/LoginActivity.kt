package com.system.plantbuddy.auth

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.system.plantbuddy.R
import com.system.plantbuddy.dashboard.DashboardActivity

class LoginActivity : AppCompatActivity(), LoginContract.View {

    private lateinit var presenter: LoginPresenter
    private var isLoginMode = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)

        presenter = LoginPresenter(this)

        val btnLogin = findViewById<Button>(R.id.btnLogin)
        val btnSignup = findViewById<Button>(R.id.btnSignup)
        val llInputs = findViewById<LinearLayout>(R.id.llInputs)
        val etEmail = findViewById<EditText>(R.id.etEmail)
        val etPassword = findViewById<EditText>(R.id.etPassword)
        val tvSignupLink = findViewById<TextView>(R.id.tvSignupLink)

        btnLogin.setOnClickListener {
            if (!isLoginMode) {
                // Transition to login mode
                isLoginMode = true
                android.transition.TransitionManager.beginDelayedTransition(findViewById(R.id.main))
                llInputs.visibility = View.VISIBLE
                btnSignup.visibility = View.GONE
                btnLogin.text = "Sign In"
            } else {
                // Perform login
                val email = etEmail.text?.toString()?.trim() ?: ""
                val password = etPassword.text?.toString() ?: ""
                if (email.isEmpty() || password.isEmpty()) {
                    Toast.makeText(this, "Please enter email and password", Toast.LENGTH_SHORT).show()
                } else {
                    presenter.attemptLogin(email, password)
                }
            }
        }

        btnSignup.setOnClickListener {
            val intent = Intent(this, SignupActivity::class.java)
            startActivity(intent)
        }

        tvSignupLink.setOnClickListener {
            val intent = Intent(this, SignupActivity::class.java)
            startActivity(intent)
        }
    }

    override fun onBackPressed() {
        if (isLoginMode) {
            // Revert to initial state
            isLoginMode = false
            android.transition.TransitionManager.beginDelayedTransition(findViewById(R.id.main))
            findViewById<LinearLayout>(R.id.llInputs).visibility = View.GONE
            findViewById<Button>(R.id.btnSignup).visibility = View.VISIBLE
            findViewById<Button>(R.id.btnLogin).text = "login"
        } else {
            super.onBackPressed()
        }
    }

    override fun showLoginSuccess() {
        Toast.makeText(this, "Login Successful!", Toast.LENGTH_SHORT).show()
        val intent = Intent(this, DashboardActivity::class.java)
        startActivity(intent)
        finish()
    }

    override fun showLoginError(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}