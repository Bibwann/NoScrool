package app.noscrool.core

/**
 * Transforme les rafales d'évènements de défilement d'Android en "scrolls" :
 * une vidéo passée, ou un coup de pouce dans un fil.
 */
class SwipeCounter {
    private var lastEventAt = Long.MIN_VALUE / 2
    private var enteredAt = Long.MIN_VALUE / 2
    private var lastIndex = -1
    private var indexed = false

    /** Hauteurs d'écran parcourues depuis le dernier scroll compté. */
    private var stretch = 0f

    fun onEnter(now: Long) {
        enteredAt = now
        lastEventAt = Long.MIN_VALUE / 2
        lastIndex = -1
        indexed = false
    }

    /**
     * @param fromIndex premier élément visible, -1 si l'appli ne le donne pas
     * @param toIndex dernier élément visible, -1 si l'appli ne le donne pas
     * @param screens distance parcourue par cet évènement, en hauteurs d'écran
     * @return true si c'est un nouveau scroll
     */
    fun onScrollEvent(now: Long, pager: Boolean, fromIndex: Int = -1, toIndex: Int = -1, screens: Float = 0f): Boolean {
        val newBurst = now - lastEventAt > BURST_GAP_MS
        lastEventAt = now

        if (pager && fromIndex >= 0 && fromIndex == toIndex) {
            val first = !indexed
            val changed = fromIndex != lastIndex
            indexed = true
            lastIndex = fromIndex
            if (!first) return changed
            // Premier index connu : on ne sait pas d'où on vient, la rafale tranche.
            return newBurst && now - enteredAt > SETTLE_MS
        }
        if (indexed) return false
        // À l'ouverture, les applis se repositionnent toutes seules : ce n'est pas un scroll.
        if (newBurst) stretch = 0f
        stretch += screens
        // Des coups de pouce enchaînés ne laissent pas de silence entre eux : la distance les trahit.
        val step = if (pager) 1f else FEED_STEP
        val far = stretch >= if (pager) 1.5f else FEED_STEP
        if (far) stretch -= step
        return (newBurst || far) && now - enteredAt > SETTLE_MS
    }

    companion object {
        const val BURST_GAP_MS = 350L
        const val SETTLE_MS = 700L

        /** Un coup de pouce, même fort, fait moins de trois écrans dans un fil. */
        private const val FEED_STEP = 3f
    }
}
