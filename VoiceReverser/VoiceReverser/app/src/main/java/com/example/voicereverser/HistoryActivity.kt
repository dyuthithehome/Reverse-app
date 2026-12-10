package com.example.voicereverser

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class HistoryActivity : Activity() {

    private lateinit var list: ListView
    private lateinit var empty: TextView
    private var files: MutableList<File> = mutableListOf()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_history)
        list = findViewById(R.id.list)
        empty = findViewById(R.id.tvEmpty)
        findViewById<Button>(R.id.btnBack).setOnClickListener { finish() }
        list.adapter = adapter
        list.setOnItemClickListener { _, _, pos, _ ->
            Storage.setSelected(this, files[pos])
            Toast.makeText(this, "Selected for the home screen", Toast.LENGTH_SHORT).show()
            finish()
        }
        reload()
    }

    override fun onPause() {
        super.onPause()
        Player.stop()
    }

    private fun reload() {
        files = Storage.list(this).toMutableList()
        empty.visibility = if (files.isEmpty()) View.VISIBLE else View.GONE
        adapter.notifyDataSetChanged()
    }

    private val adapter = object : BaseAdapter() {
        override fun getCount() = files.size
        override fun getItem(p: Int) = files[p]
        override fun getItemId(p: Int) = p.toLong()
        override fun getView(p: Int, convert: View?, parent: ViewGroup): View {
            val v = convert ?: LayoutInflater.from(this@HistoryActivity)
                .inflate(R.layout.item_recording, parent, false)
            val f = files[p]
            val date = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
                .format(Date(f.lastModified()))
            v.findViewById<TextView>(R.id.tvName).text = date
            v.findViewById<TextView>(R.id.tvInfo).text = "%.1f sec".format(Wav.durationSec(f))
            v.findViewById<Button>(R.id.btnItemPlay).setOnClickListener {
                Player.play(f, false) {}
            }
            v.findViewById<Button>(R.id.btnItemReverse).setOnClickListener {
                Player.play(f, true) {}
            }
            v.findViewById<Button>(R.id.btnItemDelete).setOnClickListener {
                AlertDialog.Builder(this@HistoryActivity)
                    .setMessage("Delete this recording?")
                    .setPositiveButton("Delete") { _, _ ->
                        Player.stop(); f.delete(); reload()
                    }
                    .setNegativeButton("Cancel", null).show()
            }
            return v
        }
    }
}
