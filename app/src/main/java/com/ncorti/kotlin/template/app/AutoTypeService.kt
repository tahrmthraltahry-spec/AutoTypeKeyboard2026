package com.ncorti.kotlin.template.app

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.FrameLayout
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

    private var currentPage = 1 // يبدأ بلوحة الحروف Gboard (1) أو الكتابة التلقائية (0)
    private var keyboardLangMode = 0 // 0 = عربي, 1 = إنجليزي, 2 = رموز ؟123, 3 = إيموجي
    private var isShiftOn = false

    private val adjacentKeys = mapOf(
        'a' to "qwsz", 's' to "awedxz", 'd' to "serfcx", 'f' to "drtgvc",
        'e' to "wsdr", 'r' to "edft", 't' to "rfgy", 'o' to "iklp",
        'ا' to "لأإ", 'ل' to "اكت", 'م' to "نكط", 'ي' to "بسن",
        'ب' to "يلا", 'ت' to "نمل", 'ن' to "تمك", 'س' to "يشئ"
    )

    override fun onWindowShown() {
        super.onWindowShown()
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
            setBackgroundColor(Color.parseColor("#388E3C"))
            setPadding(6, 6, 6, 12)
        }

        var touchStartX = 0f
        val switcherBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#2E7D32"))
            setPadding(8, 4, 8, 4)
            setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> touchStartX = event.x
                    MotionEvent.ACTION_UP -> {
                        val diff = event.x - touchStartX
                        if (abs(diff) > 50) {
                            switchPage(if (currentPage == 0) 1 else 0)
                            return@setOnTouchListener true
                        }
                    }
                }
                false
            }
        }

        val tabParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(4, 2, 4, 2)
        }
        tabAutoBtn = createFlatTab("⚡ الكتابة التلقائية (اسحب ⇄)", "#1B5E20") { switchPage(0) }
        tabLettersBtn = createFlatTab("⌨ لوحة Gboard (اسحب ⇄)", "#4CAF50") { switchPage(1) }
        switcherBar.addView(tabAutoBtn, tabParams)
        switcherBar.addView(tabLettersBtn, tabParams)
        rootLayout.addView(switcherBar)

        pageAutoType = buildAutoTypePage()
        rootLayout.addView(pageAutoType)

        pageLetters = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#388E3C"))
            setPadding(2, 6, 2, 4)
            visibility = View.GONE
        }
        rebuildLettersKeys()
        rootLayout.addView(pageLetters)

        switchPage(currentPage)
        return rootLayout
    }

    private fun createFlatTab(label: String, colorHex: String, onClick: () -> Unit): Button {
        return Button(this).apply {
            text = label
            textSize = 11f
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = makeRoundedBg(colorHex, 14f)
            setPadding(4, 6, 4, 6)
            minimumHeight = 0
            minHeight = 0
            setOnClickListener { onClick() }
        }
    }

    private fun makeRoundedBg(colorHex: String, radiusDp: Float = 18f): GradientDrawable {
        return GradientDrawable().apply {
            setColor(Color.parseColor(colorHex))
            cornerRadius = radiusDp
        }
    }

    private fun switchPage(page: Int) {
        currentPage = page
        if (!::pageAutoType.isInitialized || !::pageLetters.isInitialized) return
        if (page == 0) {
            pageAutoType.visibility = View.VISIBLE
            pageLetters.visibility = View.GONE
            tabAutoBtn.background = makeRoundedBg("#4CAF50", 14f)
            tabLettersBtn.background = makeRoundedBg("#1B5E20", 14f)
        } else {
            pageAutoType.visibility = View.GONE
            pageLetters.visibility = View.VISIBLE
            tabAutoBtn.background = makeRoundedBg("#1B5E20", 14f)
            tabLettersBtn.background = makeRoundedBg("#4CAF50", 14f)
        }
    }
    private fun buildAutoTypePage(): LinearLayout {
        val mainLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#181818"))
            setPadding(12, 12, 12, 14)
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
    private fun createGboardKey(
        mainChar: String,
        subChar: String = "",
        bgColor: String = "#66BB6A",
        textSizeSp: Float = 19f,
        onLongAction: (() -> Unit)? = null,
        onClickAction: () -> Unit
    ): FrameLayout {
        val box = FrameLayout(this).apply {
            background = makeRoundedBg(bgColor, 18f)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onClickAction()
            }
            if (onLongAction != null || subChar.isNotEmpty()) {
                setOnLongClickListener {
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    if (onLongAction != null) {
                        onLongAction()
                    } else if (subChar.isNotEmpty()) {
                        currentInputConnection?.commitText(subChar, 1)
                    }
                    true
                }
            }
        }

        val mainTv = TextView(this).apply {
            text = mainChar
            textSize = textSizeSp
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 18, 0, 18)
        }
        box.addView(mainTv, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.CENTER
        ))

        if (subChar.isNotEmpty()) {
            val subTv = TextView(this).apply {
                text = subChar
                textSize = 9.5f
                setTextColor(Color.parseColor("#E8F5E9"))
                setPadding(6, 2, 6, 0)
            }
            box.addView(subTv, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.END
            ))
        }
        return box
    }

    private fun rebuildLettersKeys() {
        pageLetters.removeAllViews()

        val numRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val numParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(3, 3, 3, 4)
        }
        for (n in listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")) {
            numRow.addView(createGboardKey(n, "", "#66BB6A", 17f) {
                currentInputConnection?.commitText(n, 1)
            }, numParams)
        }
        pageLetters.addView(numRow)

        if (keyboardLangMode == 0) {
            val r1 = listOf(
                "ض" to "%", "ص" to "×", "ث" to "÷", "ق" to "=", "ف" to "]",
                "غ" to "[", "ع" to "}", "ه" to "{", "خ" to "؛", "ح" to "،", "ج" to "ـ"
            )
            val r2 = listOf(
                "ش" to "ّ", "س" to "@", "ي" to "#", "ب" to "$", "ل" to "&",
                "ا" to "أ", "ت" to "+", "ن" to "-", "م" to "(", "ك" to ")", "ط" to "«"
            )
            val r3 = listOf(
                "ذ" to "ً", "ء" to "*", "ؤ" to "\"", "ر" to "'", "ى" to ":",
                "ة" to "!", "و" to "؟", "ز" to "؛", "ظ" to "،", "د" to "»"
            )

            for ((rowIdx, rowList) in listOf(r1, r2, r3).withIndex()) {
                val rowLayout = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                }
                val kParam = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(3, 4, 3, 4)
                }
                for ((ch, sub) in rowList) {
                    rowLayout.addView(createGboardKey(ch, sub, "#66BB6A", 18.5f) {
                        currentInputConnection?.commitText(ch, 1)
                    }, kParam)
                }
                if (rowIdx == 2) {
                    val delParam = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f).apply {
                        setMargins(3, 4, 3, 4)
                    }
                    rowLayout.addView(createGboardKey("⌫", "", "#4CAF50", 18f,
                        onLongAction = { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) },
                        onClickAction = { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) }
                    ), delParam)
                }
                pageLetters.addView(rowLayout)
            }
        } else if (keyboardLangMode == 1) {
            val enRows = listOf(
                listOf("q" to "1", "w" to "2", "e" to "3", "r" to "4", "t" to "5", "y" to "6", "u" to "7", "i" to "8", "o" to "9", "p" to "0"),
                listOf("a" to "@", "s" to "#", "d" to "$", "f" to "_", "g" to "&", "h" to "-", "j" to "+", "k" to "(", "l" to ")"),
                listOf("z" to "*", "x" to "\"", "c" to "'", "v" to ":", "b" to ";", "n" to "!", "m" to "?")
            )
            for ((idx, r) in enRows.withIndex()) {
                val rowLayout = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                }
                if (idx == 2) {
                    val shiftParam = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.35f).apply {
                        setMargins(3, 4, 3, 4)
                    }
                    rowLayout.addView(createGboardKey(if (isShiftOn) "⬆" else "⇧", "", "#4CAF50", 18f) {
                        isShiftOn = !isShiftOn
                        rebuildLettersKeys()
                    }, shiftParam)
                }
                val kParam = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(3, 4, 3, 4)
                }
                for ((ch, sub) in r) {
                    val shown = if (isShiftOn) ch.uppercase() else ch
                    rowLayout.addView(createGboardKey(shown, sub, "#66BB6A", 18.5f) {
                        currentInputConnection?.commitText(shown, 1)
                        if (isShiftOn) {
                            isShiftOn = false
                            rebuildLettersKeys()
                        }
                    }, kParam)
                }
                if (idx == 2) {
                    val delParam = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.35f).apply {
                        setMargins(3, 4, 3, 4)
                    }
                    rowLayout.addView(createGboardKey("⌫", "", "#4CAF50", 18f) {
                        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                    }, delParam)
                }
                pageLetters.addView(rowLayout)
            }
        } else if (keyboardLangMode == 2) {
            val symRows = listOf(
                listOf("@", "#", "$", "_", "&", "-", "+", "(", ")", "/"),
                listOf("*", "\"", "'", ":", ";", "!", "?", "،", "؟", "\\"),
                listOf("~", "`", "|", "•", "√", "π", "÷", "×", "§", "Δ")
            )
            for ((idx, r) in symRows.withIndex()) {
                val rowLayout = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                }
                val kParam = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(3, 4, 3, 4)
                }
                for (s in r) {
                    rowLayout.addView(createGboardKey(s, "", "#66BB6A", 18f) {
                        currentInputConnection?.commitText(s, 1)
                    }, kParam)
                }
                if (idx == 2) {
                    val delParam = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f).apply {
                        setMargins(3, 4, 3, 4)
                    }
                    rowLayout.addView(createGboardKey("⌫", "", "#4CAF50", 18f) {
                        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                    }, delParam)
                }
                pageLetters.addView(rowLayout)
            }
        } else {
            val emojiRows = listOf(
                listOf("😀", "😂", "🥰", "😍", "😊", "🙏", "👍", "❤️", "🌹", "✨"),
                listOf("😭", "😅", "🤔", "😎", "🥳", "🤝", "👏", "🔥", "💯", "🎉"),
                listOf("🤲", "🌙", "⭐", "☀️", "📌", "✅", "❌", "⚠️", "📷", "⌨️")
            )
            for (r in emojiRows) {
                val rowLayout = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                }
                val kParam = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(3, 4, 3, 4)
                }
                for (em in r) {
                    rowLayout.addView(createGboardKey(em, "", "#66BB6A", 19f) {
                        currentInputConnection?.commitText(em, 1)
                    }, kParam)
                }
                pageLetters.addView(rowLayout)
            }
        }
        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val pSym = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f).apply { setMargins(3, 5, 3, 2) }
        val pIcon = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.1f).apply { setMargins(3, 5, 3, 2) }
        val pSpace = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 3.8f).apply { setMargins(3, 5, 3, 2) }
        val pEnter = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.5f).apply { setMargins(3, 5, 3, 2) }

        val symBtnLabel = if (keyboardLangMode == 2) "أبج" else "؟123"
        bottomRow.addView(createGboardKey(symBtnLabel, "", "#4CAF50", 14f) {
            keyboardLangMode = if (keyboardLangMode == 2) 0 else 2
            rebuildLettersKeys()
        }, pSym)

        bottomRow.addView(createGboardKey("☺", "", "#4CAF50", 16f) {
            keyboardLangMode = if (keyboardLangMode == 3) 0 else 3
            rebuildLettersKeys()
        }, pIcon)

        bottomRow.addView(createGboardKey("🌐", "", "#4CAF50", 16f) {
            keyboardLangMode = if (keyboardLangMode == 1) 0 else 1
            rebuildLettersKeys()
        }, pIcon)

        val spaceTitle = if (keyboardLangMode == 1) "English" else "العربية"
        bottomRow.addView(createGboardKey(spaceTitle, "", "#66BB6A", 14f) {
            currentInputConnection?.commitText(" ", 1)
        }, pSpace)

        bottomRow.addView(createGboardKey(".", "،", "#4CAF50", 18f) {
            currentInputConnection?.commitText(".", 1)
        }, pIcon)

        bottomRow.addView(createGboardKey("↵", "", "#1B5E20", 18f) {
            currentInputConnection?.commitText("\n", 1)
        }, pEnter)

        pageLetters.addView(bottomRow)
    }

        private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()

    private fun createGboardKey(
        mainChar: String,
        subChar: String = "",
        bgColor: String = "#66BB6A",
        textSizeSp: Float = 18f,
        onLongAction: (() -> Unit)? = null,
        onClickAction: () -> Unit
    ): FrameLayout {
        val box = FrameLayout(this).apply {
            background = makeRoundedBg(bgColor, 14f)
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            isClickable = true
            isFocusable = true
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onClickAction()
            }
            if (onLongAction != null || subChar.isNotEmpty()) {
                setOnLongClickListener {
                    performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    if (onLongAction != null) {
                        onLongAction()
                    } else if (subChar.isNotEmpty()) {
                        currentInputConnection?.commitText(subChar, 1)
                    }
                    true
                }
            }
        }

        val mainTv = TextView(this).apply {
            text = mainChar
            textSize = textSizeSp
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            includeFontPadding = false
        }
        box.addView(mainTv, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
            Gravity.CENTER
        ))

        if (subChar.isNotEmpty()) {
            val subTv = TextView(this).apply {
                text = subChar
                textSize = 9f
                setTextColor(Color.parseColor("#E8F5E9"))
                setPadding(0, 2, 5, 0)
            }
            box.addView(subTv, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.RIGHT
            ))
        }
        return box
    }
    private fun rebuildLettersKeys() {
        pageLetters.removeAllViews()
        pageLetters.layoutDirection = View.LAYOUT_DIRECTION_LTR

        val keyHeight = dpToPx(44)
        val numHeight = dpToPx(38)

        val numRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER
        }
        val numParams = LinearLayout.LayoutParams(0, numHeight, 1f).apply {
            setMargins(2, 2, 2, 4)
        }
        for (n in listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")) {
            numRow.addView(createGboardKey(n, "", "#558B2F", 16f) {
                currentInputConnection?.commitText(n, 1)
            }, numParams)
        }
        pageLetters.addView(numRow)

        if (keyboardLangMode == 0) {
            val r1 = listOf(
                "ض" to "%", "ص" to "×", "ث" to "÷", "ق" to "=", "ف" to "]", "غ" to "[",
                "ع" to "}", "ه" to "{", "خ" to "؛", "ح" to "،", "ج" to "ـ", "د" to "~"
            )
            val r2 = listOf(
                "ش" to "ّ", "س" to "@", "ي" to "#", "ب" to "$", "ل" to "&", "ا" to "أ",
                "ت" to "+", "ن" to "-", "م" to "(", "ك" to ")", "ط" to "«"
            )
            val r3 = listOf(
                "ئ" to "ً", "ء" to "*", "ؤ" to "\"", "ر" to "'", "لا" to "لأ",
                "ى" to ":", "ة" to "!", "و" to "؟", "ز" to "؛", "ظ" to "،", "ذ" to "»"
            )

            for ((rowIdx, rowList) in listOf(r1, r2, r3).withIndex()) {
                val rowLayout = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                    gravity = Gravity.CENTER
                }
                if (rowIdx == 1) {
                    rowLayout.addView(View(this), LinearLayout.LayoutParams(0, keyHeight, 0.35f))
                }
                val kParam = LinearLayout.LayoutParams(0, keyHeight, 1f).apply {
                    setMargins(2, 3, 2, 3)
                }
                for ((ch, sub) in rowList) {
                    rowLayout.addView(createGboardKey(ch, sub, "#66BB6A", 17.5f) {
                        currentInputConnection?.commitText(ch, 1)
                    }, kParam)
                }
                if (rowIdx == 1) {
                    rowLayout.addView(View(this), LinearLayout.LayoutParams(0, keyHeight, 0.35f))
                }
                if (rowIdx == 2) {
                    val delParam = LinearLayout.LayoutParams(0, keyHeight, 1.45f).apply {
                        setMargins(2, 3, 2, 3)
                    }
                    rowLayout.addView(createGboardKey("⌫", "", "#4CAF50", 17f,
                        onLongAction = { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) },
                        onClickAction = { sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL) }
                    ), delParam)
                }
                pageLetters.addView(rowLayout)
            }
        }
        else if (keyboardLangMode == 1) {
            val enRows = listOf(
                listOf("q" to "1", "w" to "2", "e" to "3", "r" to "4", "t" to "5", "y" to "6", "u" to "7", "i" to "8", "o" to "9", "p" to "0"),
                listOf("a" to "@", "s" to "#", "d" to "$", "f" to "_", "g" to "&", "h" to "-", "j" to "+", "k" to "(", "l" to ")"),
                listOf("z" to "*", "x" to "\"", "c" to "'", "v" to ":", "b" to ";", "n" to "!", "m" to "?")
            )
            for ((idx, r) in enRows.withIndex()) {
                val rowLayout = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                    gravity = Gravity.CENTER
                }
                if (idx == 1) {
                    rowLayout.addView(View(this), LinearLayout.LayoutParams(0, keyHeight, 0.45f))
                }
                if (idx == 2) {
                    val shiftParam = LinearLayout.LayoutParams(0, keyHeight, 1.4f).apply {
                        setMargins(2, 3, 2, 3)
                    }
                    rowLayout.addView(createGboardKey(if (isShiftOn) "⬆" else "⇧", "", "#4CAF50", 17f) {
                        isShiftOn = !isShiftOn
                        rebuildLettersKeys()
                    }, shiftParam)
                }
                val kParam = LinearLayout.LayoutParams(0, keyHeight, 1f).apply {
                    setMargins(2, 3, 2, 3)
                }
                for ((ch, sub) in r) {
                    val shown = if (isShiftOn) ch.uppercase() else ch
                    rowLayout.addView(createGboardKey(shown, sub, "#66BB6A", 18f) {
                        currentInputConnection?.commitText(shown, 1)
                        if (isShiftOn) {
                            isShiftOn = false
                            rebuildLettersKeys()
                        }
                    }, kParam)
                }
                if (idx == 1) {
                    rowLayout.addView(View(this), LinearLayout.LayoutParams(0, keyHeight, 0.45f))
                }
                if (idx == 2) {
                    val delParam = LinearLayout.LayoutParams(0, keyHeight, 1.4f).apply {
                        setMargins(2, 3, 2, 3)
                    }
                    rowLayout.addView(createGboardKey("⌫", "", "#4CAF50", 17f) {
                        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                    }, delParam)
                }
                pageLetters.addView(rowLayout)
            }
        } else if (keyboardLangMode == 2) {
            val symRows = listOf(
                listOf("@", "#", "$", "_", "&", "-", "+", "(", ")", "/"),
                listOf("*", "\"", "'", ":", ";", "!", "?", "،", "؟", "\\"),
                listOf("~", "`", "|", "•", "√", "π", "÷", "×", "§", "Δ")
            )
            for ((idx, r) in symRows.withIndex()) {
                val rowLayout = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                    gravity = Gravity.CENTER
                }
                val kParam = LinearLayout.LayoutParams(0, keyHeight, 1f).apply {
                    setMargins(2, 3, 2, 3)
                }
                for (s in r) {
                    rowLayout.addView(createGboardKey(s, "", "#66BB6A", 17.5f) {
                        currentInputConnection?.commitText(s, 1)
                    }, kParam)
                }
                if (idx == 2) {
                    val delParam = LinearLayout.LayoutParams(0, keyHeight, 1.4f).apply {
                        setMargins(2, 3, 2, 3)
                    }
                    rowLayout.addView(createGboardKey("⌫", "", "#4CAF50", 17f) {
                        sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                    }, delParam)
                }
                pageLetters.addView(rowLayout)
            }
        } else {
            val emojiRows = listOf(
                listOf("😀", "😂", "🥰", "😍", "😊", "🙏", "👍", "❤️", "🌹", "✨"),
                listOf("😭", "😅", "🤔", "😎", "🥳", "🤝", "👏", "🔥", "💯", "🎉"),
                listOf("🤲", "🌙", "⭐", "☀️", "📌", "✅", "❌", "⚠️", "📷", "⌨️")
            )
            for (r in emojiRows) {
                val rowLayout = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = View.LAYOUT_DIRECTION_LTR
                    gravity = Gravity.CENTER
                }
                val kParam = LinearLayout.LayoutParams(0, keyHeight, 1f).apply {
                    setMargins(2, 3, 2, 3)
                }
                for (em in r) {
                    rowLayout.addView(createGboardKey(em, "", "#66BB6A", 18f) {
                        currentInputConnection?.commitText(em, 1)
                    }, kParam)
                }
                pageLetters.addView(rowLayout)
            }
        }
        val bottomRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            gravity = Gravity.CENTER
        }
        val pSym = LinearLayout.LayoutParams(0, keyHeight, 1.4f).apply { setMargins(2, 4, 2, 2) }
        val pIcon = LinearLayout.LayoutParams(0, keyHeight, 1.1f).apply { setMargins(2, 4, 2, 2) }
        val pSpace = LinearLayout.LayoutParams(0, keyHeight, 3.8f).apply { setMargins(2, 4, 2, 2) }
        val pEnter = LinearLayout.LayoutParams(0, keyHeight, 1.5f).apply { setMargins(2, 4, 2, 2) }

        val symBtnLabel = if (keyboardLangMode == 2) "أبج" else "؟123"
        bottomRow.addView(createGboardKey(symBtnLabel, "", "#4CAF50", 13.5f) {
            keyboardLangMode = if (keyboardLangMode == 2) 0 else 2
            rebuildLettersKeys()
        }, pSym)

        bottomRow.addView(createGboardKey("☺", "", "#4CAF50", 16f) {
            keyboardLangMode = if (keyboardLangMode == 3) 0 else 3
            rebuildLettersKeys()
        }, pIcon)

        bottomRow.addView(createGboardKey("🌐", "", "#4CAF50", 16f) {
            keyboardLangMode = if (keyboardLangMode == 1) 0 else 1
            rebuildLettersKeys()
        }, pIcon)

        val spaceTitle = if (keyboardLangMode == 1) "English" else "العربية"
        bottomRow.addView(createGboardKey(spaceTitle, "", "#66BB6A", 14f) {
            currentInputConnection?.commitText(" ", 1)
        }, pSpace)

        bottomRow.addView(createGboardKey(".", "،", "#4CAF50", 18f) {
            currentInputConnection?.commitText(".", 1)
        }, pIcon)

        bottomRow.addView(createGboardKey("↵", "", "#1B5E20", 18f) {
            currentInputConnection?.commitText("\n", 1)
        }, pEnter)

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
