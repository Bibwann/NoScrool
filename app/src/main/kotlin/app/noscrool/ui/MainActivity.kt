package app.noscrool.ui

import android.Manifest
import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.noscrool.Engine
import app.noscrool.R

class MainActivity : Activity() {
    private enum class Page(val label: String) { TODAY("Aujourd'hui"), HEALTH("Santé"), SETTINGS("Réglages") }

    private val engine by lazy { Engine.get(this) }
    private var page = Page.TODAY
    private lateinit var scroll: ScrollView
    private lateinit var tabs: LinearLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        state?.getString(PAGE)?.let { page = Page.valueOf(it) }
        scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        tabs = row().apply { setBackgroundColor(getColor(R.color.surface)) }
        setContentView(
            column().apply {
                add(scroll, height = 0, weight = 1f)
                add(tabs, height = dp(60))
            },
        )
        if (Build.VERSION.SDK_INT >= 33 && state == null) {
            // Sert seulement à prévenir quand une mise à jour attend une confirmation.
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString(PAGE, page.name)
    }

    fun render() {
        engine.refresh()
        val y = scroll.scrollY
        scroll.removeAllViews()
        scroll.addView(
            when (page) {
                Page.TODAY -> todayPage(engine)
                Page.HEALTH -> healthPage(engine)
                Page.SETTINGS -> settingsPage(engine)
            },
        )
        scroll.post { scroll.scrollTo(0, y) }

        tabs.removeAllViews()
        Page.entries.forEach { p ->
            val current = p == page
            val tab: TextView = text(p.label, 15f, if (current) R.color.accent else R.color.muted, medium = current).apply {
                gravity = Gravity.CENTER
                isSelected = current
                setOnClickListener {
                    if (page != p) {
                        page = p
                        scroll.scrollTo(0, 0)
                        render()
                    }
                }
            }
            tabs.add(tab, width = 0, height = LinearLayout.LayoutParams.MATCH_PARENT, weight = 1f)
        }
    }

    private companion object {
        const val PAGE = "page"
    }
}
