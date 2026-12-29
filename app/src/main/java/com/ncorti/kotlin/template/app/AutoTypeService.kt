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

    // إعدادات السرعة والذكاء البشري (الإصدار v3)
    private var minDelay = 85L
    private var maxDelay = 195L
    private var useKeyEvents = false
    private var simulateTypos = true
    private var autoCleanPdf = true

    private lateinit var statusText: TextView
    private lateinit var btnStartResume: Button

    // خريطة الأحرف المجاورة لمحاكاة أخطاء لوحة المفاتيح الواقعية
    private val adjacentKeys = mapOf(
        'a' to "qwsz", 's' to "awedxz", 'd' to "serfcx", 'f' to "drtgvc",
        'e' to "wsdr", 'r' to "edft", 't' to "rfgy", 'o' to "iklp",
        'ا' to "لأإ", 'ل' to "اكت", 'م' to "نكط", 'ي' to "بسن",
        'ب' to "يلا", 'ت' to "نمل", 'ن' to "تمك", 'س' to "يشئ"
    )

    override fun onCreateInputView(): View {
        val mainLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#181818"))
            setPadding(16, 18, 16, 22)
        }

        // 1. شريط الحالة العلوي
        statusText = TextView(this).apply {
            text = "جاهز v3 (الوضع البشري الذكي + مُنظف الكتب)"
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
            when (minDelay) {
                85L -> {
                    minDelay = 140L
                    maxDelay = 290L
                    (btn as Button).text = "سرعة: بطيئة"
                    statusText.text = "السرعة: بطيئة (الأكثر أماناً)"
                }
                140L -> {
                    minDelay = 35L
                    maxDelay = 85L
                    (btn as Button).text = "سرعة: سريعة"
                    statusText.text = "السرعة: سريعة"
                }
                else -> {
                    minDelay = 85L
                    maxDelay = 195L
                    (btn as Button).text = "سرعة: متوسطة"
                    statusText.text = "السرعة: متوسطة"
                }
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
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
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

    // دالة تنظيف نصوص الكتب والـ PDF المحسّنة (v3)
    private fun cleanBookText(raw: String): String {
        if (!autoCleanPdf) return raw
        return raw
            .replace("\u200F", "")
            .replace("\u200E", "")
            .replace("\u00AD", "")
            .replace(Regex("[\\u064B-\\u065F]"), "") // إزالة التشكيل المتداخل
            .replace(Regex("(?<![.؟!:\\n])\\r?\\n(?!\\n)"), " ") // دمج الأسطر المقطوعة مع الحفاظ على الفقرات
            .replace(Regex(" {2,}"), " ") // توحيد المسافات
            .replace(Regex("\\s+([.,!?;:،؛؟])"), "$1") // تنظيف المسافات قبل علامات الترقيم
            .trim()
    }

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
    private fun pauseTyping() {
        if (isTyping) {
            isTyping = false
            isPaused = true
            handler.removeCallbacksAndMessages(null)
            btnStartResume.text = "▶ استكمال"
            val percent = if (textToType.isNotEmpty()) (currentIndex * 100) / textToType.length else 0
            statusText.text = "⏸ متوقف مؤقتاً ($percent%)"
        }
    }

    private fun resetTyping() {
        isTyping = false
        isPaused = false
        currentIndex = 0
        handler.removeCallbacksAndMessages(null)
        btnStartResume.text = "▶ ابدأ"
        statusText.text = "تمت إعادة التعيين من البداية"
    }

    private fun getRealisticTypo(original: Char): Char {
        val lower = original.lowercaseChar()
        val neighbors = adjacentKeys[lower]
        return if (!neighbors.isNullOrEmpty()) {
            val picked = neighbors[Random.nextInt(neighbors.length)]
            if (original.isUpperCase()) picked.uppercaseChar() else picked
        } else {
            if (original in '\u0600'..'\u06FF') 'ـ' else 'x'
        }
    }

    private fun commitCharacter(char: Char) {
        val ic = currentInputConnection ?: return
        if (useKeyEvents && char == '\n') {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        } else {
            ic.commitText(char.toString(), 1)
        }
    }

    private fun typeNextChar() {
        if (!isTyping || isPaused) return

        if (currentIndex >= textToType.length) {
            isTyping = false
            isPaused = false
            btnStartResume.text = "▶ ابدأ"
            if (textToType.isNotEmpty()) {
                statusText.text = "✅ اكتملت الكتابة بنجاح!"
            }
            return
        }

        val currentChar = textToType[currentIndex]

        // تحديث نسبة التقدم في شريط الحالة كل 10 أحرف
        if (currentIndex % 10 == 0) {
            val percent = (currentIndex * 100) / textToType.length
            statusText.text = "يكتب الآن... $percent% ($currentIndex / ${textToType.length})"
        }

        // محاكاة خطأ بشري واقعي وتصحيحه
        if (simulateTypos && currentChar.isLetter() && Random.nextInt(100) < 4) {
            val wrongChar = getRealisticTypo(currentChar)
            commitCharacter(wrongChar)

            // وقفة لإدراك الخطأ ثم الحذف ثم كتابة الحرف الصحيح
            val noticeDelay = Random.nextLong(180L, 380L)
            handler.postDelayed({
                if (!isTyping || isPaused) return@postDelayed
                sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)

                handler.postDelayed({
                    if (!isTyping || isPaused) return@postDelayed
                    commitCharacter(currentChar)
                    currentIndex++
                    scheduleNextChar(currentChar)
                }, Random.nextLong(90L, 170L))
            }, noticeDelay)
            return
        }

        // كتابة الحرف الصحيح مباشرة
        commitCharacter(currentChar)
        currentIndex++
        scheduleNextChar(currentChar)
    }

    private fun scheduleNextChar(lastChar: Char) {
        var delay = Random.nextLong(minDelay, maxDelay)
        // وقفة بشرية طبيعية عند علامات الترقيم
        when (lastChar) {
            '.', '!', '?', '؟' -> delay += Random.nextLong(280L, 550L)
            ',', ';', '،', '؛' -> delay += Random.nextLong(130L, 260L)
            ' ' -> delay += Random.nextLong(15L, 50L)
        }
        handler.postDelayed({ typeNextChar() }, delay)
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacksAndMessages(null)
    }
}
