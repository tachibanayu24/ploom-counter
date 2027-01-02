package dev.tachibanayu24.ploom

import android.app.Activity
import android.appwidget.*
import android.content.ComponentName
import android.os.Bundle
import android.view.Gravity
import android.widget.*

class WidgetPreview : Activity() {
    private val host by lazy { AppWidgetHost(this, 671) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val manager = AppWidgetManager.getInstance(this)
        val root = LinearLayout(this)
        root.gravity = Gravity.CENTER
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(0xffdce5df.toInt())
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        host.startListening()
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER }
        root.addView(row)
        row.addView(
            ImageView(this).apply {
                setImageDrawable(packageManager.getApplicationIcon(packageName))
            },
            dp(60),
            dp(60),
        )
        row.addView(Space(this), dp(10), dp(1))
        fun preview(parent: LinearLayout, width: Int, height: Int) {
            val id = host.allocateAppWidgetId()
            val square = width == height
            val receiver = if (square) SquareReceiver::class.java else CounterReceiver::class.java
            if (!manager.bindAppWidgetIdIfAllowed(id, ComponentName(this, receiver))) return
            val view = host.createView(this, id, manager.getAppWidgetInfo(id))
            view.updateAppWidgetSize(
                Bundle(),
                listOf(android.util.SizeF(width + 16f, height + 16f)),
            )
            parent.addView(view, dp(width + 16), dp(height + 16))
        }
        preview(row, 64, 64)
        preview(row, 148, 64)
        if (intent.getBooleanExtra("small", false)) {
            val small = LinearLayout(this).apply { gravity = Gravity.CENTER }
            root.addView(small)
            preview(small, 40, 40)
            preview(small, 93, 41)
            preview(small, 128, 29)
            preview(root, 257, 69)
            preview(root, 344, 51)
        }
        setContentView(root)
    }

    override fun onDestroy() {
        host.stopListening()
        host.deleteHost()
        super.onDestroy()
    }
}
