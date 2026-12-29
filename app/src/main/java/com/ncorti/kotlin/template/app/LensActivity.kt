package com.ncorti.kotlin.template.app

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.*
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

data class WordBox(
    val text: String,
    val rect: Rect,
    var isSelected: Boolean = false
)

class LensActivity : Activity() {

    companion object {
        var capturedBitmap: Bitmap? = null
    }

    private lateinit var overlayView: LensOverlayView
    private lateinit var statusBanner: TextView
    private val wordBoxes = mutableListOf<WordBox>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val bitmap = capturedBitmap
        if (bitmap == null) {
            Toast.makeText(this, "لم يتم العثور على صورة للشاشة", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        overlayView = LensOverlayView(this, bitmap, wordBoxes)
        root.addView(overlayView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))

        statusBanner = TextView(this).apply {
            text = "⏳ جاري تحليل الصفحة والتعرف على النصوص..."
            setBackgroundColor(Color.parseColor("#CC181818"))
            setTextColor(Color.WHITE)
            textSize = 14f
            gravity = Gravity.CENTER
            setPadding(24, 36, 24, 24)
        }
        root.addView(statusBanner, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.TOP
        ))

        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#DD181818"))
            setPadding(16, 16, 16, 24)
            gravity = Gravity.CENTER
        }

        val btnParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
            setMargins(8, 0, 8, 0)
        }

        val btnSelectAll = Button(this).apply {
            text = "تحديد الكل"
            setBackgroundColor(Color.parseColor("#455A64"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                val allSelected = wordBoxes.all { it.isSelected }
                wordBoxes.forEach { it.isSelected = !allSelected }
                overlayView.invalidate()
            }
        }

        val btnConfirm = Button(this).apply {
            text = "✅ نسخ واعتماد المحدد"
            setBackgroundColor(Color.parseColor("#2E7D32"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                val selectedText = wordBoxes.filter { it.isSelected }.joinToString(" ") { it.text }
                if (selectedText.isNotEmpty()) {
                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("LensText", selectedText))
                    AutoTypeService.pendingOcrText = selectedText
                    Toast.makeText(this@LensActivity, "✅ تم نسخ النص المحدد! افتح الكيبورد واضغط ابدأ", Toast.LENGTH_LONG).show()
                    capturedBitmap = null
                    finish()
                } else {
                    Toast.makeText(this@LensActivity, "اسحب إصبعك لتظليل الكلمات أولاً!", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val btnCancel = Button(this).apply {
            text = "✖ إغلاق"
            setBackgroundColor(Color.parseColor("#C62828"))
            setTextColor(Color.WHITE)
            setOnClickListener {
                capturedBitmap = null
                finish()
            }
        }

        bottomBar.addView(btnSelectAll, btnParams)
        bottomBar.addView(btnConfirm, btnParams)
        bottomBar.addView(btnCancel, btnParams)

        root.addView(bottomBar, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        ))

        setContentView(root)
        runLocalOcr(bitmap)
    }
    private fun runLocalOcr(bitmap: Bitmap) {
        thread {
            try {
                val tessDir = File(filesDir, "tesseract")
                val tessDataDir = File(tessDir, "tessdata")
                if (!tessDataDir.exists()) tessDataDir.mkdirs()

                val araFile = File(tessDataDir, "ara.traineddata")
                if (araFile.exists() && araFile.length() < 500_000L) {
                    araFile.delete()
                }

                if (!araFile.exists()) {
                    runOnUiThread {
                        statusBanner.text = "📥 جاري تحميل القاموس العربي (0%)..."
                    }
                    val host = "raw.githubusercontent" + ".com"
val path = "/tesseract-ocr/tessdata_fast/main/ara.traineddata"
val url = URL("https://$host$path")



                    val conn = (url.openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = true
                        connectTimeout = 15000
                        readTimeout = 30000
                        setRequestProperty("User-Agent", "AutoTypeKeyboard")
                    }
                    conn.connect()

                    val totalSize = conn.contentLength
                    val tempFile = File(tessDataDir, "ara.traineddata.tmp")
                    conn.inputStream.use { input ->
                        FileOutputStream(tempFile).use { output ->
                            val buffer = ByteArray(8192)
                            var downloaded = 0L
                            var lastPercent = -1
                            var bytesRead: Int
                            while (input.read(buffer).also { bytesRead = it } != -1) {
                                output.write(buffer, 0, bytesRead)
                                downloaded += bytesRead
                                if (totalSize > 0) {
                                    val percent = ((downloaded * 100) / totalSize).toInt()
                                    if (percent != lastPercent && percent % 5 == 0) {
                                        lastPercent = percent
                                        runOnUiThread {
                                            statusBanner.text = "📥 جاري تحميل القاموس العربي ($percent%)..."
                                        }
                                    }
                                }
                            }
                        }
                    }
                    tempFile.renameTo(araFile)
                }

                runOnUiThread {
                    statusBanner.text = "🔍 جاري مسح الكلمات على الشاشة..."
                }

                val tess = TessBaseAPI()
                tess.init(tessDir.absolutePath, "ara")
                tess.setImage(bitmap)
                tess.utF8Text

                val iterator = tess.resultIterator
                val level = TessBaseAPI.PageIteratorLevel.RIL_WORD
                val detected = mutableListOf<WordBox>()

                if (iterator != null) {
                    iterator.begin()
                    do {
                        val word = iterator.getUTF8Text(level)?.trim()
                        val box = iterator.getBoundingRect(level)
                        if (!word.isNullOrEmpty() && box != null) {
                            detected.add(WordBox(word, box))
                        }
                    } while (iterator.next(level))
                    iterator.delete()
                }
                tess.recycle()

                runOnUiThread {
                    wordBoxes.clear()
                    wordBoxes.addAll(detected)
                    overlayView.invalidate()
                    if (detected.isNotEmpty()) {
                        statusBanner.text = "👆 اسحب إصبعك فوق الكلمات لتحديدها (تم كشف ${detected.size} كلمة)"
                    } else {
                        statusBanner.text = "لم يتم العثور على نص واضح في هذه الصفحة"
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    statusBanner.text = "⚠️ خطأ: ${e.localizedMessage ?: "تأكد من الاتصال بالإنترنت"}"
                }
            }
        }
    }

        inner class LensOverlayView(
        context: Context,
        private val bitmap: Bitmap,
        private val boxes: List<WordBox>
    ) : View(context) {

        private val boxBorderPaint = Paint().apply {
            color = Color.argb(90, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
        }

        private val unselectedFillPaint = Paint().apply {
            color = Color.argb(30, 255, 255, 255)
            style = Paint.Style.FILL
        }

        private val selectedFillPaint = Paint().apply {
            color = Color.argb(140, 33, 150, 243)
            style = Paint.Style.FILL
        }

        private var scaleXRatio = 1f
        private var scaleYRatio = 1f
        private var offsetX = 0f
        private var offsetY = 0f
        private val destRect = RectF()

        private var anchorIndex = -1
        private var isDragging = false

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val viewW = width.toFloat()
            val viewH = height.toFloat()
            val bmpW = bitmap.width.toFloat()
            val bmpH = bitmap.height.toFloat()

            val scale = minOf(viewW / bmpW, viewH / bmpH)
            val drawnW = bmpW * scale
            val drawnH = bmpH * scale
            offsetX = (viewW - drawnW) / 2f
            offsetY = (viewH - drawnH) / 2f
            scaleXRatio = scale
            scaleYRatio = scale

            destRect.set(offsetX, offsetY, offsetX + drawnW, offsetY + drawnH)
            canvas.drawBitmap(bitmap, null, destRect, null)

            for (wb in boxes) {
                val r = RectF(
                    offsetX + wb.rect.left * scaleXRatio,
                    offsetY + wb.rect.top * scaleYRatio,
                    offsetX + wb.rect.right * scaleXRatio,
                    offsetY + wb.rect.bottom * scaleYRatio
                )
                canvas.drawRoundRect(r, 8f, 8f, if (wb.isSelected) selectedFillPaint else unselectedFillPaint)
                canvas.drawRoundRect(r, 8f, 8f, boxBorderPaint)
            }
        }

        private fun findWordIndexAt(x: Float, y: Float): Int {
            val imgX = ((x - offsetX) / scaleXRatio).toInt()
            val imgY = ((y - offsetY) / scaleYRatio).toInt()
            val pad = 14
            for (i in boxes.indices) {
                val r = boxes[i].rect
                if (imgX >= r.left - pad && imgX <= r.right + pad &&
                    imgY >= r.top - pad && imgY <= r.bottom + pad) {
                    return i
                }
            }
            return -1
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            val idx = findWordIndexAt(event.x, event.y)
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    isDragging = false
                    if (idx != -1) {
                        anchorIndex = idx
                        boxes[idx].isSelected = !boxes[idx].isSelected
                        invalidate()
                    } else {
                        anchorIndex = -1
                    }
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (idx != -1) {
                        if (anchorIndex == -1) {
                            anchorIndex = idx
                            boxes[idx].isSelected = true
                        } else if (idx != anchorIndex) {
                            isDragging = true
                            val start = minOf(anchorIndex, idx)
                            val end = maxOf(anchorIndex, idx)
                            for (i in start..end) {
                                boxes[i].isSelected = true
                            }
                        }
                        invalidate()
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    anchorIndex = -1
                    isDragging = false
                    return true
                }
            }
            return super.onTouchEvent(event)
        }
    }
}
