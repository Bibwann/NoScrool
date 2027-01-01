package app.noscrool.ui

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import app.noscrool.Engine
import app.noscrool.R
import app.noscrool.guard.GuardService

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
            setOnScrollChangeListener { _, _, y, _, _ -> roll.look(y / dp(110).toFloat()) }
        }
        tabs = row().apply { setBackgroundColor(getColor(R.color.bar)) }
        setContentView(
            column().apply {
                add(scroll, height = 0, weight = 1f)
                add(tabs, height = dp(60))
            },
        )
        render()
        if (state == null) unroll(first = true)
    }

    /** Refusé pour de bon : Android n'affiche plus la question, il faut passer par les réglages. */
    override fun onRequestPermissionsResult(code: Int, names: Array<String>, results: IntArray) {
        if (results.firstOrNull() == PackageManager.PERMISSION_DENIED && !shouldShowRequestPermissionRationale(names[0])) {
            startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }
    }

    override fun onResume() {
        super.onResume()
        render()
        // Le service met un instant à démarrer : on revérifie.
        if (GuardService.isEnabled(this) && GuardService.running == null) scroll.postDelayed({ render() }, 3_000)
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

    fun openSettings() {
        page = Page.SETTINGS
        scroll.scrollTo(0, 0)
        render()
        unroll()
    }

    private fun unroll(first: Boolean = false) = (paper.getChildAt(0) as Sheet).unroll(first)

    private companion object {
        const val PAGE = "page"
    }
}
