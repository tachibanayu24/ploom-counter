package dev.tachibanayu24.ploom

import android.app.Activity
import android.appwidget.*
import android.content.ComponentName
import android.os.Bundle
import android.widget.*

class WidgetPreview : Activity() {
    private val host by lazy { AppWidgetHost(this, 671) }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val manager = AppWidgetManager.getInstance(this)
        val root = LinearLayout(this)
        root.gravity = android.view.Gravity.CENTER
        root.setBackgroundColor(0xffcfddd6.toInt())
        val density = resources.displayMetrics.density
        host.startListening()
        for (width in listOf(64, 148)) {
            val id = host.allocateAppWidgetId()
            if (
                !manager.bindAppWidgetIdIfAllowed(
                    id,
                    ComponentName(
                        this,
                        if (width == 64) SquareReceiver::class.java else CounterReceiver::class.java,
                    ),
                )
            )
                continue
            val view = host.createView(this, id, manager.getAppWidgetInfo(id))
            view.updateAppWidgetSize(Bundle(), width, 64, width, 64)
            root.addView(view, ((width + 16) * density).toInt(), (80 * density).toInt())
        }
        setContentView(root)
    }

    override fun onDestroy() {
        host.stopListening()
        host.deleteHost()
        super.onDestroy()
    }
}
