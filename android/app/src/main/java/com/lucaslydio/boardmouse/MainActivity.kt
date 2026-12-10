package com.lucaslydio.boardmouse

import android.app.Activity
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.Gravity
import android.widget.*
import java.io.BufferedWriter
import java.io.OutputStreamWriter
import java.net.Socket
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class MainActivity : Activity() {
    private val io = Executors.newSingleThreadExecutor()
    @Volatile private var writer: BufferedWriter? = null
    private lateinit var status: TextView
    private lateinit var host: EditText
    private lateinit var port: EditText
    private var lastX = 0f
    private var lastY = 0f

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(20, 24, 20, 20) }
        root.addView(TextView(this).apply { text = "BoardMouse"; textSize = 28f; gravity = Gravity.CENTER; setPadding(0, 0, 0, 16) })
        host = EditText(this).apply { hint = "Computer IP address"; setSingleLine() }
        port = EditText(this).apply { hint = "Port"; setSingleLine(); inputType = 2; setText("8765") }
        root.addView(host); root.addView(port)
        root.addView(Button(this).apply { text = "Connect"; setOnClickListener { connect() } })
        status = TextView(this).apply { text = "Not connected"; gravity = Gravity.CENTER; setPadding(0, 10, 0, 10) }
        root.addView(status)
        val pad = TrackpadView().apply { setBackgroundColor(0xff202833.toInt()) }
        root.addView(pad, LinearLayout.LayoutParams(-1, 0, 1f))
        val buttons = LinearLayout(this).apply { gravity = Gravity.CENTER; orientation = LinearLayout.HORIZONTAL }
        buttons.addView(Button(this).apply { text = "Left click"; setOnClickListener { send("click", "\"button\":\"left\"") } }, LinearLayout.LayoutParams(0, -2, 1f))
        buttons.addView(Button(this).apply { text = "Right click"; setOnClickListener { send("click", "\"button\":\"right\"") } }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(buttons)
        setContentView(root)
    }

    private fun connect() {
        val address = host.text.toString().trim()
        val p = port.text.toString().toIntOrNull() ?: 8765
        status.text = "Connecting…"
        io.execute {
            try {
                val socket = Socket(address, p)
                writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
                runOnUiThread { status.text = "Connected to $address" }
            } catch (e: Exception) {
                writer = null
                runOnUiThread { status.text = "Connection failed: ${e.message}" }
            }
        }
    }

    private fun send(type: String, fields: String) {
        io.execute {
            try { writer?.apply { write("{\"type\":\"$type\",$fields}\n"); flush() } }
            catch (_: Exception) { writer = null; runOnUiThread { status.text = "Disconnected" } }
        }
    }

    private inner class TrackpadView : View(this@MainActivity) {
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> { lastX = event.x; lastY = event.y; return true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.x - lastX) * 1.6f
                    val dy = (event.y - lastY) * 1.6f
                    lastX = event.x; lastY = event.y
                    if (dx != 0f || dy != 0f) send("move", "\"dx\":${dx.roundToInt()},\"dy\":${dy.roundToInt()}")
                    return true
                }
                MotionEvent.ACTION_UP -> { performClick(); return true }
            }
            return true
        }
        override fun performClick(): Boolean { super.performClick(); send("click", "\"button\":\"left\""); return true }
    }

    override fun onDestroy() { super.onDestroy(); io.shutdownNow() }
}
