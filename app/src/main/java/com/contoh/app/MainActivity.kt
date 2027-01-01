package com.contoh.app

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.util.Base64
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private val repo = "redratefs-star/hasil-ai"
    private val path = "app/src/main/java/com/contoh/app/MainActivity.kt"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val simpan = getSharedPreferences("kunci", MODE_PRIVATE)
        val layar = LinearLayout(this)
        layar.orientation = LinearLayout.VERTICAL
        layar.setPadding(40, 100, 40, 40)

        fun kolom(judul: String, isi: String, rahasia: Boolean = false): EditText {
            val e = EditText(this)
            e.hint = judul
            if (rahasia) e.inputType =
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            e.setText(isi)
            layar.addView(e)
            return e
        }
        fun tombol(judul: String): Button {
            val b = Button(this)
            b.text = judul
            layar.addView(b)
            return b
        }

        val gemini = kolom("API key Gemini", simpan.getString("gemini", "")!!, true)
        val github = kolom("Token GitHub", simpan.getString("github", "")!!, true)
        val model = kolom("Model", simpan.getString("model", "gemini-3.8-flash")!!)
        val perintah = kolom("Mau bikin aplikasi apa?", "")
        val buat = tombol("BUAT APK")
        val lihat = tombol("Lihat hasil build")
        val status = TextView(this)
        layar.addView(status)
        val gulir = ScrollView(this)
        gulir.addView(layar)
        setContentView(gulir)

        lihat.setOnClickListener {
            startActivity(Intent(Intent.ACTION_VIEW,
                Uri.parse("https://github.com/$repo/actions")))
        }

        buat.setOnClickListener {
            val kg = gemini.text.toString().trim()
            val gh = github.text.toString().trim()
            val m = model.text.toString().trim()
            val minta = perintah.text.toString().trim()
            if (kg.isEmpty() || gh.isEmpty() || minta.isEmpty()) {
                status.text = "Isi dulu kunci dan perintahnya."
                return@setOnClickListener
            }
            simpan.edit().putString("gemini", kg).putString("github", gh)
                .putString("model", m).apply()
            buat.isEnabled = false
            status.text = "AI sedang menulis kode..."
            thread {
                val pesan = try {
                    val kode = tanyaAI(kg, m, minta)
                    runOnUiThread { status.text = "Mengirim ke GitHub..." }
                    kirim(gh, kode)
                    "Terkirim! Tunggu beberapa menit, lalu tekan 'Lihat hasil build'."
                } catch (e: Exception) {
                    "Gagal: ${e.message}"
                }
                runOnUiThread {
                    status.text = pesan
                    buat.isEnabled = true
                }
            }
        }
    }

    private fun http(url: String, metode: String, header: Map<String, String>,
                     isi: String? = null): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = metode
        c.connectTimeout = 30000
        c.readTimeout = 180000
        header.forEach { c.setRequestProperty(it.key, it.value) }
        if (isi != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(isi.toByteArray()) }
        }
        val kodeHttp = c.responseCode
        val aliran = if (kodeHttp < 300) c.inputStream else c.errorStream
        val teks = aliran?.bufferedReader()?.use { it.readText() } ?: ""
        if (kodeHttp >= 300) throw Exception("HTTP $kodeHttp ${teks.take(300)}")
        return teks
    }

    private fun tanyaAI(kunci: String, model: String, minta: String): String {
        val aturan = "Tulis SATU file MainActivity.kt untuk Android. " +
            "Baris pertama: package com.contoh.app. Nama class MainActivity, " +
            "turunan android.app.Activity. Tanpa AndroidX, tanpa library luar, " +
            "tanpa XML atau R, tanpa internet dan izin khusus. Buat UI lewat kode. " +
            "Balas HANYA kode Kotlin. Permintaan: $minta"
        val badan = JSONObject().put("contents", JSONArray().put(
            JSONObject().put("parts", JSONArray().put(JSONObject().put("text", aturan)))))
        val jawab = http(
            "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent",
            "POST", mapOf("x-goog-api-key" to kunci), badan.toString())
        val bagian = JSONObject(jawab).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts")
        val teks = (0 until bagian.length())
            .joinToString("") { bagian.getJSONObject(it).optString("text") }
        val kode = teks.lines().filterNot { it.trim().startsWith("```") }
            .joinToString("\n").trim()
        if (!kode.contains("class MainActivity")) throw Exception("Jawaban AI bukan kode")
        return kode
    }

    private fun kirim(token: String, kode: String) {
        val url = "https://api.github.com/repos/$repo/contents/$path"
        val header = mapOf("Authorization" to "Bearer $token",
            "Accept" to "application/vnd.github+json")
        val sha = JSONObject(http(url, "GET", header)).getString("sha")
        val badan = JSONObject().put("message", "Aplikasi baru dari AI").put("sha", sha)
            .put("content", Base64.encodeToString(kode.toByteArray(), Base64.NO_WRAP))
        http(url, "PUT", header, badan.toString())
    }
}
