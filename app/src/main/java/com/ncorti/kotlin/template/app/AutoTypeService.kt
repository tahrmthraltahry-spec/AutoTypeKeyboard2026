package com.ncorti.kotlin.template.app

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.random.Random

class AutoTypeService : InputMethodService() {

    private val handler = Handler(Looper.getMainLooper())
    private var isTyping = false
    private var textToType = ""
    private var currentIndex = 0
    
    // إعدادات السرعة (بالملي ثانية)
    private var minDelay = 80L
    private var maxDelay = 190L
    private var useKeyEvents = false

    private lateinit var statusText: TextView

    override fun onCreateInputView(): View {
        val mainLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#1E1E1E"))
            setPadding(16, 20, 16, 24)
        }

        // 1. شريط الحالة العلوي
        statusText = TextView(this).apply {
            text = "جاهز للكتابة (الوضع البشري الذكي)"
            setTextColor(Color.parseColor("#CCCCCC"))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 14)
        }
        mainLayout.addView(statusText)

        // 2. صف التحكم بالسرعة ونمط الكتابة
        val speedRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val btnSlow = createStyledButton("بطيء (آمن)", "#455A64") {
            minDelay = 130L
            maxDelay = 280L
            statusText.text = "السرعة: بطيء بشري (الأكثر أماناً)"
        }

        val btnMedium = createStyledButton("متوسط", "#00796B") {
            minDelay = 70L
            maxDelay = 160L
            statusText.text = "السرعة: متوسط متغير"
        }

        val btnMode = createStyledButton("نمط: عادي", "#5E35B1") { btn ->
            useKeyEvents = !useKeyEvents
            (btn as Button).text = if (useKeyEvents) "نمط: محاكاة مفاتيح" else "نمط: عادي"
            statusText.text = if (useKeyEvents) "تم تفعيل محاكاة ضغط الأزرار الحقيقية" else "تم تفعيل الإدخال النصي القياسي"
        }

        val rowParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(6, 0, 6, 12)
        }
        speedRow.addView(btnSlow, rowParams)
        speedRow.addView(btnMedium, rowParams)
        speedRow.addView(btnMode, rowParams)
        mainLayout.addView(speedRow)

        // 3. صف الأزرار الأساسية (ابدأ / إيقاف)
        val mainActionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val btnStart = createStyledButton("▶ ابدأ الكتابة", "#2E7D32") {
            startAutoTyping()
        }

        val btnStop = createStyledButton("⏹ إيقاف", "#C62828") {
            stopAutoTyping()
        }

        mainActionRow.addView(btnStart, rowParams)
        mainActionRow.addView(btnStop, rowParams)
        mainLayout.addView(mainActionRow)

        // 4. صف الأدوات المساعدة (حذف / سطر جديد / تبديل الكيبورد)
        val toolsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val btnBackspace = createStyledButton("⌫ حذف", "#37474F") {
            currentInputConnection?.deleteSurroundingText(1, 0)
        }

        val btnEnter = createStyledButton("↵ سطر", "#37474F") {
            currentInputConnection?.commitText("\n", 1)
        }

        val btnSwitch = createStyledButton("🌐 الكيبورد", "#1565C0") {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }

        val bottomParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(6, 0, 6, 0)
        }
        toolsRow.addView(btnBackspace, bottomParams)
        toolsRow.addView(btnEnter, bottomParams)
        toolsRow.addView(btnSwitch, bottomParams)
        mainLayout.addView(toolsRow)

        return mainLayout
    }

    private fun createStyledButton(label: String, colorHex: String, onClick: (View) -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 12f
            setBackgroundColor(Color.parseColor(colorHex))
            setTextColor(Color.WHITE)
            setPadding(8, 16, 8, 16)
            setOnClickListener { onClick(it) }
        }
    }

    private fun startAutoTyping() {
        if (isTyping) return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clipData = clipboard.primaryClip
        if (clipData != null && clipData.itemCount > 0) {
            val item = clipData.getItemAt(0).text
            if (!item.isNullOrEmpty()) {
                textToType = item.toString()
                currentIndex = 0
                isTyping = true
                typeNextChar()
            } else {
                statusText.text = "الحافظة فارغة! انسخ نصاً أولاً"
            }
        } else {
            statusText.text = "لا يوجد نص منسوخ في الحافظة"
        }
    }

    private fun typeNextChar() {
        if (!isTyping || currentIndex >= textToType.length) {
            isTyping = false
            if (currentIndex >= textToType.length && textToType.isNotEmpty()) {
                statusText.text = "✅ اكتملت الكتابة بنجاح!"
            }
            return
        }

        val currentChar = textToType[currentIndex]
        val charStr = currentChar.toString()

        if (useKeyEvents && currentChar == '\n') {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        } else if (useKeyEvents && currentChar == ' ') {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_SPACE)
        } else {
            currentInputConnection?.commitText(charStr, 1)
        }

        currentIndex++
        val progress = (currentIndex * 100) / textToType.length
        statusText.text = "جاري الكتابة... $progress%"

        // حساب تأخير عشوائي بشري + توقفات طبيعية عند المسافات وعلامات الترقيم
        var nextDelay = Random.nextLong(minDelay, maxDelay)
        if (currentChar == ' ' || currentChar == '.' || currentChar == '،' || currentChar == '\n') {
            nextDelay += Random.nextLong(120L, 350L) // وقفة تفكير قصيرة بين الكلمات والجمل
        }

        handler.postDelayed({ typeNextChar() }, nextDelay)
    }

    private fun stopAutoTyping() {
        isTyping = false
        handler.removeCallbacksAndMessages(null)
        statusText.text = "⏹ تم إيقاف الكتابة"
    }
}
