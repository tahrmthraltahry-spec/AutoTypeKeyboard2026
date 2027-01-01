package com.ncorti.kotlin.template.app

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.*
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private var logoTapCount = 0
    private var lastTapTime = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        renderUi()
    }

    override fun onResume() {
        super.onResume()
        renderUi()
    }

    private fun renderUi() {
        val isActivated = ActivationManager.isActivated(this)
        val deviceCode = ActivationManager.getDeviceCode(this)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#121212"))
            isFillViewport = true
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(40, 50, 40, 50)
        }

        val logoImage = ImageView(this).apply {
            setImageResource(R.drawable.hamdeen_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
            setOnClickListener {
                val now = System.currentTimeMillis()
                if (now - lastTapTime < 1500) logoTapCount++ else logoTapCount = 1
                lastTapTime = now
                if (logoTapCount >= 7) {
                    logoTapCount = 0
                    showOwnerGeneratorDialog()
                }
            }
        }
        val logoParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            420
        ).apply {
            setMargins(0, 0, 0, 24)
        }
        container.addView(logoImage, logoParams)

        val titleText = TextView(this).apply {
            text = "كيبورد حمدين"
            textSize = 24f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 8)
        }
        container.addView(titleText)

        val statusText = TextView(this).apply {
            text = if (isActivated) "✅ النسخة مفعّلة لهذا الجهاز" else "🔒 التطبيق مقفل — يتطلب تفعيل من المالك"
            textSize = 15f
            setTextColor(if (isActivated) Color.parseColor("#66BB6A") else Color.parseColor("#FFA726"))
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 32)
        }
        container.addView(statusText)
        if (!isActivated) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor("#1E1E1E"))
                setPadding(32, 32, 32, 32)
            }

            val infoLabel = TextView(this).apply {
                text = "انسخ كود جهازك التالي وأرسله إلى المالك (حمدين) للحصول على رمز التفعيل الخاص بجهازك:"
                textSize = 14f
                setTextColor(Color.parseColor("#E0E0E0"))
                setPadding(0, 0, 0, 16)
            }
            card.addView(infoLabel)

            val codeBox = TextView(this).apply {
                text = deviceCode
                textSize = 20f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#4FC3F7"))
                gravity = Gravity.CENTER
                setBackgroundColor(Color.parseColor("#2A2A2A"))
                setPadding(20, 24, 20, 24)
            }
            card.addView(codeBox)

            val btnCopyCode = Button(this).apply {
                text = "📋 نسخ كود الجهاز"
                setBackgroundColor(Color.parseColor("#37474F"))
                setTextColor(Color.WHITE)
                setOnClickListener {
                    val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cb.setPrimaryClip(ClipData.newPlainText("DeviceCode", deviceCode))
                    Toast.makeText(this@MainActivity, "تم نسخ كود الجهاز: $deviceCode", Toast.LENGTH_SHORT).show()
                }
            }
            val btnMargin = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 16, 0, 28) }
            card.addView(btnCopyCode, btnMargin)

            val inputActivation = EditText(this).apply {
                hint = "أدخل رمز التفعيل هنا (XXXX-XXXX-XXXX)"
                setHintTextColor(Color.GRAY)
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setBackgroundColor(Color.parseColor("#2A2A2A"))
                setPadding(20, 24, 20, 24)
            }
            card.addView(inputActivation)

            val btnActivate = Button(this).apply {
                text = "🔓 تفعيل التطبيق الآن"
                setBackgroundColor(Color.parseColor("#2E7D32"))
                setTextColor(Color.WHITE)
                setOnClickListener {
                    if (ActivationManager.tryActivate(this@MainActivity, inputActivation.text.toString())) {
                        Toast.makeText(this@MainActivity, "🎉 تم تفعيل كيبورد حمدين بنجاح!", Toast.LENGTH_LONG).show()
                        renderUi()
                    } else {
                        Toast.makeText(this@MainActivity, "❌ رمز التفعيل غير صحيح لهذا الجهاز!", Toast.LENGTH_LONG).show()
                    }
                }
            }
            val actMargin = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 20, 0, 0) }
            card.addView(btnActivate, actMargin)

            container.addView(card, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ))
        } else {
            val btnEnable = Button(this).apply {
                text = "1️⃣ تفعيل كيبورد حمدين من إعدادات النظام"
                setBackgroundColor(Color.parseColor("#1565C0"))
                setTextColor(Color.WHITE)
                setPadding(24, 28, 24, 28)
                setOnClickListener {
                    startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                }
            }
            val p1 = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, 20) }
            container.addView(btnEnable, p1)

            val btnSelect = Button(this).apply {
                text = "2️⃣ اختيار كيبورد حمدين كلوحة افتراضية"
                setBackgroundColor(Color.parseColor("#2E7D32"))
                setTextColor(Color.WHITE)
                setPadding(24, 28, 24, 28)
                setOnClickListener {
                    val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                    imm.showInputMethodPicker()
                }
            }
            val p2 = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, 24) }
            container.addView(btnSelect, p2)

            val devFooter = TextView(this).apply {
                text = "معرّف هذا الجهاز: $deviceCode"
                textSize = 12f
                setTextColor(Color.GRAY)
                gravity = Gravity.CENTER
            }
            container.addView(devFooter)
        }

        scroll.addView(container)
        setContentView(scroll)
    }

    private fun showOwnerGeneratorDialog() {
        val pinInput = EditText(this).apply {
            hint = "أدخل الرمز السري للمالك"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        }
        AlertDialog.Builder(this)
            .setTitle("🔐 لوحة تحكم المالك (حمدين)")
            .setView(pinInput)
            .setPositiveButton("دخول") { _, _ ->
                if (pinInput.text.toString() == ActivationManager.OWNER_MASTER_PIN) {
                    openCodeGenerator()
                } else {
                    Toast.makeText(this, "رمز غير صحيح", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun openCodeGenerator() {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(40, 24, 40, 16)
        }
        val deviceInput = EditText(this).apply {
            hint = "الصق كود جهاز الشخص (مثال: HMD-1234ABCD)"
        }
        val resultText = TextView(this).apply {
            textSize = 18f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#2E7D32"))
            setPadding(0, 24, 0, 8)
            gravity = Gravity.CENTER
        }
        layout.addView(deviceInput)
        layout.addView(resultText)

        val dialog = AlertDialog.Builder(this)
            .setTitle("🔑 توليد رمز تفعيل لجهاز")
            .setView(layout)
            .setPositiveButton("توليد ونسخ الرمز", null)
            .setNegativeButton("إغلاق", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val dev = deviceInput.text.toString().trim()
                if (dev.isNotEmpty()) {
                    val key = ActivationManager.generateActivationForDevice(dev)
                    resultText.text = key
                    val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cb.setPrimaryClip(ClipData.newPlainText("ActivationKey", key))
                    Toast.makeText(this, "✅ تم توليد ونسخ رمز التفعيل: $key", Toast.LENGTH_LONG).show()
                }
            }
        }
        dialog.show()
    }
}
