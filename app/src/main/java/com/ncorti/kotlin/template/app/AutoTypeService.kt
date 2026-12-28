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
    private var isPaused = false
    private var textToType = ""
    private var currentIndex = 0
    
    // إعدادات السرعة والذكاء البشري
    private var minDelay = 85L
    private var maxDelay = 195L
    private var useKeyEvents = false
    private var simulateTypos = true
    private var autoCleanPdf = true

    private lateinit var statusText: TextView
    private lateinit var btnStartResume: Button

    override fun onCreateInputView(): View {
        val mainLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#181818"))
            setPadding(16, 18, 16, 22)
        }

        // 1. شريط الحالة العلوي
        statusText = TextView(this).apply {
            text = "جاهز (الوضع البشري + مُنظف نصوص الكتب)"
            setTextColor(Color.parseColor("#E0E0E0"))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 14)
        }
        mainLayout.addView(statusText)

        val rowParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(5, 0, 5, 10)
        }

        // 2. صف إعدادات السرعة والأخطاء البشرية
        val settingsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val btnSpeed = createStyledButton("سرعة: متوسطة", "#00695C") { btn ->
            if (minDelay == 85L) {
                minDelay = 140L
                maxDelay = 290L
                (btn as Button).text = "سرعة: بطيئة"
                statusText.text = "السرعة: بطيئة (الأكثر أماناً للتكاليف)"
            } else if (minDelay == 140L) {
                minDelay = 35L
                maxDelay = 85L
                (btn as Button).text = "سرعة: سريعة"
                statusText.text = "السرعة: سريعة"
            } else {
                minDelay = 85L
                maxDelay = 195L
                (btn as Button).text = "سرعة: متوسطة"
                statusText.text = "السرعة: متوسطة"
            }
        }

        val btnTypo = createStyledButton("أخطاء بشرية: مفعل", "#6A1B9A") { btn ->
            simulateTypos = !simulateTypos
            (btn as Button).text = if (simulateTypos) "أخطاء بشرية: مفعل" else "أخطاء بشرية: معطل"
            statusText.text = if (simulateTypos) "تم تفعيل محاكاة الأخطاء والتصحيح" else "تم إيقاف الأخطاء العشوائية"
        }

        val btnMode = createStyledButton("نمط: عادي", "#455A64") { btn ->
            useKeyEvents = !useKeyEvents
            (btn as Button).text = if (useKeyEvents) "نمط: مفاتيح" else "نمط: عادي"
            statusText.text = if (useKeyEvents) "نمط محاكاة ضغط الأزرار الحقيقية" else "نمط الإدخال النصي القياسي"
        }

        settingsRow.addView(btnSpeed, rowParams)
        settingsRow.addView(btnTypo, rowParams)
        settingsRow.addView(btnMode, rowParams)
        mainLayout.addView(settingsRow)

        // 3. صف معالجة نصوص الكتب والـ PDF
        val pdfRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val btnCleanPdf = createStyledButton("🧹 تنظيف PDF: مفعل", "#00838F") { btn ->
            autoCleanPdf = !autoCleanPdf
            (btn as Button).text = if (autoCleanPdf) "🧹 تنظيف PDF: مفعل" else "🧹 تنظيف PDF: معطل"
            statusText.text = if (autoCleanPdf) "سيتم إصلاح الأسطر والرموز تلقائياً" else "سيُكتب النص كما هو تماماً"
        }

        val btnReverse = createStyledButton("⇄ عكس النص المقلوب", "#5D4037") {
            if (textToType.isNotEmpty()) {
                textToType = fixReversedArabic(textToType)
                statusText.text = "تم تعديل اتجاه النص المقلوب!"
            } else {
                val clip = getClipboardText()
                if (clip.isNotEmpty()) {
                    textToType = fixReversedArabic(cleanBookText(clip))
                    currentIndex = 0
                    isPaused = true
                    btnStartResume.text = "▶ ابدأ المعدل"
                    statusText.text = "تم سحب النص وعكس اتجاهه! اضغط ابدأ"
                } else {
                    statusText.text = "انسخ النص المقلوب أولاً"
                }
            }
        }

        pdfRow.addView(btnCleanPdf, rowParams)
        pdfRow.addView(btnReverse, rowParams)
        mainLayout.addView(pdfRow)

        // 4. صف التحكم الأساسي (ابدأ-استكمال / إيقاف مؤقت / إعادة)
        val controlRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        btnStartResume = createStyledButton("▶ ابدأ", "#2E7D32") {
            startOrResumeTyping()
        }

        val btnPause = createStyledButton("⏸ إيقاف مؤقت", "#EF6C00") {
            pauseTyping()
        }

        val btnReset = createStyledButton("🔄 من البداية", "#C62828") {
            resetTyping()
        }

        controlRow.addView(btnStartResume, rowParams)
        controlRow.addView(btnPause, rowParams)
        controlRow.addView(btnReset, rowParams)
        mainLayout.addView(controlRow)

        // 5. صف الأدوات المساعدة
        val toolsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val bottomParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(4, 0, 4, 0)
        }

        val btnBackspace = createStyledButton("⌫ حذف", "#37474F") {
            currentInputConnection?.deleteSurroundingText(1, 0)
        }

        val btnClearAll = createStyledButton("🗑 مسح الكل", "#4E342E") {
            currentInputConnection?.performContextMenuAction(android.R.id.selectAll)
            handler.postDelayed({
                currentInputConnection?.commitText("", 1)
            }, 100)
        }

        val btnEnter = createStyledButton("↵ سطر", "#37474F") {
            currentInputConnection?.commitText("\n", 1)
        }

        val btnSwitch = createStyledButton("🌐 الكيبورد", "#1565C0") {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }

        toolsRow.addView(btnBackspace, bottomParams)
        toolsRow.addView(btnClearAll, bottomParams)
        toolsRow.addView(btnEnter, bottomParams)
        toolsRow.addView(btnSwitch, bottomParams)
        mainLayout.addView(toolsRow)

        return mainLayout
    }

    private fun createStyledButton(label: String, colorHex: String, onClick: (View) -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 11f
            setBackgroundColor(Color.parseColor(colorHex))
            setTextColor(Color.WHITE)
            setPadding(4, 14, 4, 14)
            setOnClickListener { onClick(it) }
        }
    }

    private fun getClipboardText(): String {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clipData = clipboard.primaryClip
        if (clipData != null && clipData.itemCount > 0) {
            return clipData.getItemAt(0).text?.toString() ?: ""
        }
        return ""
    }

    // دالة تنظيف نصوص الكتب والـ PDF المخربطة
    private fun cleanBookText(raw: String): String {
        if (!autoCleanPdf) return raw
        return raw
            .replace("\u200F", "") // إزالة رموز اتجاه النص المخفية
            .replace("\u200E", "")
            .replace("\u00AD", "") // إزالة الشرطات المخفية
            .replace(Regex("[\\u064B-\\u065F]"), "") // إزالة التشكيل المتداخل الذي يسبب لخبطة PDF
            .replace(Regex("(?<![.؟!:])\\r?\\n"), " ") // دمج الأسطر المقطوعة في منتصف الجملة
            .replace(Regex("\\s{2,}"), " ") // توحيد المسافات الزائدة
            .trim()
    }

    // دالة عكس النصوص العربية المقلوبة من اليسار لليمين
    private fun fixReversedArabic(text: String): String {
        return text.lines().joinToString("\n") { line ->
            line.reversed()
        }
    }

    private fun startOrResumeTyping() {
        if (isTyping) return

        if (isPaused && textToType.isNotEmpty() && currentIndex < textToType.length) {
            isPaused = false
            isTyping = true
            btnStartResume.text = "▶ يكتب..."
            typeNextChar()
            return
        }

        val rawClip = getClipboardText()
        if (rawClip.isNotEmpty()) {
            textToType = cleanBookText(rawClip)
            currentIndex = 0
            isPaused = false
            isTyping = true
            btnStartResume.text = "▶ يكتب..."
            typeNextChar()
        } else {
            statusText.text = "الحافظة فارغة! انسخ نصاً أولاً"
        }
    }

    private fun typeNextChar() {
        if (!isTyping || currentIndex >= textToType.length) {
            isTyping = false
            isPaused = false
            btnStartResume.text = "▶ ابدأ"
            if (currentIndex >= textToType.length && textToType.isNotEmpty()) {
                statusText.text = "✅ اكتملت الكتابة بنجاح!"
            }
            return
        }

        val currentChar = textToType[currentIndex]

        if (simulateTypos && currentChar.isLetter() && Random.nextInt(100) < 5) {
            val fakeChar = if (currentChar in '\u0600'..'\u06FF') {
