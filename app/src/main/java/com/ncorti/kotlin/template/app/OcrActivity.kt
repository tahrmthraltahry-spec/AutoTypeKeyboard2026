package com.ncorti.kotlin.template.app

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.util.Base64
import android.widget.Toast
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

class OcrActivity : Activity() {

    private val PICK_IMAGE_REQUEST = 101

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Toast.makeText(this, "اختر صورة الصفحة أو لقطة الشاشة...", Toast.LENGTH_SHORT).show()
        val intent = Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI).apply {
            type = "image/*"
        }
        startActivityForResult(Intent.createChooser(intent, "اختر صورة الكتاب"), PICK_IMAGE_REQUEST)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == PICK_IMAGE_REQUEST && resultCode == RESULT_OK && data?.data != null) {
            val imageUri: Uri = data.data!!
            Toast.makeText(this, "⏳ جاري استخراج النص من الصورة...", Toast.LENGTH_LONG).show()
            extractTextFromImage(imageUri)
        } else {
            finish()
        }
    }

    private fun extractTextFromImage(uri: Uri) {
        thread {
            try {
                val inputStream = contentResolver.openInputStream(uri)
                val originalBitmap = BitmapFactory.decodeStream(inputStream)
                inputStream?.close()

                val maxDim = 1600
                val scale = minOf(maxDim.toFloat() / originalBitmap.width, maxDim.toFloat() / originalBitmap.height, 1f)
                val scaledBitmap = Bitmap.createScaledBitmap(
                    originalBitmap,
                    (originalBitmap.width * scale).toInt(),
                    (originalBitmap.height * scale).toInt(),
                    true
                )

                val baos = ByteArrayOutputStream()
                scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 85, baos)
                val base64Image = "data:image/jpeg;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)

                val url = URL("https://ocr.space")

                val conn = url.openConnection() as HttpURLConnection
                conn.requestMethod = "POST"
                conn.setRequestProperty("apikey", "helloworld")
                conn.doOutput = true

                val postData = "base64Image=${URLEncoder.encode(base64Image, "UTF-8")}" +
                        "&language=ara" +
                        "&isOverlayRequired=false" +
                        "&OCREngine=2"

                OutputStreamWriter(conn.outputStream).use { it.write(postData) }

                val response = conn.inputStream.bufferedReader().readText()
                val json = JSONObject(response)
                val parsedResults = json.optJSONArray("ParsedResults")

                if (parsedResults != null && parsedResults.length() > 0) {
                    val extractedText = parsedResults.getJSONObject(0).optString("ParsedText", "").trim()
                    runOnUiThread {
                        if (extractedText.isNotEmpty()) {
                            AutoTypeService.pendingOcrText = extractedText
                            Toast.makeText(this, "✅ تم استخراج النص! افتح الكيبورد واضغط ابدأ", Toast.LENGTH_LONG).show()
                        } else {
                            Toast.makeText(this, "لم يتم العثور على نص واضح في الصورة", Toast.LENGTH_SHORT).show()
                        }
                        finish()
                    }
                } else {
                    runOnUiThread {
                        Toast.makeText(this, "تعذر قراءة الصورة، حاول بلقطة أوضح", Toast.LENGTH_SHORT).show()
                        finish()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "تأكد من الاتصال بالإنترنت لاستخراج النص", Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
        }
    }
}
