package com.nmax.child

import android.content.Context
import android.content.SharedPreferences

/**
 * Owns fresh nmaX local device state.
 *
 * This storage intentionally uses a new namespace and does not import any
 * values from the previous FamilyLink/nmaX installations. Pairing must start
 * from a clean state while the remote Firebase/Worker/LiveKit configuration
 * remains unchanged.
 */
object NmaxPreferences {
    private const val CURRENT_FILE = "nmax_device_v2"

    fun get(context: Context): SharedPreferences =
        context.getSharedPreferences(CURRENT_FILE, Context.MODE_PRIVATE)
}
