package com.ncorti.kotlin.template.app

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import java.security.MessageDigest

object ActivationManager {

    private const val PREFS_NAME = "hamdeen_kbd_security"
    private const val KEY_SAVED_CODE = "activation_code"
    // مفتاح التشفير السري الخاص بك (لا تشاركه مع أحد)
    private const val SECRET_SALT = "HAMDEEN_2026_YEMEN_PRIVATE_KEY_#991"
    // الرمز السري لفتح شاشة توليد الأكواد لك أنت عند الضغط 7 مرات على صورتك
    const val OWNER_MASTER_PIN = "77002026"

    @SuppressLint("HardwareIds")
    fun getDeviceCode(context: Context): String {
        val androidId = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ANDROID_ID
        ) ?: "UNKNOWN_DEVICE"
        val hash = sha256("DEV_$androidId").uppercase()
        return "HMD-${hash.substring(0, 8)}"
    }

    fun generateActivationForDevice(deviceCode: String): String {
        val clean = deviceCode.trim().uppercase()
        val hash = sha256("$clean|$SECRET_SALT").uppercase()
        return "${hash.substring(0, 4)}-${hash.substring(4, 8)}-${hash.substring(8, 12)}"
    }

    fun isActivated(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val saved = prefs.getString(KEY_SAVED_CODE, "") ?: ""
        if (saved.isEmpty()) return false
        val expected = generateActivationForDevice(getDeviceCode(context))
        return saved.equals(expected, ignoreCase = true)
    }

    fun tryActivate(context: Context, inputCode: String): Boolean {
        val cleanInput = inputCode.trim().uppercase()
        val expected = generateActivationForDevice(getDeviceCode(context))
        return if (cleanInput == expected) {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SAVED_CODE, cleanInput)
                .apply()
            true
        } else {
            false
        }
    }

    private fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
