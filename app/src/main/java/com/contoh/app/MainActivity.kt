package com.contoh.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.text.InputType
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private val api = "https://api.github.com/repos/redratefs-star/hasil-ai"
    private val berkas = "$api/contents/app/src/main/java/com/contoh/app/MainActivity.kt"
    private val simpan by lazy { getSharedPreferences("kunci", MODE_PRIVATE) }
    private lateinit var daftar: LinearLayout
    private lateinit var gulir: ScrollView
    private lateinit var kirimBtn: Button
    private var baru = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        baru = simpan.getBoolean("baru", true)
        val layar = LinearLayout(this)
        layar.orientation = LinearLayout.VERTICAL
        layar.fitsSystemWindows = true
        layar.setBackgroundColor(Color.parseColor("#101418"))

        val atas = LinearLayout(this)
        val setel = Button(this)
        setel.text = "Kunci"
        setel.setOnClickListener { aturKunci() }
        val mulai = Button(this)
        mulai.text = "Aplikasi baru"
        mulai.setOnClickListener {
            baru = true
            simpan.edit().putBoolean("baru", true).apply()
            daftar.removeAllViews()
            chat("Mau bikin aplikasi apa?")
        }
        atas.addView(setel)
        atas.addView(mulai)
        layar.addView(atas)

        daftar = LinearLayout(this)
        daftar.orientation = LinearLayout.VERTICAL
        daftar.setPadding(24, 24, 24, 24)
        gulir = ScrollView(this)
        gulir.addView(daftar)
        layar.addView(gulir, LinearLayout.LayoutParams(-1, 0, 1f))

        val bawah = LinearLayout(this)
        val ketik = EditText(this)
        ketik.hint = "Tulis perintah..."
        ketik.setTextColor(Color.WHITE)
        ketik.setHintTextColor(Color.GRAY)
        kirimBtn = Button(this)
        kirimBtn.text = "Kirim"
        bawah.addView(ketik, LinearLayout.LayoutParams(0, -2, 1f))
        bawah.addView(kirimBtn)
        layar.addView(bawah)
        setContentView(layar)
        chat(if (baru) "Mau bikin aplikasi apa?" else "Mau diubah apa aplikasinya?")

        kirimBtn.setOnClickListener {
            val minta = ketik.text.toString().trim()
            if (minta.isEmpty()) return@setOnClickListener
            if (kunci("gemini").isEmpty() || kunci("github").isEmpty()) {
                aturKunci()
                return@setOnClickListener
            }
            ketik.setText("")
            chat(minta, true)
            kirimBtn.isEnabled = false
            thread {
                try { proses(minta) } catch (e: Exception) { chat("Gagal: ${e.message}") }
                runOnUiThread { kirimBtn.isEnabled = true }
            }
        }
    }

    private fun kunci(nama: String) = simpan.getString(nama, "")!!

    private fun chat(teks: String, saya: Boolean = false, aksi: (() -> Unit)? = null) {
        runOnUiThread {
            val t = TextView(this)
            t.text = teks
            t.setTextColor(Color.WHITE)
            t.textSize = 16f
            t.setPadding(32, 24, 32, 24)
            val latar = GradientDrawable()
            latar.cornerRadius = 32f
            latar.setColor(Color.parseColor(
                if (aksi != null) "#1B7F3B" else if (saya) "#2563EB" else "#262C33"))
            t.background = latar
            val p = LinearLayout.LayoutParams(-2, -2)
            p.gravity = if (saya) Gravity.END else Gravity.START
            p.bottomMargin = 16
            if (aksi != null) t.setOnClickListener { aksi() }
            daftar.addView(t, p)
            gulir.post { gulir.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun aturKunci() {
        val kotak = LinearLayout(this)
        kotak.orientation = LinearLayout.VERTICAL
        val isian = listOf("gemini" to "API key Gemini", "github" to "Token GitHub",
            "model" to "Model").map { (nama, judul) ->
            val e = EditText(this)
            e.hint = judul
            if (nama != "model") e.inputType =
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            e.setText(simpan.getString(nama, if (nama == "model") "gemini-3.8-flash" else ""))
            kotak.addView(e)
            nama to e
        }
        AlertDialog.Builder(this).setTitle("Kunci").setView(kotak)
            .setPositiveButton("Simpan") { _, _ ->
                val s = simpan.edit()
                isian.forEach { s.putString(it.first, it.second.text.toString().trim()) }
                s.apply()
            }.show()
    }

    private fun proses(minta: String) {
        val file = JSONObject(github(berkas))
        var kode = String(Base64.decode(file.getString("content"), Base64.DEFAULT))
        var tugas = if (baru) "Buat aplikasi baru: $minta"
            else "Ubah kode berikut sesuai permintaan, fitur lain jangan dihapus.\n" +
                "Permintaan: $minta\nKode:\n$kode"
        var sha = file.getString("sha")
        for (coba in 1..4) {
            chat(if (coba == 1) "AI sedang menulis kode..." else "Memperbaiki error (${coba - 1}/3)...")
            kode = tanyaAI(tugas)
            val badan = JSONObject().put("message", "Dari AI").put("sha", sha).put("content",
                Base64.encodeToString(kode.toByteArray(), Base64.NO_WRAP))
            val hasil = JSONObject(github(berkas, "PUT", badan.toString()))
            sha = hasil.getJSONObject("content").getString("sha")
            baru = false
            simpan.edit().putBoolean("baru", false).apply()
            chat("Sedang di-build, tunggu beberapa menit...")
            val run = tunggu(hasil.getJSONObject("commit").getString("sha"))
            val id = run.getLong("id")
            if (run.getString("conclusion") == "success") {
                unduh(id)
                return
            }
            val job = JSONObject(github("$api/actions/runs/$id/jobs"))
                .getJSONArray("jobs").getJSONObject(0).getLong("id")
            val log = String(ambil("$api/actions/jobs/$job/logs")).lines()
            val error = log.filter { it.contains("e: ") || it.contains("error", true) }
                .joinToString("\n").takeLast(5000)
            tugas = "Kode ini gagal di-build. Perbaiki.\nError:\n$error\nKode:\n$kode"
        }
        chat("Masih error setelah 3 kali perbaikan. Coba perintah yang lebih sederhana.")
    }

    private fun tunggu(commit: String): JSONObject {
        repeat(60) {
            Thread.sleep(15000)
            val runs = JSONObject(github("$api/actions/runs?head_sha=$commit"))
                .getJSONArray("workflow_runs")
            if (runs.length() > 0 && runs.getJSONObject(0).getString("status") == "completed")
                return runs.getJSONObject(0)
        }
        throw Exception("Build terlalu lama, cek tab Actions")
    }

    private fun unduh(id: Long) {
        chat("Build berhasil, mengunduh APK...")
        val url = JSONObject(github("$api/actions/runs/$id/artifacts"))
            .getJSONArray("artifacts").getJSONObject(0).getString("archive_download_url")
        val zip = ZipInputStream(ByteArrayInputStream(ambil(url)))
        while (true) {
            val isi = zip.nextEntry ?: break
            if (!isi.name.endsWith(".apk")) continue
            val data = ContentValues()
            data.put(MediaStore.Downloads.DISPLAY_NAME, "ai-$id.apk")
            data.put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
            val uri: Uri = contentResolver.insert(
                MediaStore.Downloads.EXTERNAL_CONTENT_URI, data)!!
            contentResolver.openOutputStream(uri)!!.use { zip.copyTo(it) }
            chat("APK siap di folder Download. Ketuk di sini untuk install.", false) {
                val i = Intent(Intent.ACTION_VIEW)
                i.setDataAndType(uri, "application/vnd.android.package-archive")
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                startActivity(i)
            }
            return
        }
        throw Exception("APK tidak ada di hasil build")
    }

    private fun github(url: String, metode: String = "GET", isi: String? = null) =
        String(ambil(url, metode, mapOf("Authorization" to "Bearer ${kunci("github")}",
            "Accept" to "application/vnd.github+json"), isi))

    // Token tidak ikut dikirim ke alamat redirect (penyimpanan file GitHub)
    private fun ambil(url: String, metode: String = "GET",
        header: Map<String, String> = mapOf("Authorization" to "Bearer ${kunci("github")}"),
        isi: String? = null): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = metode
        c.instanceFollowRedirects = false
        c.connectTimeout = 30000
        c.readTimeout = 180000
        header.forEach { c.setRequestProperty(it.key, it.value) }
        if (isi != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(isi.toByteArray()) }
        }
        val status = c.responseCode
        if (status in 300..399) return ambil(c.getHeaderField("Location"), "GET", emptyMap())
        if (status >= 400) throw Exception(
            "HTTP $status ${c.errorStream?.bufferedReader()?.readText()?.take(300)}")
        return c.inputStream.use { it.readBytes() }
    }

    private fun tanyaAI(tugas: String): String {
        val aturan = "Balas HANYA isi satu file MainActivity.kt (Kotlin). " +
            "package com.contoh.app, class MainActivity turunan android.app.Activity. " +
            "Tanpa AndroidX, library luar, XML, R, internet, atau izin khusus. " +
            "UI dibuat lewat kode.\n$tugas"
        val badan = JSONObject().put("contents", JSONArray().put(
            JSONObject().put("parts", JSONArray().put(JSONObject().put("text", aturan)))))
        val model = simpan.getString("model", "gemini-3.8-flash")
        val jawab = String(ambil(
            "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent",
            "POST", mapOf("x-goog-api-key" to kunci("gemini")), badan.toString()))
        val bagian = JSONObject(jawab).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts")
        val kode = (0 until bagian.length())
            .joinToString("") { bagian.getJSONObject(it).optString("text") }
            .lines().filterNot { it.trim().startsWith("```") }.joinToString("\n").trim()
        if (!kode.contains("class MainActivity")) throw Exception("Jawaban AI bukan kode")
        return kode
    }
}
