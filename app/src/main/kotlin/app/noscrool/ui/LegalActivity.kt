package app.noscrool.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.FrameLayout
import android.widget.ScrollView
import app.noscrool.R

/** Les textes légaux, lus dans docs/legal : les mêmes dans l'appli et sur GitHub. */
class LegalActivity : Activity() {
    enum class Page(val label: String, val file: String) {
        PRIVACY("Confidentialité", "confidentialite.md"),
        NOTICE("Mentions légales", "mentions.md"),
        LICENCES("Licences", "licences.md"),
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val page = Page.valueOf(intent.getStringExtra(PAGE) ?: Page.PRIVACY.name)
        val paper = FrameLayout(this).apply {
            setPadding(dp(RollHeader.SIDE), dp(16), dp(RollHeader.SIDE), dp(28))
            addView(legalPage(page))
        }
        setContentView(ScrollView(this).apply { clipToPadding = false; addView(paper) }.fitBars(paper))
    }

    companion object {
        private const val PAGE = "page"
        fun open(context: Context, page: Page): Intent = Intent(context, LegalActivity::class.java).putExtra(PAGE, page.name)
    }
}

/** Juste ce qu'il faut de Markdown : titres, puces et paragraphes. */
fun Activity.legalPage(page: LegalActivity.Page): Sheet = Sheet(this).apply {
    assets.open(page.file).bufferedReader().readText().split(Regex("\n\\s*\n")).map { it.trim() }.filter { it.isNotEmpty() }.forEach { block ->
        when {
            block.startsWith("# ") -> add(title(plain(block.drop(2)), 34f))
            block.startsWith("## ") -> add(title(plain(block.drop(3))), top = 26)
            block.startsWith("- ") -> block.split("\n- ").forEachIndexed { i, item ->
                add(text("•  ${plain(item.removePrefix("- "))}", 17f), top = if (i == 0) 10 else 6)
            }
            else -> add(text(plain(block), 17f), top = 10)
        }
    }
}

private val LINK = Regex("""\[([^]]+)]\(([^)]+)\)""")

/** Les liens gardent leur adresse en clair quand elle mène hors du dépôt. */
private fun plain(markdown: String): String = LINK.replace(markdown) { m ->
    val (label, target) = m.destructured
    val address = target.removePrefix("https://")
    if (address != target && address != label) "$label ($address)" else label
}.replace("**", "").replace("`", "").replace('\n', ' ')
