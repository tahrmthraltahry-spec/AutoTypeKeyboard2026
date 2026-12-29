package com.ncorti.kotlin.template.app

import android.inputmethodservice.InputMethodService
import android.view.KeyEvent
import android.view.View
import kotlinx.coroutines.*
import kotlin.random.Random

class AutoTypeService : InputMethodService() {

    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var typingJob: Job? = null

    // متغيرات التحكم في الحالة للإصدار v3
    @Volatile var isPaused: Boolean = false
    @Volatile var isTyping: Boolean = false

    // خريطة للأحرف المجاورة لمحاكاة أخطاء لوحة المفاتيح الواقعية
    private val adjacentKeys = mapOf(
        'a' to "qwsz", 's' to "awedxz", 'd' to "serfcx", 'f' to "drtgvc",
        'e' to "wsdr", 'r' to "edft", 't' to "rfgy", 'o' to "iklp",
        'ا' to "لأإ", 'ل' to "اكت", 'م' to "نكط", 'ي' to "بسن"
    )

    override fun onCreateInputView(): View {
        return layoutInflater.inflate(R.layout.keyboard_view, null)
    }

    /**
     * بدء الكتابة التلقائية بميزات v3
     */
    fun startAutoTyping(
        rawText: String,
        baseDelayMs: Long = 80L,
        typoProbability: Double = 0.04, // نسبة الخطأ 4%
        cleanPdf: Boolean = true
    ) {
        stopAutoTyping()
        val textToType = if (cleanPdf) cleanPdfText(rawText) else rawText
        isTyping = true
        isPaused = false

        typingJob = serviceScope.launch {
            val ic = currentInputConnection ?: return@launch

            for (char in textToType) {
                // حلقة الانتظار في حال تفعيل الإيقاف المؤقت
                while (isPaused && isActive) {
                    delay(150L)
                }
                if (!isActive) break

                // 1. محاكاة الخطأ البشري والتصحيح
                if (char.isLetter() && Random.nextDouble() < typoProbability) {
                    val wrongChar = getRealisticTypo(char)
                    ic.commitText(wrongChar.toString(), 1)
                    
                    // وقفة قصيرة لإدراك الخطأ قبل الحذف
                    delay(Random.nextLong(180L, 420L))
                    sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
                    delay(Random.nextLong(90L, 180L))
                }

                // 2. كتابة الحرف الصحيح
                ic.commitText(char.toString(), 1)

                // 3. حساب التأخير البشري المتغير (أبطأ عند علامات الترقيم ونهاية الجمل)
                val dynamicDelay = calculateHumanDelay(char, baseDelayMs)
                delay(dynamicDelay)
            }
            isTyping = false
        }
    }

    fun togglePause() {
        if (isTyping) {
            isPaused = !isPaused
        }
    }

    fun stopAutoTyping() {
        typingJob?.cancel()
        isTyping = false
        isPaused = false
    }

    private fun getRealisticTypo(original: Char): Char {
        val lower = original.lowercaseChar()
        val neighbors = adjacentKeys[lower]
        return if (!neighbors.isNullOrEmpty()) {
            val picked = neighbors[Random.nextInt(neighbors.length)]
            if (original.isUpperCase()) picked.uppercaseChar() else picked
        } else {
            if (original in 'أ'..'ي') 'ـ' else 'x'
        }
    }

    private fun calculateHumanDelay(char: Char, baseDelay: Long): Long {
        val jitter = Random.nextLong(-baseDelay / 3, baseDelay / 2)
        val punctuationPause = when (char) {
            '.', '!', '?', '؟' -> Random.nextLong(300L, 650L)
            ',', ';', '،', '؛' -> Random.nextLong(150L, 300L)
            ' ' -> Random.nextLong(20L, 60L)
            else -> 0L
        }
        return (baseDelay + jitter + punctuationPause).coerceAtLeast(25L)
    }

    private fun cleanPdfText(rawText: String): String {
        return rawText
            .replace("\r\n", "\n")
            .replace(Regex("(?<!\n)\n(?!\n)"), " ")
            .replace(Regex(" {2,}"), " ")
            .replace(Regex("\\s+([.,!?;:،؛؟])"), "$1")
            .trim()
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }
}
