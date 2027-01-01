package app.noscrool.core

/** Une activité passe devant ([shown]) ou s'en va, d'après Android. */
data class Glimpse(val app: TargetApp, val at: Long, val shown: Boolean)

/** Temps passé dans chaque appli entre [from] et [to]. Une appli déjà ouverte au début compte depuis [from]. */
fun foregroundTime(glimpses: List<Glimpse>, from: Long, to: Long): Map<TargetApp, Long> =
    glimpses.groupBy { it.app }.mapValues { (_, seen) ->
        var total = 0L
        var since: Long? = if (seen.first().shown) null else from
        seen.sortedBy { it.at }.forEach { g ->
            val start = since
            if (g.shown && start == null) since = g.at
            if (!g.shown && start != null) {
                total += g.at - start
                since = null
            }
        }
        total + (since?.let { to - it } ?: 0L).coerceAtLeast(0L)
    }
