package com.board36.app.engine

import java.io.File

/**
 * Dictionnaire personnel : mots appris et enchaînements (bigrammes) de l'utilisateur.
 * Tout reste sur l'appareil, dans un fichier texte privé à l'application.
 *
 *   V<TAB>2
 *   W<TAB>mot<TAB>compteur
 *   B<TAB>motPrécédent<TAB>motSuivant<TAB>compteur
 *
 * Un mot appris au passage ne sert qu'à partir de [TRUSTED] : vu une seule fois, c'est aussi
 * bien une faute, qui ne serait plus jamais corrigée. Il est gardé, et visible dans les réglages.
 */
class UserDictionary(private val file: File?) {

    private val counts = HashMap<String, Int>()
    private val bigrams = HashMap<String, HashMap<String, Int>>()
    private val norms = HashMap<String, String>()
    private var dirty = false
    /** Le fichier existe mais n'a pas pu être lu : l'enregistrer effacerait ce qu'il contient. */
    private var unreadable = false

    /**
     * Incrémenté à chaque modification du contenu. Le décodeur gestuel s'en sert pour
     * savoir si son cache de mots normalisés est encore valable, sans avoir à recopier
     * la liste entière à chaque tracé.
     */
    @Volatile
    var version = 0
        private set

    private fun touch() {
        dirty = true
        version++
    }

    @Synchronized
    fun load() {
        counts.clear(); bigrams.clear(); norms.clear()
        dirty = false
        unreadable = false
        version++
        val f = file ?: return
        if (!f.exists()) return
        try {
            var least = 0
            f.forEachLine { line ->
                // fichier d'avant la 1.16 : tout mot y servait dès la première fois, il le reste
                if (least == 0) least = if (line == HEADER) 1 else TRUSTED
                val p = line.split('\t')
                when {
                    p.size == 3 && p[0] == "W" -> counts[p[1]] = maxOf(p[2].toIntOrNull() ?: 1, least)
                    p.size == 4 && p[0] == "B" -> {
                        val m = bigrams.getOrPut(p[1]) { HashMap() }
                        m[p[2]] = p[3].toIntOrNull() ?: 1
                    }
                }
            }
        } catch (_: Exception) {
            unreadable = true
        }
    }

    /** L'écriture, lente, se fait hors du verrou : la frappe n'attend pas le support. */
    fun save() {
        val f = file ?: return
        synchronized(writing) {
            val text = synchronized(this) {
                if (!dirty || unreadable) return
                dirty = false
                serialized()
            }
            try {
                Storage.writeAtomically(f, text)
            } catch (_: Exception) {
                synchronized(this) { dirty = true }
            }
        }
    }

    private val writing = Any()

    private fun serialized(): String {
        val sb = StringBuilder(HEADER).append('\n')
        for ((w, c) in counts) sb.append("W\t").append(w).append('\t').append(c).append('\n')
        for ((prev, m) in bigrams) {
            for ((next, c) in m) {
                sb.append("B\t").append(prev).append('\t').append(next).append('\t').append(c).append('\n')
            }
        }
        return sb.toString()
    }

    @Synchronized fun words(): List<String> = counts.keys.toList()

    @Synchronized fun countOf(w: String): Int = counts[w] ?: 0

    @Synchronized fun contains(w: String): Boolean = counts.containsKey(w)

    /** Mot assez vu, ou ajouté exprès : il se propose et ne se corrige pas. */
    @Synchronized fun isTrusted(w: String): Boolean = countOf(w) >= TRUSTED

    @Synchronized fun trustedWords(): List<String> = counts.filterValues { it >= TRUSTED }.keys.toList()

    private fun norm(w: String): String = norms.getOrPut(w) { Fr.normalize(w) }

    @Synchronized
    fun learnWord(w: String, weight: Int = 1) {
        if (w.length < 2 || w.length > MAX_LENGTH) return
        if (Storage.sanitizeEntry(w, MAX_LENGTH) == null) return
        counts[w] = (counts[w] ?: 0) + weight
        touch()
        if (counts.size > MAX_WORDS) prune()
    }

    /** @return faux si le mot est vide, trop long ou illisible dans le fichier. */
    @Synchronized
    fun addWord(w: String): Boolean {
        val word = Storage.sanitizeEntry(w, MAX_LENGTH) ?: return false
        counts[word] = maxOf(counts[word] ?: 0, PROMOTED)
        touch()
        return true
    }

    @Synchronized
    fun removeWord(w: String) {
        counts.remove(w)
        norms.remove(w)
        bigrams.remove(w)
        for (m in bigrams.values) m.remove(w)
        touch()
    }

    @Synchronized
    fun clear() {
        counts.clear(); bigrams.clear(); norms.clear(); touch()
        unreadable = false      // tout effacer, c'est aussi ce qu'on n'a pas su lire
    }

    @Synchronized
    fun learnBigram(prev: String, next: String) {
        if (Storage.sanitizeEntry(prev, MAX_LENGTH) == null) return
        if (Storage.sanitizeEntry(next, MAX_LENGTH) == null) return
        val key = prev.lowercase()
        val m = bigrams.getOrPut(key) { HashMap() }
        if (m.size >= MAX_NEXT && next !in m) {
            // les moins vus partent ; le nouveau venu garde sa chance
            val keep = m.entries.sortedByDescending { it.value }.take(MAX_NEXT / 2).map { it.key }.toSet()
            m.keys.retainAll(keep)
        }
        m[next] = (m[next] ?: 0) + 1
        touch()
        if (bigrams.size > MAX_BIGRAM_KEYS) pruneBigrams()
    }

    /** Mots qui suivent le plus souvent [prev], du plus fréquent au moins fréquent. */
    @Synchronized
    fun nextWords(prev: String, limit: Int = 3): List<String> {
        val m = bigrams[prev.lowercase()] ?: return emptyList()
        return m.entries.sortedByDescending { it.value }
            .filter { it.value >= 2 }
            .take(limit)
            .map { it.key }
    }

    /** Mots personnels commençant par [prefix] (accents ignorés). */
    @Synchronized
    fun startingWith(prefix: String, limit: Int = 3): List<String> {
        if (prefix.isEmpty()) return emptyList()
        val n = Fr.normalize(prefix)
        return counts.entries
            .filter { it.value >= TRUSTED && norm(it.key).startsWith(n) }
            .sortedByDescending { it.value }
            .take(limit)
            .map { it.key }
    }

    /** Enchaînements retenus : « après *de*, souvent *la* ». */
    @Synchronized
    fun sequenceCount(): Int = bigrams.values.sumOf { it.size }

    @Synchronized
    fun clearSequences() {
        if (bigrams.isNotEmpty()) { bigrams.clear(); touch() }
    }

    @Synchronized
    fun entries(): List<Pair<String, Int>> =
        counts.entries.sortedByDescending { it.value }.map { it.key to it.value }

    private fun prune() {
        val keep = counts.entries.sortedByDescending { it.value }.take(MAX_WORDS * 3 / 4)
        counts.clear(); norms.clear()
        for (e in keep) counts[e.key] = e.value
    }

    private fun pruneBigrams() {
        val keep = bigrams.entries.sortedByDescending { e -> e.value.values.sum() }
            .take(MAX_BIGRAM_KEYS * 3 / 4)
        val copy = HashMap<String, HashMap<String, Int>>()
        for (e in keep) copy[e.key] = e.value
        bigrams.clear()
        bigrams.putAll(copy)
    }

    companion object {
        const val MAX_WORDS = 4000
        const val MAX_BIGRAM_KEYS = 6000
        /** Longueur maximale d'un mot appris ou ajouté à la main. */
        const val MAX_LENGTH = 32
        /** Poids donné à un mot ajouté explicitement : il passe devant les suggestions. */
        const val PROMOTED = 8
        /** Nombre de fois où un mot doit avoir été gardé tel quel pour compter comme un mot. */
        const val TRUSTED = 2
        /** Mots suivants gardés pour un même mot. */
        const val MAX_NEXT = 40
        private const val HEADER = "V\t2"
    }
}
