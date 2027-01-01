package app.noscrool.ui

import android.Manifest
import android.app.Activity
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import app.noscrool.Engine
import app.noscrool.R

class MainActivity : Activity() {
    private enum class Page(val label: String) { TODAY("Aujourd'hui"), HEALTH("Santé"), SETTINGS("Réglages") }

    private val engine by lazy { Engine.get(this) }
    private var page = Page.TODAY
    private lateinit var roll: RollHeader
    private lateinit var paper: FrameLayout
    private lateinit var scroll: ScrollView
    private lateinit var tabs: LinearLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        state?.getString(PAGE)?.let { page = Page.valueOf(it) }
        roll = RollHeader(this)
        // Le papier sort de derrière le rouleau : il est coupé à sa hauteur pendant qu'il se déroule.
        paper = FrameLayout(this).apply { setPadding(dp(RollHeader.SIDE), 0, dp(RollHeader.SIDE), dp(28)) }
        scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(column().apply { add(roll); add(paper) })
        }
        tabs = row().apply { setBackgroundColor(getColor(R.color.bar)) }
        setContentView(
            column().apply {
                add(scroll, height = 0, weight = 1f)
                add(tabs, height = dp(60))
            },
        )
        render()
        if (state == null) unroll()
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
        roll.used = engine.used()
        val y = scroll.scrollY
        val offset = paper.getChildAt(0)?.translationY ?: 0f
        paper.removeAllViews()
        paper.addView(
            when (page) {
                Page.TODAY -> todayPage(engine)
                Page.HEALTH -> healthPage(engine)
                Page.SETTINGS -> settingsPage(engine)
            },
            MATCH_PARENT, WRAP_CONTENT,
        )
        if (offset != 0f) unroll()
        scroll.post { scroll.scrollTo(0, y) }

        tabs.removeAllViews()
        Page.entries.forEach { p ->
            val current = p == page
            val tab = text(p.label, 16f, if (current) R.color.paper else R.color.on_bar, if (current) Voice.STRONG else Voice.BODY).apply {
                gravity = Gravity.CENTER
                isSelected = current
                setOnClickListener {
                    if (page != p) {
                        page = p
                        scroll.scrollTo(0, 0)
                        render()
                        unroll()
                    }
                }
            }
            tabs.add(tab, width = 0, height = MATCH_PARENT, weight = 1f)
        }
    }

    private fun unroll() = (paper.getChildAt(0) as Sheet).unroll()

    private companion object {
        const val PAGE = "page"
    }
}
