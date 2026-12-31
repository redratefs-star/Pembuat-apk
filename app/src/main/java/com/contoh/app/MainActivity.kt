package com.contoh.app

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val teks = TextView(this)
        teks.text = "Halo, APK ini berhasil di-build!"
        teks.textSize = 22f
        teks.gravity = Gravity.CENTER
        setContentView(teks)
    }
}
