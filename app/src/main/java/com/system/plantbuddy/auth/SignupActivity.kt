package com.system.plantbuddy.auth

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.system.plantbuddy.R

class SignupActivity : AppCompatActivity(), SignupContract.View {

    private lateinit var presenter: SignupPresenter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_signup)

        presenter = SignupPresenter(this)

        val btnRegister = findViewById<Button>(R.id.btnRegister)
        val etEmail = findViewById<EditText>(R.id.etSignupEmail)
        val etPassword = findViewById<EditText>(R.id.etSignupPassword)
        val etConfirmPassword = findViewById<EditText>(R.id.etSignupConfirmPassword)

        btnRegister.setOnClickListener {
            val email = etEmail.text.toString().trim()
            val password = etPassword.text.toString()
            val confirm = etConfirmPassword.text.toString()

            presenter.attemptSignup(email, password, confirm)
        }
    }

    override fun showSignupSuccess() {
        Toast.makeText(this, "Account created! You can now log in.", Toast.LENGTH_LONG).show()
        finish()
    }

    override fun showSignupError(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}