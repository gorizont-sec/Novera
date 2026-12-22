package com.novera.app.ui.auth

import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.novera.app.R
import com.novera.app.util.Dialogs

/**
 * LOGIN / BUAT AKUN — UI prototype saja.
 * Tidak ada autentikasi sungguhan: validasi visual, loading simulasi,
 * tombol Google = dialog demo (integrasi nyata di tahap engineering).
 */
class LoginActivity : AppCompatActivity() {

    private var signup = false
    private var busy = false

    private lateinit var etName: EditText
    private lateinit var etEmail: EditText
    private lateinit var etPw: EditText
    private lateinit var errEmail: TextView
    private lateinit var errPw: TextView
    private lateinit var nameField: View
    private lateinit var btnSubmit: Button
    private lateinit var tvTitle: TextView
    private lateinit var tvSubtitle: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)
        etName = findViewById(R.id.etName); nameField = findViewById(R.id.nameField)
        etEmail = findViewById(R.id.etEmail); etPw = findViewById(R.id.etPw)
        errEmail = findViewById(R.id.errEmail); errPw = findViewById(R.id.errPw)
        btnSubmit = findViewById(R.id.btnSubmit)
        tvTitle = findViewById(R.id.tvTitle); tvSubtitle = findViewById(R.id.tvSubtitle)
        findViewById<TextView>(R.id.btnSwitchMode).setOnClickListener {
            signup = !signup; renderMode()
        }
        findViewById<TextView>(R.id.btnForgot).setOnClickListener { Dialogs.forgotPassword(this) }
        findViewById<Button>(R.id.btnGoogle).setOnClickListener {
            Dialogs.googleSignInInfo(this) { ConsentActivity.start(this) }
        }
        findViewById<TextView>(R.id.linkTos).setOnClickListener { showDoc(R.string.doc_tos_title, R.string.doc_tos) }
        findViewById<TextView>(R.id.linkPrivacy).setOnClickListener { showDoc(R.string.doc_privacy_title, R.string.doc_privacy) }
        findViewById<ImageView>(R.id.btnEye).setOnClickListener {
            val show = etPw.inputType and android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD == 0
            etPw.inputType = if (show)
                android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            else android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            etPw.setSelection(etPw.text.length)
        }
        btnSubmit.setOnClickListener { submit() }
        renderMode()
    }

    private fun showDoc(titleRes: Int, bodyRes: Int) =
        Dialogs.doc(this, getString(titleRes), getString(bodyRes))

    private fun renderMode() {
        nameField.visibility = if (signup) View.VISIBLE else View.GONE
        findViewById<View>(R.id.btnForgot).visibility = if (signup) View.GONE else View.VISIBLE
        tvTitle.text = getString(if (signup) R.string.login_title_signup else R.string.login_title_login)
        tvSubtitle.text = getString(if (signup) R.string.login_sub_signup else R.string.login_sub_login)
        btnSubmit.text = getString(if (signup) R.string.login_btn_signup else R.string.btn_masuk)
        findViewById<TextView>(R.id.btnSwitchMode).text =
            getString(if (signup) R.string.login_switch_to_login else R.string.login_switch_to_signup)
        errEmail.visibility = View.GONE; errPw.visibility = View.GONE
    }

    private fun submit() {
        errEmail.visibility = View.GONE; errPw.visibility = View.GONE
        etEmail.setBackgroundResource(R.drawable.bg_input)
        etPw.setBackgroundResource(R.drawable.bg_input)
        val email = etEmail.text.toString().trim()
        val pw = etPw.text.toString()
        var ok = true
        if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            errEmail.text = getString(R.string.login_err_email)
            errEmail.visibility = View.VISIBLE
            etEmail.setBackgroundResource(R.drawable.bg_input_error); ok = false
        }
        if (pw.length < 8) {
            errPw.text = getString(R.string.login_err_pw)
            errPw.visibility = View.VISIBLE
            etPw.setBackgroundResource(R.drawable.bg_input_error); ok = false
        }
        if (!ok) return
        busy = true
        btnSubmit.isEnabled = false
        btnSubmit.text = getString(R.string.login_processing)
        btnSubmit.postDelayed({
            busy = false
            btnSubmit.isEnabled = true
            btnSubmit.text = getString(if (signup) R.string.login_btn_signup else R.string.btn_masuk)
            ConsentActivity.start(this)
        }, 900)
    }
}
