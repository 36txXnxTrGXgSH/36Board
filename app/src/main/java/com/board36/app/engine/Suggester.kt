package com.board36.app.engine

import kotlin.math.ln

data class SuggestionResult(
    /** Propositions ordonnées, la meilleure d'abord. */
    val words: List<String>,
    /** Mot par lequel remplacer automatiquement la saisie à l'espace, ou null. */
    val autoCorrect: String?,
    /** Le mot tapé existe-t-il tel quel ? */
    val typedIsValid: Boolean
)

/**
 * Suggestions pendant la frappe : complétion par préfixe (accents ignorés, donc
 * « ecole » propose « école »), correction des fautes à une modification près
 * (touche voisine, lettre en trop, lettre manquante, inversion) et prédiction
 * du mot suivant à partir des enchaînements appris.
 */
class Suggester(
    private var dict: FrenchDictionary?,
    private val user: UserDictionary,
    private var blocklist: WordBlocklist? = null
) {

    fun setDictionary(d: FrenchDictionary?) { dict = d }
    fun setBlocklist(b: WordBlocklist?) { blocklist = b }

    fun suggest(typed: String, previousWord: String?, max: Int = 3): SuggestionResult {
        if (typed.isEmpty()) {
            val next = previousWord?.let { user.nextWords(it, max + 6) } ?: emptyList()
            return SuggestionResult(next.filterNot { blocklist?.isBlocked(it) == true }.take(max), null, true)
        }

        // Mots élidés (« j'ai », « l'école », « aujourd'hui ») : la recherche porte sur
        // la partie qui suit l'apostrophe, et l'élision est remise devant chaque
        // proposition. Sans cela « j'ai » se cherche comme « jai » et ne trouve rien —
        // ou pire, se fait « corriger ».
        val cut = elisionCut(typed)
        if (cut > 0) {
            val head = typed.substring(0, cut)
            val tail = typed.substring(cut)
            val whole = suggestPlain(typed, max)
            if (tail.isEmpty()) {
                return SuggestionResult(whole.words.filter { hasApostrophe(it) }.take(max), null, true)
            }
            val sub = suggestPlain(tail, max)
            val words = (whole.words.filter { hasApostrophe(it) } + sub.words.map { head + it })
                .distinct()
                .filterNot { blocklist?.isBlocked(it) == true }
                .take(max)
            val valid = whole.typedIsValid || sub.typedIsValid
            val auto = if (valid) null else sub.autoCorrect?.let { head + it }
                ?.takeUnless { blocklist?.isBlocked(it) == true }
            return SuggestionResult(words, auto, valid)
        }
        return suggestPlain(typed, max)
    }

    /**
     * Autres mots possibles pour un mot **déjà écrit** sur lequel on revient : le mot
     * lui-même est exclu, et les corrections (accents, touche voisine, lettre oubliée ou
     * en trop) passent avant les mots plus longs — le mot est complet, on ne le prolonge pas.
     */
    fun alternatives(word: String, max: Int = 3): List<String> {
        if (word.isEmpty()) return emptyList()
        val cut = elisionCut(word)
        if (cut > 0 && cut < word.length) {
            val head = word.substring(0, cut)
            return alternatives(word.substring(cut), max).map { head + it }
        }
        return suggestPlain(word, max + 3, reselection = true).words
            .filterNot { it.equals(word, ignoreCase = true) }
            .take(max)
    }

    private fun hasApostrophe(w: String) = w.contains('\'') || w.contains('\u2019')

    /**
     * Position juste après l'apostrophe d'élision, ou -1. On n'accepte que les
     * élisions du français (j', l', d', qu', jusqu', aujourd'…) pour ne pas découper
     * un nom propre comme « O'Brien ».
     */
    private fun elisionCut(typed: String): Int {
        var idx = -1
        for (i in typed.indices) {
            if (typed[i] == '\'' || typed[i] == '\u2019') idx = i
        }
        if (idx <= 0 || idx >= typed.length) return -1
        val head = Fr.normalize(typed.substring(0, idx))
        return if (head in ELISIONS) idx + 1 else -1
    }

    private fun suggestPlain(typed: String, max: Int, reselection: Boolean = false): SuggestionResult {

        val d = dict
        val norm = Fr.normalize(typed)
        // « la-bas » se compose de deux mots français, mais c'est « là-bas » qui existe
        val typedValid = user.isTrusted(typed) ||
            d != null && norm !in NOT_FRENCH && d.knows(typed, anyCompound = true) && !d.lacksAccents(typed)

        if (d == null || norm.isEmpty()) {
            return SuggestionResult(emptyList(), null, typedValid)
        }

        // Deux familles distinctes : ce que l'on complète, et ce que l'on corrige.
        // Les mélanger fait remonter « art » devant « attaquant » quand on tape « att »,
        // parce qu'un mot complet trouvé par correction marque plus qu'une complétion.
        val completions = HashMap<String, Float>(64)
        val corrections = HashMap<String, Float>(64)

        fun offer(word: String, score: Float, completion: Boolean = true) {
            val map = if (completion) completions else corrections
            val prev = map[word]
            if (prev == null || prev < score) map[word] = score
        }

        // 1. Complétions exactes par préfixe.
        val longer = Best(COMPLETIONS_KEPT)
        var bestLonger = 0f
        d.forEachWithPrefix(norm, Int.MAX_VALUE) { i ->
            val extra = d.normLength(i) - norm.length
            val f = ln(d.freq(i).toFloat() + 1f)
            if (extra == 0) {
                val w = d.word(i)
                offer(w, f + 6f + if (w == typed || w == typed.lowercase()) 2.5f else 0f)
            } else {
                bestLonger = maxOf(bestLonger, f)
                longer.add(i, f - 0.55f * extra - if (reselection) RESELECTION_LONGER_PENALTY else 0f)
            }
        }
        longer.forEach { i, s -> offer(d.word(i), s) }

        // Apostrophe oubliée : « cetait », « lheure ».
        if (!typedValid) for (head in FORGOTTEN_HEADS) {
            if (!norm.startsWith(head)) continue
            val tail = norm.substring(head.length)
            // « c' » ne va que devant « être » : « cavion » est une faute dans « avion »
            if (tail !in SHORT_TAILS.getValue(head) &&
                (head == "c" || tail.length < LONG_TAIL || tail[0] !in VOWELS)) continue
            val i = d.indexOfNorm(tail)
            if (i >= 0 && d.freq(i) >= FORGOTTEN_MIN_FREQ) offer("$head'${d.word(i)}", ln(d.freq(i).toFloat() + 1f) + 5f)
        }

        // 2. Mots personnels. Ceux du dictionnaire gardent leur vraie fréquence, à peine relevée :
        // les faire passer devant tout, c'était proposer « pompe » avant « pour ».
        for (w in user.startingWith(norm, USER_KEPT)) {
            val extra = Fr.normalize(w).length - norm.length
            val count = user.countOf(w).coerceAtMost(20)
            val known = d.indexOfExact(w).takeIf { it >= 0 } ?: d.indexOfExact(w.lowercase())
            val weight = when {
                known >= 0 -> ln(d.freq(known).toFloat() + 1f) + count * 0.1f
                // « abonne-toi » : aussi courant que son mot principal
                d.knows(w) -> ln(d.freqOfParts(w).toFloat() + 1f) + count * 0.1f
                else -> 11f + count * 0.2f
            }
            offer(if (known >= 0) d.word(known) else w,
                weight - 0.55f * extra + (if (extra == 0) 6f else 0f))
        }

        // 3. Corrections à une modification près.
        if (norm.length >= MIN_FUZZY_LEN) {
            for (variant in variantsOf(norm)) {
                if (variant == norm) continue
                d.forEachWithPrefix(variant, FUZZY_SCAN_LIMIT) { i ->
                    val w = d.word(i)
                    val extra = d.normLength(i) - variant.length
                    var s = ln(d.freq(i).toFloat() + 1f) - 0.55f * extra - FUZZY_PENALTY
                    if (extra == 0) s += 6f
                    offer(w, s, completion = false)
                }
            }
        }

        val rankedCompletions = completions.entries.sortedByDescending { it.value }
        val rankedCorrections = corrections.entries.sortedByDescending { it.value }
        val scores = HashMap<String, Float>(completions.size + corrections.size)
        scores.putAll(corrections)
        for ((k, v) in completions) if ((scores[k] ?: Float.NEGATIVE_INFINITY) < v) scores[k] = v
        // pendant la frappe : d'abord les complétions du mot en cours, puis les corrections ;
        // sur un mot déjà écrit, tout se classe ensemble, à la vraisemblance
        val ranked = if (reselection) {
            scores.entries.sortedByDescending { it.value }.map { it.key }
        } else {
            (rankedCompletions + rankedCorrections).map { it.key }
        }

        val blocked = blocklist
        val cased = ranked.map { applyCase(typed, it) }.distinct()
            .filterNot { blocked?.isBlocked(it) == true }

        // Correction automatique : seulement si le mot tapé n'existe pas et si la
        // meilleure proposition est nettement plus probable.
        var auto: String? = null
        // Un mot fini par un trait d'union ou une apostrophe attend sa suite.
        if (!typedValid && cased.isNotEmpty() && Fr.isLetter(typed.last())) {
            val best = scores.entries
                .filterNot { blocked?.isBlocked(applyCase(typed, it.key)) == true }
                .filter { mayReplace(norm, it.key, bestLonger, d) }
                .maxByOrNull { it.value }?.key
            val bestScore = scores[best] ?: 0f
            val sameLetters = best != null && Fr.normalize(best) == norm
            if (best == null) {
                auto = null
            } else if (!sameLetters && bestScore >= AUTOCORRECT_MIN_SCORE && norm.length >= 3) {
                auto = applyCase(typed, best)
            } else if (sameLetters && best.lowercase() != typed.lowercase()) {
                // même suite de lettres : on ne fait que rétablir les accents
                auto = applyCase(typed, best)
            }
        }

        return SuggestionResult(cased.take(max), auto, typedValid)
    }

    /**
     * [word] peut-il remplacer [norm] sans qu'on l'ait demandé ? Une lettre oubliée à la fin, oui.
     * Mais « bonj » est le début de « bonjour », pas une faute dans « bon » : tant que la suite
     * est plausible, seule une correction bien plus courante l'emporte.
     */
    private fun mayReplace(norm: String, word: String, bestLonger: Float, d: FrenchDictionary): Boolean {
        val n = Fr.normalize(word)
        if (n.startsWith(norm)) return n.length <= norm.length + 1
        val i = d.indexOfExact(word)
        return i >= 0 && ln(d.freq(i).toFloat() + 1f) >= bestLonger + AUTOCORRECT_MARGIN
    }

    /** Les [size] meilleurs indices vus, sans créer un seul mot. */
    private class Best(private val size: Int) {
        private val ids = IntArray(size)
        private val scores = FloatArray(size)
        private var n = 0

        fun add(id: Int, score: Float) {
            if (n == size && score <= scores[n - 1]) return
            var p = if (n < size) n++ else n - 1
            while (p > 0 && scores[p - 1] < score) {
                scores[p] = scores[p - 1]; ids[p] = ids[p - 1]; p--
            }
            scores[p] = score; ids[p] = id
        }

        fun forEach(action: (Int, Float) -> Unit) { for (i in 0 until n) action(ids[i], scores[i]) }
    }

    /** Applique la casse du mot tapé (Majuscule initiale, TOUT EN MAJUSCULES) à la proposition. */
    private fun applyCase(typed: String, candidate: String): String = when {
        typed.length > 1 && Fr.isAllUpper(typed) -> candidate.uppercase()
        typed.isNotEmpty() && typed[0].isUpperCase() -> Fr.capitalize(candidate)
        else -> candidate
    }

    /**
     * Variantes à une modification près : substitution voisine, suppression, inversion,
     * insertion.
     *
     * Les quatre familles se recouvrent largement — supprimer la 2ᵉ lettre de « aab »
     * et supprimer la 3ᵉ donnent le même mot, et une insertion redonne souvent une
     * substitution. Chaque doublon coûterait une recherche complète dans le
     * dictionnaire : on dédoublonne donc à la construction (un ensemble ordonné, pour
     * que l'ordre d'exploration reste celui d'avant).
     */
    private fun variantsOf(s: String): Collection<String> {
        val n = s.length
        if (n > MAX_FUZZY_LEN) return emptyList()
        val out = LinkedHashSet<String>(160)
        val sb = StringBuilder(s)

        // substitution par une touche voisine
        for (i in 0 until n) {
            val orig = s[i]
            for (nb in AzertyModel.neighborsOf(orig)) {
                sb.setCharAt(i, nb)
                out.add(sb.toString())
            }
            sb.setCharAt(i, orig)
        }
        // lettre en trop
        if (n > 3) {
            for (i in 0 until n) {
                sb.setLength(0)
                sb.append(s, 0, i).append(s, i + 1, n)
                out.add(sb.toString())
            }
            sb.setLength(0)
            sb.append(s)
        }
        // inversion de deux lettres
        for (i in 0 until n - 1) {
            if (s[i] == s[i + 1]) continue
            sb.setCharAt(i, s[i + 1])
            sb.setCharAt(i + 1, s[i])
            out.add(sb.toString())
            sb.setCharAt(i, s[i])
            sb.setCharAt(i + 1, s[i + 1])
        }
        // lettre manquante : tout l'alphabet pour les mots courts (« bonjur » -> « bonjour »),
        // seulement les voisines et les voyelles au-delà, pour rester temps réel.
        val insertions = if (n <= 12) ALPHABET else null
        for (i in 0..n) {
            val letters = insertions ?: buildString {
                append("aeiouy")
                if (i > 0) append(AzertyModel.neighborsOf(s[i - 1]))
                if (i < n) append(AzertyModel.neighborsOf(s[i]))
            }
            for (c in letters) {
                sb.setLength(0)
                sb.append(s, 0, i).append(c).append(s, i, n)
                out.add(sb.toString())
            }
            sb.setLength(0)
            sb.append(s)
        }
        return out
    }

    companion object {
        /**
         * Complétions gardées après avoir parcouru **tout** le préfixe. S'arrêter aux 4 000
         * premiers mots, dans l'ordre alphabétique, écartait « pour », « est » ou « rien ».
         */
        const val COMPLETIONS_KEPT = 40
        const val USER_KEPT = 12
        const val FUZZY_SCAN_LIMIT = 40
        const val FUZZY_PENALTY = 4.5f
        /** Sur un mot déjà écrit, un mot plus long est une suite, rarement ce que l'on voulait. */
        const val RESELECTION_LONGER_PENALTY = 3f
        const val MIN_FUZZY_LEN = 3
        const val MAX_FUZZY_LEN = 16
        const val AUTOCORRECT_MIN_SCORE = 8.5f
        /** Avance (en logarithme de fréquence) d'une correction sur la suite la plus plausible. */
        const val AUTOCORRECT_MARGIN = 2f
        const val ALPHABET = "abcdefghijklmnopqrstuvwxyz"
        /** Élisions du français : la partie avant l'apostrophe. */
        /** Débuts de mots dont on oublie l'apostrophe, et leurs suites trop courtes pour être devinées sans liste. */
        private val SHORT_TAILS = mapOf(
            "c" to setOf("est", "etait", "etaient"), "j" to setOf("ai", "en"), "l" to setOf("eau", "air", "age", "ami"),
            "d" to setOf("un", "une", "eau"), "s" to setOf("il", "ils", "est"), "n" to setOf("est", "as"),
            "m" to setOf("est"), "t" to setOf("es", "est"), "qu" to setOf("il", "ils", "un", "une", "on")
        )
        private val FORGOTTEN_HEADS = SHORT_TAILS.keys

        /** Fautes courantes entrées dans le dictionnaire avec les sous-titres dont il est tiré. */
        private val NOT_FRENCH = setOf(
            "cest", "cetait", "sest", "nest", "netait", "dun", "quil", "quils", "quon", "sil", "sils", "jai", "jen",
            "jaime", "javais", "taime", "daccord", "nimporte", "sagit", "detre", "daller", "largent", "lamour", "lair"
        )
        private const val VOWELS = "aeiouyh"
        private const val LONG_TAIL = 4
        private const val FORGOTTEN_MIN_FREQ = 300

        val ELISIONS = setOf(
            "j", "l", "d", "n", "m", "t", "s", "c", "qu", "z",
            "jusqu", "lorsqu", "puisqu", "quoiqu", "quelqu", "presqu", "entr",
            "aujourd", "prud", "y"
        )
    }
}
