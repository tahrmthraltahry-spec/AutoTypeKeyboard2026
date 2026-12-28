package com.ncorti.kotlin.template.app

import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout

class AutoTypeService : InputMethodService() {

    private val handler = Handler(Looper.getMainLooper())
    private var isTyping = false
    private var textToType = ""
    private var currentIndex = 0

    override fun onCreateInputView(): View {
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#222222"))
            setPadding(20, 40, 20, 40)
        }

        val btnStart = Button(this).apply {
            text = "ابدأ الكتابة"
            setBackgroundColor(Color.parseColor("#4CAF50"))
            setTextColor(Color.WHITE)
            setOnClickListener { startAutoTyping() }
        }

        val btnStop = Button(this).apply {
            text = "إيقاف"
            setBackgroundColor(Color.parseColor("#F44336"))
            setTextColor(Color.WHITE)
            setOnClickListener { stopAutoTyping() }
        }

        val btnSwitch = Button(this).apply {
            text = "تبديل الكيبورد"
            setBackgroundColor(Color.parseColor("#2196F3"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                imm.showInputMethodPicker()
            }
        }

        val params = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(10, 0, 10, 0)
        }

        layout.addView(btnStart, params)
        layout.addView(btnStop, params)
        layout.addView(btnSwitch, params)

        return layout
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
            }
        }
    }

    private fun typeNextChar() {
        if (!isTyping || currentIndex >= textToType.length) {
            isTyping = false
            return
        }
        val charToCommit = textToType[currentIndex].toString()
        currentInputConnection?.commitText(charToCommit, 1)
        currentIndex++
        handler.postDelayed({ typeNextChar() }, 80) // سرعة الكتابة: 80 مللي ثانية لكل حرف
    }

    private fun stopAutoTyping() {
        isTyping = false
        handler.removeCallbacksAndMessages(null)
    }
}
