package app.noscrool.ui

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import app.noscrool.Engine
import app.noscrool.R
import app.noscrool.guard.GuardService

class MainActivity : Activity() {
    private enum class Page(val label: String, val icon: Int, val picture: Int, val end: String) {
        TODAY("Aujourd'hui", R.drawable.tab_rouleau, R.drawable.cat_sleep, "Ici, au moins, ça s'arrête."),
        HEALTH("Santé", R.drawable.tab_coeur, R.drawable.cat_back, "Lève les yeux, regarde au loin."),
        SETTINGS("Réglages", R.drawable.tab_patte, R.drawable.cat_end, "Plus rien à régler."),
    }

    private val engine by lazy { Engine.get(this) }
    private var page = Page.TODAY

    /** Dans Réglages, montrer aussi les applis qui ne sont pas sur le téléphone. */
    var allApps = false
    private lateinit var roll: RollHeader
    private lateinit var paper: FrameLayout
    private lateinit var end: FrameLayout
    private lateinit var scroll: ScrollView
    private lateinit var tabs: LinearLayout
    private lateinit var effort: LinearLayout

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        state?.getString(PAGE)?.let { page = Page.valueOf(it) }
        roll = RollHeader(this)
        // Le papier sort de derrière le rouleau : il est coupé à sa hauteur pendant qu'il se déroule.
        paper = FrameLayout(this).apply {
            setPadding(dp(RollHeader.SIDE), 0, dp(RollHeader.SIDE), dp(28))
            // L'ombre de la feuille dépasse sur le mur.
            clipToPadding = false
            clipChildren = false
        }
        end = FrameLayout(this)
        scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(column().apply { add(roll); add(paper); add(end) })
            setOnScrollChangeListener { _, _, y, _, _ ->
                roll.look(y / dp(110).toFloat())
                roll.spin = -y.toFloat()
            }
        }
        effort = column(16).apply {
            setBackgroundColor(getColor(R.color.floor))
            add(text("Plus souple ? Déroule d'abord le rouleau. Ça comptera demain à 4 h.", 17f, R.color.on_wall, Voice.STRONG))
            add(
                row().apply {
                    add(button("Laisser", true, wall = true) { giveUp() }, width = 0, weight = 1f)
                    add(button("Dérouler", false, wall = true) { startActivity(OffActivity.loosen(context)) }, top = 10, width = 0, weight = 1f)
                },
                top = 12,
            )
        }
        tabs = row().apply { setBackgroundColor(getColor(R.color.bar)) }
        setContentView(
            column().apply {
                add(scroll, height = 0, weight = 1f)
                add(effort)
                add(tabs)
            }.fitBars(tabs),
        )
        render()
        if (state == null) unroll()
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
        val wasAsking = effort.visibility == View.VISIBLE
        val asks = page == Page.SETTINGS && engine.draft != null
        effort.visibility = if (asks) View.VISIBLE else View.GONE
        // La page a une fin, et ça se voit.
        if (end.tag != page) {
            end.tag = page
            end.removeAllViews()
            end.addView(ending(page.picture, page.end))
        }
        if (offset != 0f) unroll()
        // Le bandeau ne doit pas cacher la ligne qu'on vient de toucher.
        scroll.post { scroll.scrollTo(0, if (asks && !wasAsking) y + effort.height else y) }

        tabs.removeAllViews()
        Page.entries.forEach { p ->
            val current = p == page
            val front = if (current) R.color.ink else R.color.on_bar
            val tab = Tab(this, current).apply {
                text = unbroken(p.label)
                typeface = (if (current) Voice.STRONG else Voice.BODY).typeface(context)
                setTextColor(getColor(front))
                setCompoundDrawablesRelativeWithIntrinsicBounds(0, p.icon, 0, 0)
                compoundDrawableTintList = ColorStateList.valueOf(getColor(front))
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
            tabs.add(tab, width = 0, height = dp(66), weight = 1f)
        }
    }

    private fun giveUp() {
        engine.draft = null
        render()
    }

    fun openSettings() {
        page = Page.SETTINGS
        scroll.scrollTo(0, 0)
        render()
        unroll()
    }

    private fun unroll() = (paper.getChildAt(0) as Sheet).unroll { roll.spin = it - scroll.scrollY }

    private companion object {
        const val PAGE = "page"
    }
}
