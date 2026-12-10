package com.lucaslydio.boardmouse

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewConfiguration
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.*
import java.io.BufferedWriter
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import kotlin.math.roundToInt

class MainActivity : Activity() {
    private val io = Executors.newSingleThreadExecutor()
    @Volatile private var writer: BufferedWriter? = null
    @Volatile private var connection: Socket? = null
    private lateinit var status: TextView
    private lateinit var settingsButton: TextView
    private var hostAddress = ""
    private var serverPort = 8765
    private var lastX = 0f
    private var lastY = 0f
    private val bg = Color.rgb(13, 17, 23)
    private val panel = Color.rgb(22, 27, 34)
    private val muted = Color.rgb(139, 148, 158)
    private val white = Color.rgb(240, 246, 252)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        buildInterface()
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
            setPadding(dp(16), dp(8), dp(16), dp(12))
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = TextView(this).apply {
            text = "BoardMouse"
            textSize = 23f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(white)
        }
        top.addView(brand, LinearLayout.LayoutParams(0, dp(48), 1f))
        settingsButton = TextView(this).apply {
            text = "⋮"
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(white)
            contentDescription = "Connection settings"
            setPadding(dp(12), 0, dp(12), 0)
            setOnClickListener { showMenu(it) }
        }
        top.addView(settingsButton, LinearLayout.LayoutParams(dp(48), dp(48)))
        root.addView(top)

        status = TextView(this).apply {
            text = "●  Not connected  ·  Tap ⋮ to configure"
            textSize = 13f
            setTextColor(muted)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(12), 0)
            background = rounded(panel, 10)
        }
        root.addView(status, LinearLayout.LayoutParams(-1, dp(38)).apply {
            topMargin = dp(4)
            bottomMargin = dp(10)
        })

        val pad = TrackpadView().apply {
            background = rounded(Color.rgb(25, 33, 43), 18)
            contentDescription = "Touchpad area. Move to move the cursor, double tap to click, and hold to drag."
        }
        root.addView(pad, LinearLayout.LayoutParams(-1, 0, 1f))

        val hint = TextView(this).apply {
            text = "MOVE  •  DOUBLE TAP TO CLICK  •  HOLD TO DRAG"
            textSize = 11f
            letterSpacing = 1.3f
            gravity = Gravity.CENTER
            setTextColor(muted)
        }
        root.addView(hint, LinearLayout.LayoutParams(-1, dp(30)))

        val clicks = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        clicks.addView(actionButton("LEFT CLICK") { send("click", "\"button\":\"left\"") },
            LinearLayout.LayoutParams(0, dp(54), 1f).apply { rightMargin = dp(6) })
        clicks.addView(actionButton("RIGHT CLICK") { send("click", "\"button\":\"right\"") },
            LinearLayout.LayoutParams(0, dp(54), 1f).apply { leftMargin = dp(6) })
        root.addView(clicks)

        setContentView(root)
    }

    private fun showMenu(anchor: View) {
        val popup = PopupMenu(this, anchor)
        popup.menu.add("Connection settings")
        popup.menu.add(if (writer != null) "Disconnect" else "Connection status")
        popup.setOnMenuItemClickListener {
            when (it.title.toString()) {
                "Connection settings" -> showConnectionDialog()
                "Disconnect" -> disconnect(true)
                else -> showMessage("Connection status",
                    if (writer != null) "Connected to $hostAddress:$serverPort"
                    else "Not connected. Open Connection settings to connect.")
            }
            true
        }
        popup.show()
    }

    private fun showConnectionDialog() {
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), 0)
        }
        val ipInput = EditText(this).apply {
            hint = "Computer IP address (e.g. 192.168.1.10)"
            setSingleLine(true)
            setText(hostAddress)
            setTextColor(white)
            setHintTextColor(muted)
        }
        val portInput = EditText(this).apply {
            hint = "Port"
            setSingleLine(true)
            inputType = 2
            setText(serverPort.toString())
            setTextColor(white)
            setHintTextColor(muted)
        }
        content.addView(ipInput)
        content.addView(portInput)
        val dialog = AlertDialog.Builder(this)
            .setTitle("Connect to your computer")
            .setMessage("Enter the computer's local network IP address and receiver port.")
            .setView(content)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Connect", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val address = ipInput.text.toString().trim()
                val port = portInput.text.toString().toIntOrNull()
                if (address.isBlank() || port == null || port !in 1..65535) {
                    showMessage("Check connection details", "Enter a valid IP address and a port between 1 and 65535.")
                    return@setOnClickListener
                }
                hostAddress = address
                serverPort = port
                dialog.dismiss()
                connect()
            }
        }
        dialog.show()
    }

    private fun connect() {
        status.text = "◌  Connecting to $hostAddress:$serverPort…"
        status.setTextColor(Color.rgb(230, 180, 70))
        io.execute {
            try {
                connection?.close()
                val socket = Socket()
                socket.connect(InetSocketAddress(hostAddress, serverPort), 5000)
                socket.tcpNoDelay = true
                val output = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), Charsets.UTF_8))
                connection = socket
                writer = output
                runOnUiThread {
                    status.text = "●  Connected  ·  $hostAddress"
                    status.setTextColor(Color.rgb(63, 185, 125))
                    showMessage("Connected successfully", "BoardMouse is connected to $hostAddress:$serverPort. You can now use the touchpad.")
                }
            } catch (e: Exception) {
                writer = null
                try { connection?.close() } catch (_: Exception) {}
                connection = null
                runOnUiThread {
                    status.text = "●  Connection failed  ·  Tap ⋮ to retry"
                    status.setTextColor(Color.rgb(248, 81, 73))
                    showMessage("Connection failed", "Could not connect to $hostAddress:$serverPort.\n\n${e.localizedMessage ?: "Check the IP, port, Wi-Fi and receiver."}")
                }
            }
        }
    }

    private fun disconnect(showDialog: Boolean) {
        io.execute {
            try { writer?.close() } catch (_: Exception) {}
            try { connection?.close() } catch (_: Exception) {}
            writer = null
            connection = null
            runOnUiThread {
                status.text = "●  Disconnected  ·  Tap ⋮ to connect"
                status.setTextColor(muted)
                if (showDialog) showMessage("Disconnected", "The connection to your computer has been closed.")
            }
        }
    }

    private fun send(type: String, fields: String) {
        io.execute {
            try {
                val activeWriter = writer
                if (activeWriter == null) {
                    runOnUiThread {
                        status.text = "●  Not connected  ·  Tap ⋮ to configure"
                        status.setTextColor(Color.rgb(248, 81, 73))
                        Toast.makeText(this, "Not connected. Open ⋮ to configure the connection.", Toast.LENGTH_SHORT).show()
                    }
                    return@execute
                }
                synchronized(activeWriter) {
                    activeWriter.write("{\"type\":\"$type\",$fields}\n")
                    activeWriter.flush()
                }
            } catch (e: Exception) {
                writer = null
                try { connection?.close() } catch (_: Exception) {}
                connection = null
                runOnUiThread {
                    status.text = "●  Connection lost  ·  Tap ⋮ to reconnect"
                    status.setTextColor(Color.rgb(248, 81, 73))
                    showMessage("Connection lost", e.localizedMessage ?: "The computer stopped responding.")
                }
            }
        }
    }

    private fun showMessage(title: String, message: String) {
        if (isFinishing || isDestroyed) return
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun actionButton(label: String, action: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(white)
            background = rounded(Color.rgb(38, 48, 60), 12)
            isClickable = true
            isFocusable = true
            setOnClickListener { action() }
        }
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private inner class TrackpadView : View(this@MainActivity) {
        private val gestureHandler = Handler(Looper.getMainLooper())
        private val touchSlop = ViewConfiguration.get(this@MainActivity).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var moved = false
        private var holding = false
        private var fingerDown = false
        private var lastTapTime = 0L
        private var holdTask: Runnable? = null

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    lastX = event.x
                    lastY = event.y
                    downX = event.x
                    downY = event.y
                    moved = false
                    holding = false
                    fingerDown = true
                    isPressed = true
                    holdTask?.let { gestureHandler.removeCallbacks(it) }
                    val task = Runnable {
                        if (!moved && fingerDown) {
                            holding = true
                            lastTapTime = 0L
                            send("buttonDown", "\"button\":\"left\"")
                        }
                    }
                    holdTask = task
                    gestureHandler.postDelayed(task, 350)
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!moved && !holding &&
                        (kotlin.math.abs(event.x - downX) > touchSlop ||
                         kotlin.math.abs(event.y - downY) > touchSlop)) {
                        moved = true
                        lastTapTime = 0L
                        holdTask?.let { gestureHandler.removeCallbacks(it) }
                    }
                    val dx = (event.x - lastX) * 1.6f
                    val dy = (event.y - lastY) * 1.6f
                    lastX = event.x
                    lastY = event.y
                    if (dx != 0f || dy != 0f) send("move", "\"dx\":${dx.roundToInt()},\"dy\":${dy.roundToInt()}")
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    holdTask?.let { gestureHandler.removeCallbacks(it) }
                    if (holding) {
                        send("buttonUp", "\"button\":\"left\"")
                        holding = false
                    } else if (!moved) {
                        val now = event.eventTime
                        if (lastTapTime != 0L && now - lastTapTime <= 350L) {
                            send("click", "\"button\":\"left\"")
                            lastTapTime = 0L
                        } else {
                            lastTapTime = now
                        }
                    }
                    fingerDown = false
                    isPressed = false
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    holdTask?.let { gestureHandler.removeCallbacks(it) }
                    if (holding) send("buttonUp", "\"button\":\"left\"")
                    holding = false
                    fingerDown = false
                    isPressed = false
                    return true
                }
            }
            return true
        }

        override fun performClick(): Boolean {
            super.performClick()
            return true
        }
    }
    override fun onDestroy() {
        try { writer?.close() } catch (_: Exception) {}
        try { connection?.close() } catch (_: Exception) {}
        io.shutdownNow()
        super.onDestroy()
    }
}
