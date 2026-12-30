package com.promagh.parent

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Local setup for the experimental Agora Live Camera Agora endpoint.
 * Paste a role-specific token generated outside the application.
 */
class AgoraLiveCameraConfigActivity : Activity() {
    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val saved = AgoraLiveCameraConfigStore.load(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(24), dp(22), dp(24))
            setBackgroundColor(Color.rgb(245, 247, 251))
        }
        root.addView(TextView(this).apply {
            text = "Konfigurasi Agora Live Camera"
            textSize = 22f
            setTextColor(Color.rgb(25, 35, 52))
            setTypeface(null, android.graphics.Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            text = "Gunakan channel khusus Agora Live Camera yang sama pada kedua perangkat, terpisah dari Cermin Agora. Token harus khusus untuk peran penerima Promagh dan UID yang diisi di bawah."
            textSize = 13f
            setTextColor(Color.rgb(92, 104, 122))
            setPadding(0, dp(8), 0, dp(18))
        })
        fun field(label: String, value: String = "", numeric: Boolean = false, secret: Boolean = false): EditText {
            val wrapper = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            wrapper.addView(TextView(this).apply {
                text = label
                textSize = 13f
                setTextColor(Color.rgb(55, 67, 84))
            })
            val edit = EditText(this).apply {
                setText(value)
                textSize = 15f
                setSingleLine(true)
                hint = label
                setPadding(dp(12), dp(8), dp(12), dp(8))
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.WHITE)
                    cornerRadius = dp(10).toFloat()
                    setStroke(dp(1), Color.rgb(220, 226, 235))
                }
                if (numeric) inputType = android.text.InputType.TYPE_CLASS_NUMBER
                if (secret) inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
            wrapper.addView(edit, LinearLayout.LayoutParams(-1, dp(50)).apply { topMargin = dp(5) })
            root.addView(wrapper, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
            return edit
        }
        val appId = field("Agora App ID", saved?.appId.orEmpty())
        val channel = field("Nama channel", saved?.channel.orEmpty())
        val uid = field("UID penerima Promagh", saved?.uid?.toString().orEmpty(), numeric = true)
        val token = field("Token penerima Promagh", saved?.token.orEmpty(), secret = true)
        root.addView(TextView(this).apply {
            text = "Token disimpan terenkripsi di perangkat ini. Jangan masukkan App Certificate. Jika token kedaluwarsa, ganti dengan token baru yang UID dan channel-nya cocok."
            textSize = 12f
            setTextColor(Color.rgb(112, 121, 136))
            setPadding(0, dp(2), 0, dp(14))
        })
        val save = Button(this).apply {
            text = "Simpan konfigurasi"
            isAllCaps = false
            setOnClickListener {
                val parsedUid = uid.text.toString().trim().toIntOrNull()
                if (appId.text.isNullOrBlank() || channel.text.isNullOrBlank() ||
                    token.text.isNullOrBlank() || parsedUid == null || parsedUid <= 0) {
                    Toast.makeText(this@AgoraLiveCameraConfigActivity, "Lengkapi semua kolom. UID harus angka lebih dari 0.", Toast.LENGTH_LONG).show()
                    return@setOnClickListener
                }
                try {
                    AgoraLiveCameraConfigStore.save(this@AgoraLiveCameraConfigActivity,
                        AgoraLiveCameraConfigStore.Config(
                            appId = appId.text.toString(),
                            channel = channel.text.toString(),
                            uid = parsedUid,
                            token = token.text.toString()
                        )
                    )
                    Toast.makeText(this@AgoraLiveCameraConfigActivity, "Konfigurasi Agora tersimpan.", Toast.LENGTH_SHORT).show()
                    finish()
                } catch (error: Exception) {
                    Toast.makeText(this@AgoraLiveCameraConfigActivity, "Gagal menyimpan: ${error.localizedMessage ?: "periksa isian"}", Toast.LENGTH_LONG).show()
                }
            }
        }
        root.addView(save, LinearLayout.LayoutParams(-1, dp(50)))
        root.addView(Button(this).apply {
            text = "Hapus konfigurasi"
            isAllCaps = false
            setOnClickListener {
                AlertDialog.Builder(this@AgoraLiveCameraConfigActivity)
                    .setTitle("Hapus konfigurasi Agora?")
                    .setMessage("App ID, channel, UID, dan token yang tersimpan di perangkat ini akan dihapus.")
                    .setNegativeButton("Batal", null)
                    .setPositiveButton("Hapus") { _, _ ->
                        AgoraLiveCameraConfigStore.clear(this@AgoraLiveCameraConfigActivity)
                        Toast.makeText(this@AgoraLiveCameraConfigActivity, "Konfigurasi dihapus.", Toast.LENGTH_SHORT).show()
                        finish()
                    }.show()
            }
        }, LinearLayout.LayoutParams(-1, dp(48)).apply { topMargin = dp(8) })
        setContentView(ScrollView(this).apply { addView(root) })
    }
}
