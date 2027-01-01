package com.ncorti.kotlin.template.app

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.random.Random

class AutoTypeService : InputMethodService() {

    companion object {
        var pendingOcrText: String? = null
    }

    private val handler = Handler(Looper.getMainLooper())
    private var isTyping = false
    private var isPaused = false
    private var textToType = ""
    private var currentIndex = 0

    private var minDelay = 85L
    private var maxDelay = 195L
    private var useKeyEvents = false
    private var simulateTypos = true
    private var autoCleanPdf = true

    private lateinit var statusText: TextView
    private lateinit var btnStartResume: Button
    private lateinit var pageAutoType: LinearLayout
    private lateinit var pageLetters: LinearLayout
    private lateinit var tabAutoBtn: Button
    private lateinit var tabLettersBtn: Button

    private var currentPage = 0 // 0 = الكتابة التلقائية, 1 = لوحة الحروف
    private var keyboardLangMode = 0 // 0 = عربي, 1 = إنجليزي, 2 = أرقام ورموز
    private var isShiftOn = false

    private val adjacentKeys = mapOf(
        'a' to "qwsz", 's' to "awedxz", 'd' to "serfcx", 'f' to "drtgvc",
        'e' to "wsdr", 'r' to "edft", 't' to "rfgy", 'o' to "iklp",
        'ا' to "لأإ", 'ل' to "اكت", 'م' to "نكط", 'ي' to "بسن",
        'ب' to "يلا", 'ت' to "نمل", 'ن' to "تمك", 'س' to "يشئ"
    )

    override fun onWindowShown() {
        super.onWindowShown()
        // إعادة فحص التفعيل كلما ظهر الكيبورد
        setInputView(onCreateInputView())
        val ocrResult = pendingOcrText
        if (!ocrResult.isNullOrEmpty() && ::statusText.isInitialized) {
            switchPage(0)
            textToType = cleanBookText(ocrResult)
            pendingOcrText = null
            currentIndex = 0
            isPaused = true
            isTyping = false
            btnStartResume.text = "▶ ابدأ نص الصورة"
            statusText.text = "📷 تم استلام نص الصورة (${textToType.length} حرف)! اضغط ابدأ"
        }
    }

    override fun onCreateInputView(): View {
        // فحص الحماية: إذا لم يكن الجهاز مفعّلاً من المالك، يُقفل الكيبورد تماماً
        if (!ActivationManager.isActivated(this)) {
            val lockBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor("#181818"))
                gravity = Gravity.CENTER
                setPadding(32, 48, 32, 48)
            }
            val lockMsg = TextView(this).apply {
                text = "🔒 كيبورد حمدين مقفل على هذا الجهاز\nكود الجهاز: ${ActivationManager.getDeviceCode(this@AutoTypeService)}"
                setTextColor(Color.parseColor("#FFA726"))
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, 20)
            }
            val openAppBtn = Button(this).apply {
                text = "افتح التطبيق لإدخال رمز التفعيل"
                setBackgroundColor(Color.parseColor("#2E7D32"))
                setTextColor(Color.WHITE)
                setOnClickListener {
                    val i = Intent(this@AutoTypeService, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(i)
                }
            }
            lockBox.addView(lockMsg)
            lockBox.addView(openAppBtn)
            return lockBox
        }

        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#181818"))
            setPadding(12, 10, 12, 16)
        }

        // شريط التبديل بالسحب أو اللمس بين الواجهتين
        var touchStartX = 0f
        val switcherBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 10)
            setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> touchStartX = event.x
                    MotionEvent.ACTION_UP -> {
                        val diff = event.x - touchStartX
                        if (abs(diff) > 60) {
                            switchPage(if (currentPage == 0) 1 else 0)
                            return@setOnTouchListener true
                        }
                    }
                }
                false
            }
        }

        val tabParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(4, 0, 4, 0)
        }
        tabAutoBtn = createStyledButton("⚡ الكتابة التلقائية (اسحب ⇄)", "#00695C") { switchPage(0) }
        tabLettersBtn = createStyledButton("⌨ لوحة الحروف (اسحب ⇄)", "#2C2C2C") { switchPage(1) }
        switcherBar.addView(tabAutoBtn, tabParams)
        switcherBar.addView(tabLettersBtn, tabParams)
        rootLayout.addView(switcherBar)

        // بناء الواجهة الأولى (الكتابة التلقائية + OCR)
        pageAutoType = buildAutoTypePage()
        rootLayout.addView(pageAutoType)

        // بناء الواجهة الثانية (لوحة الحروف)
        pageLetters = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        rebuildLettersKeys()
        rootLayout.addView(pageLetters)

        switchPage(currentPage)
        return rootLayout
    }

    private fun switchPage(page: Int) {
        currentPage = page
        if (!::pageAutoType.isInitialized || !::pageLetters.isInitialized) return
        if (page == 0) {
            pageAutoType.visibility = View.VISIBLE
            pageLetters.visibility = View.GONE
            tabAutoBtn.setBackgroundColor(Color.parseColor("#00695C"))
            tabLettersBtn.setBackgroundColor(Color.parseColor("#2C2C2C"))
        } else {
            pageAutoType.visibility = View.GONE
            pageLetters.visibility = View.VISIBLE
            tabAutoBtn.setBackgroundColor(Color.parseColor("#2C2C2C"))
            tabLettersBtn.setBackgroundColor(Color.parseColor("#1565C0"))
        }
    }
    private fun buildAutoTypePage(): LinearLayout {
        val mainLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        statusText = TextView(this).apply {
            text = "كيبورد حمدين — جاهز (OCR + الوضع البشري)"
            setTextColor(Color.parseColor("#E0E0E0"))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(0, 4, 0, 12)
        }
        mainLayout.addView(statusText)

        val rowParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(5, 0, 5, 10)
        }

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

        val pdfRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val btnCleanPdf = createStyledButton("🧹 تنظيف PDF: مفعل", "#00838F") { btn ->
            autoCleanPdf = !autoCleanPdf
            (btn as Button).text = if (autoCleanPdf) "🧹 تنظيف PDF: مفعل" else "🧹 تنظيف PDF: معطل"
            statusText.text = if (autoCleanPdf) "سيتم إصلاح الأسطر والرموز تلقائياً" else "سيُكتب النص كما هو تماماً"
        }

        val btnOcrImage = createStyledButton("📷 نص من صورة", "#AD1457") {
            val intent = Intent(this, ScreenCaptureActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        }

        pdfRow.addView(btnCleanPdf, rowParams)
        pdfRow.addView(btnOcrImage, rowParams)
        mainLayout.addView(pdfRow)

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
    private fun rebuildLettersKeys() {
        pageLetters.removeAllViews()

        val rows: List<List<String>> = when (keyboardLangMode) {
            0 -> listOf(
                listOf("ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج", "د"),
                listOf("ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك", "ط"),
                listOf("ئ", "ء", "ؤ", "ر", "لا", "ى", "ة", "و", "ز", "ظ", "ذ")
            )
            1 -> {
                val base = listOf(
                    listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
                    listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
                    listOf("z", "x", "c", "v", "b", "n", "m")
                )
                if (isShiftOn) base.map { r -> r.map { it.uppercase() } } else base
            }
            else -> listOf(
                listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
                listOf("@", "#", "$", "_", "&", "-", "+", "(", ")", "/"),
                listOf("*", "\"", "'", ":", ";", "!", "?", "،", "؟", ".")
            )
        }

        for (rowKeys in rows) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            val keyParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                setMargins(2, 3, 2, 3)
            }
            for (k in rowKeys) {
                val keyBtn = Button(this).apply {
                    text = k
                    textSize = 15f
                    isAllCaps = false
                    setTypeface(null, Typeface.BOLD)
                    setBackgroundColor(Color.parseColor("#2B2B2B"))
                    setTextColor(Color.WHITE)
                    setPadding(0, 18, 0, 18)
                    minimumWidth = 0
                    minWidth = 0
                    setOnClickListener {
                        currentInputConnection?.commitText(k, 1)
                        if (keyboardLangMode == 1 && isShiftOn) {
                            isShiftOn = false
                            rebuildLettersKeys()
                        }
                    }
                }
                rowLayout.addView(keyBtn, keyParams)
            }
            pageLetters.addView(rowLayout)
        }

        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val smallParam = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.3f).apply {
            setMargins(3, 5, 3, 2)
        }
        val spaceParam = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 3.2f).apply {
            setMargins(3, 5, 3, 2)
        }

        val langLabel = when (keyboardLangMode) {
            0 -> "EN"
            1 -> "123"
            else -> "عربي"
        }
        val btnLang = createStyledButton(langLabel, "#37474F") {
            keyboardLangMode = (keyboardLangMode + 1) % 3
            rebuildLettersKeys()
        }

        val btnShiftOrHamza = createStyledButton(if (keyboardLangMode == 1) "⇧" else "أ / إ", "#37474F") {
            if (keyboardLangMode == 1) {
                isShiftOn = !isShiftOn
                rebuildLettersKeys()
            } else {
                currentInputConnection?.commitText("أ", 1)
            }
        }

        val btnSpace = createStyledButton("مسافة", "#424242") {
            currentInputConnection?.commitText(" ", 1)
        }

        val btnDel = createStyledButton("⌫", "#C62828") {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        }

        val btnReturn = createStyledButton("↵", "#2E7D32") {
            currentInputConnection?.commitText("\n", 1)
        }

        bottomRow.addView(btnLang, smallParam)
        bottomRow.addView(btnShiftOrHamza, smallParam)
        bottomRow.addView(btnSpace, spaceParam)
        bottomRow.addView(btnDel, smallParam)
        bottomRow.addView(btnReturn, smallParam)
        pageLetters.addView(bottomRow)
    }

    private fun createStyledButton(label: String, colorHex: String, onClick: (View) -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 11f
            isAllCaps = false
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

    private fun cleanBookText(raw: String): String {
        if (!autoCleanPdf) return raw
        return raw
            .replace("\u200F", "")
            .replace("\u200E", "")
            .replace("\u00AD", "")
            .replace(Regex("[\\u064B-\\u065F]"), "")
            .replace(Regex("(?<![.؟!:\\n])\\r?\\n(?!\\n)"), " ")
            .replace(Regex(" {2,}"), " ")
            .replace(Regex("\\s+([.,!?;:،؛؟])"), "$1")
            .trim()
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
            statusText.text = "الحافظة فارغة! انسخ نصاً أو التقط صورة"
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
        textToType = ""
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

        if (currentIndex % 10 == 0) {
            val percent = (currentIndex * 100) / textToType.length
            statusText.text = "يكتب الآن... $percent% ($currentIndex / ${textToType.length})"
        }

        if (simulateTypos && currentChar.isLetter() && Random.nextInt(100) < 4) {
            val wrongChar = getRealisticTypo(currentChar)
            commitCharacter(wrongChar)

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

        commitCharacter(currentChar)
        currentIndex++
        scheduleNextChar(currentChar)
    }

    private fun scheduleNextChar(lastChar: Char) {
        var delay = Random.nextLong(minDelay, maxDelay)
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
