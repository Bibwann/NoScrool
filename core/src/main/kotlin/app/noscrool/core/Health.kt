package app.noscrool.core

import kotlin.math.roundToInt

enum class Evidence(val label: String) {
    TRIAL("Essai randomisé"),
    FIELD("Étude de terrain"),
    CORRELATION("Corrélation, pas une preuve de cause"),
    GUIDELINE("Recommandation officielle"),
}

enum class Source(
    val title: String,
    val evidence: Evidence,
    val finding: String,
    val limits: String,
    val inApp: String,
    val url: String,
) {
    LIMIT_30(
        "30 minutes par jour",
        Evidence.TRIAL,
        "143 étudiants, 3 semaines. Ceux limités à 10 min par appli (30 min en tout : Facebook, Instagram, Snapchat) se sentaient moins seuls et moins déprimés que les autres.",
        "Petit groupe, étudiants seulement. 30 min est la dose testée, pas un seuil idéal, et d'autres essais donnent des résultats plus mitigés.",
        "Quota de 30 min par jour dans le réglage conseillé. Les 10 min du réglage strict n'ont pas été testées.",
        "https://penntoday.upenn.edu/news/social-media-use-increases-depression-and-loneliness",
    ),
    FRICTION(
        "Attendre avant d'ouvrir",
        Evidence.FIELD,
        "280 personnes, 6 semaines avec un écran d'attente avant l'appli : 36 % du temps elles renonçaient, et au bout de 6 semaines elles ouvraient ces applis 57 % moins souvent.",
        "Participants volontaires, qui voulaient déjà réduire.",
        "Écran d'attente avant de scroller, avec « Non merci » en premier : pouvoir renoncer est ce qui marche le mieux.",
        "https://pmc.ncbi.nlm.nih.gov/articles/PMC9974409",
    ),
    OFFLINE(
        "Couper internet sur le téléphone",
        Evidence.TRIAL,
        "467 personnes, 2 semaines sans internet mobile : meilleure attention, meilleur moral. 91 % se sont améliorées sur au moins un des trois points mesurés.",
        "Très dur à tenir : seule une personne sur quatre a tenu au moins 10 jours sur 14.",
        "L'appli vise une limite tenable plutôt qu'une coupure totale.",
        "https://academic.oup.com/pnasnexus/article/4/2/pgaf017/8016017",
    ),
    SHORT_VIDEO(
        "Vidéos courtes et attention",
        Evidence.CORRELATION,
        "71 études, 98 299 personnes : un usage intense ou compulsif des vidéos courtes va avec moins d'attention et de contrôle de soi, et plus de stress et d'anxiété.",
        "On ne sait pas si c'est la cause ou la conséquence. Le lien est surtout net pour l'usage compulsif, faible pour le simple temps passé.",
        "Le nombre de scrolls est limité en plus du temps. Le bilan ne mesure pas l'usage compulsif.",
        "https://www.psypost.org/large-meta-analysis-links-tiktok-and-instagram-reels-to-poorer-cognitive-and-mental-health/",
    ),
    SLEEP(
        "Écran au lit",
        Evidence.CORRELATION,
        "45 202 étudiants norvégiens : une heure d'écran de plus au lit va avec plus de symptômes d'insomnie (+59 % en rapport de cotes) et 24 min de sommeil en moins.",
        "On ne sait pas dans quel sens ça va. Le type d'activité ne changeait pas le lien : les messages au lit comptent aussi. Une étude canadienne sur des adultes n'a pas trouvé de lien avec la durée du sommeil.",
        "Scroll bloqué de 22 h 30 à 7 h. Ces heures sont à adapter aux tiennes.",
        "https://www.frontiersin.org/news/2025/03/31/hours-screen-use-after-bed-increases-insomnia-risk-frontiers-psychiatry",
    ),
    WHO(
        "Bouger plus, rester assis moins",
        Evidence.GUIDELINE,
        "L'OMS conseille 150 à 300 min d'activité modérée par semaine et de remplacer du temps assis par n'importe quel mouvement.",
        "L'OMS ne fixe aucune limite chiffrée de temps assis ou d'écran pour les adultes : les preuves ne suffisent pas.",
        "Quand tu demandes une pause par ennui, l'appli propose plutôt de bouger ou de sortir.",
        "https://www.ncbi.nlm.nih.gov/books/NBK566045/",
    ),
    ANSES(
        "Avis de l'Anses (janvier 2026)",
        Evidence.GUIDELINE,
        "Plus de 1 000 études analysées : les réseaux sociaux nuisent au sommeil et à la santé mentale des 11-17 ans. L'agence vise les interfaces faites pour capter l'attention.",
        "L'avis porte sur les ados. Il ne donne pas de durée maximale pour les adultes.",
        "L'appli bloque justement ces interfaces (défilement infini), pas les messages.",
        "https://www.anses.fr/fr/content/securiser-les-usages-des-reseaux-sociaux-pour-proteger-la-sante-des-adolescents",
    ),
}

enum class Level { GOOD, WATCH, HIGH, INFO }

data class Insight(val level: Level, val title: String, val detail: String, val source: Source? = null)

object HealthReport {
    private const val STUDY_MINUTES = 30
    private const val STUDY_DECLINED_PERCENT = 36

    /** En dessous, une nuit ne compte pas. Un choix, pas une étude : regarder une minute n'est pas scroller au lit. */
    private const val NIGHT_MIN_MS = 10 * 60_000L

    /** Temps sans blocage à partir duquel les chiffres de la semaine ne veulent plus dire grand-chose. */
    private const val GAP_MS = 10 * 60_000L

    /**
     * @param days jours terminés, du plus ancien au plus récent, sans aujourd'hui.
     * Un jour sans scroll doit y figurer avec des zéros.
     */
    fun of(days: List<DayStats>): List<Insight> {
        val week = days.takeLast(7)
        if (week.isEmpty()) {
            return listOf(Insight(Level.INFO, "Pas encore de bilan", "Il faut une journée complète. Celle de l'installation ne compte pas."))
        }
        val average = week.sumOf { it.millis } / week.size / 60_000.0
        val gap = week.sumOf { it.unguardedMillis }
        // Rassurer sur des chiffres incomplets serait pire que de ne rien dire.
        fun Insight.careful() = if (gap >= GAP_MS && level == Level.GOOD) copy(level = Level.INFO) else this
        return listOfNotNull(
            if (gap >= GAP_MS) incomplete(gap) else null,
            time(average, week.size).careful(),
            night(week).careful(),
            trend(days, average)?.careful(),
            impulse(week),
        )
    }

    private fun incomplete(gap: Long) = Insight(
        Level.INFO, "Bilan incomplet",
        "Le blocage a été éteint une partie de la semaine, et tu as passé ${(gap / 60_000.0).roundToInt()} min dans les applis pendant ce temps. Les chiffres qui suivent sont donc trop bas.",
    )

    private fun time(average: Double, days: Int): Insight {
        val m = average.roundToInt()
        val over = if (days == 1) "hier" else "par jour en moyenne sur $days jours"
        return when {
            m <= STUDY_MINUTES -> Insight(
                Level.GOOD, "$m min $over",
                "Tu es dans la zone des 30 min par jour où un essai a mesuré moins de solitude et de déprime.", Source.LIMIT_30,
            )

            m <= 2 * STUDY_MINUTES -> Insight(
                Level.WATCH, "$m min $over",
                "Au-dessus des 30 min testées. Ce n'est pas un seuil de danger, mais réduire de ${m - STUDY_MINUTES} min te ramènerait dans la zone étudiée.", Source.LIMIT_30,
            )

            else -> Insight(
                Level.HIGH, "$m min $over",
                "Plus du double des 30 min testées. Baisse par paliers : une limite trop dure ne tient pas.", Source.LIMIT_30,
            )
        }
    }

    private fun night(week: List<DayStats>): Insight {
        // La journée change à 4 h : la fin de la nuit est notée le lendemain.
        val perNight = week.map { d -> d.nightMillis + (week.find { it.day == d.day.plusDays(1) }?.dawnMillis ?: 0) }
        val long = perNight.filter { it >= NIGHT_MIN_MS }
        val nights = long.size
        if (nights == 0) {
            return if (perNight.all { it < 60_000 }) Insight(Level.GOOD, "Aucun scroll la nuit", "Rien pendant tes heures de sommeil.", Source.SLEEP)
            else Insight(Level.GOOD, "Presque rien la nuit", "Moins de 10 min à chaque fois.", Source.SLEEP)
        }
        val minutes = (long.sum() / nights / 60_000.0).roundToInt()
        return Insight(
            if (nights >= 3) Level.HIGH else Level.WATCH,
            if (nights == 1) "Scroll la nuit : 1 nuit sur ${week.size}" else "Scroll la nuit : $nights nuits sur ${week.size}",
            "Environ $minutes min à chaque fois. L'écran au lit va souvent avec un sommeil plus court.", Source.SLEEP,
        )
    }

    private fun trend(days: List<DayStats>, average: Double): Insight? {
        val before = days.dropLast(7).takeLast(7)
        if (before.size < 4) return null
        val previous = before.sumOf { it.millis } / before.size / 60_000.0
        val delta = (average - previous).roundToInt()
        return when {
            delta <= -3 -> Insight(Level.GOOD, "${-delta} min de moins par jour", "Par rapport à la semaine d'avant.")
            delta >= 3 -> Insight(Level.WATCH, "$delta min de plus par jour", "Par rapport à la semaine d'avant.")
            else -> Insight(Level.INFO, "Stable d'une semaine à l'autre", "Presque le même temps que la semaine d'avant.")
        }
    }

    private fun impulse(week: List<DayStats>): Insight? {
        val shown = week.sumOf { it.gatesShown }
        if (shown < 5) return null
        val declined = week.sumOf { it.gatesDeclined }.coerceAtMost(shown)
        val percent = (declined * 100.0 / shown).roundToInt()
        return Insight(
            if (percent >= STUDY_DECLINED_PERCENT) Level.GOOD else Level.INFO,
            "Tu as renoncé $declined fois sur $shown",
            "Soit $percent % devant l'écran d'attente. Dans l'étude, c'était $STUDY_DECLINED_PERCENT %.", Source.FRICTION,
        )
    }
}
