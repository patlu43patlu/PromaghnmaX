package com.promagh.parent.ui

import android.widget.LinearLayout
import android.widget.TextView

internal fun renderParentFamilyPage(
    body: LinearLayout,
    ownerUid: String,
    currentUid: String?,
    familySection: String,
    muted: Int,
    blue: Int,
    dp: (Int) -> Int,
    pageTitle: (LinearLayout, String) -> Unit,
    card: (LinearLayout, LinearLayout.() -> Unit) -> Unit,
    label: (String, Float, Int, Boolean) -> TextView,
    button: (String, () -> Unit) -> android.widget.Button,
    matchWrap: () -> LinearLayout.LayoutParams,
    onInvite: () -> Unit,
    onLoadMembers: (LinearLayout, String) -> Unit,
    onCreatePairingCode: (TextView) -> Unit,
    onLoadChildDevices: (LinearLayout, String, Boolean) -> Unit
) {
    val isOwner = ownerUid == currentUid
    if (familySection == "members") {
        pageTitle(body, "Anggota Keluarga")
        if (isOwner) {
            card(body) {
                addView(label(
                    "Undang anggota keluarga menggunakan alamat Gmail. Saat masuk ke Promagh dengan email yang sama, penerima dapat memilih Setuju untuk bergabung sebagai anggota keluarga, atau Buat Baru untuk menolak undangan dan menggunakan akun sendiri.",
                    13f, muted, false
                ))
                addView(label(
                    "Anggota yang bergabung hanya dapat mengakses perangkat dan fitur yang dibagikan oleh akun utama.",
                    12f, muted, false
                ).apply { setPadding(0, dp(6), 0, dp(12)) })
                addView(button("＋  Undang Anggota", onInvite), matchWrap())
                onLoadMembers(this, ownerUid)
            }
        } else {
            card(body) {
                addView(label("Anda bergabung sebagai anggota keluarga.", 14f, muted, false))
            }
        }
    } else {
        pageTitle(body, "Perangkat Anak")
        card(body) {
            if (isOwner) {
                addView(label("Kelola perangkat anak yang terhubung ke akun utama.", 13f, muted, false))
                addView(button("＋  Buat Kode Pemasangan Child") {
                    val codeText = TextView(context).apply {
                        textSize = 17f
                        gravity = android.view.Gravity.CENTER
                        setTextColor(blue)
                    }
                    onCreatePairingCode(codeText)
                }, matchWrap())
            } else {
                addView(label("Perangkat keluarga yang dibagikan kepada Anda.", 13f, muted, false))
            }

            // Keep the asynchronously refreshed device list separate from the card
            // so its removeAllViews() never removes the create-pairing-code button.
            val devicesContainer = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(8), 0, 0)
            }
            addView(devicesContainer, LinearLayout.LayoutParams(-1, -2))
            onLoadChildDevices(devicesContainer, ownerUid, isOwner)
        }
    }
}
