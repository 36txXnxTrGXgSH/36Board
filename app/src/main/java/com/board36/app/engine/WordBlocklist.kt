package com.board36.app.engine

import java.io.File

/**
 * Mots que le clavier ne doit jamais proposer.
 *
 * On bloque exactement ce qui est affiché, à la casse près : bloquer « l'Afrique »
 * n'empêche pas « Afrique » de sortir ailleurs. C'est le comportement le plus
 * prévisible — on bannit ce que l'on a vu de trop.
 */
class WordBlocklist(private val file: File?) {

    private val words = LinkedHashSet<String>()
    private var dirty = false
    /** Le fichier existe mais n'a pas pu être lu : l'enregistrer effacerait ce qu'il contient. */
    private var unreadable = false

    @Synchronized
    fun load() {
        words.clear()
        dirty = false
        unreadable = false
        val f = file ?: return
        if (!f.exists()) return
        try {
            for (line in f.readLines()) {
                val w = line.trim()
                if (w.isNotEmpty()) words.add(w.lowercase())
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
                words.joinToString("\n")
            }
            try {
                Storage.writeAtomically(f, text)
            } catch (_: Exception) {
                synchronized(this) { dirty = true }
            }
        }
    }

    private val writing = Any()

    @Synchronized
    fun isBlocked(word: String): Boolean =
        words.isNotEmpty() && words.contains(word.lowercase())

    @Synchronized
    fun add(word: String): Boolean {
        val w = Storage.sanitizeEntry(word, MAX_LENGTH) ?: return false
        return words.add(w.lowercase()).also { if (it) dirty = true }
    }

    @Synchronized
    fun remove(word: String) {
        if (words.remove(word.trim().lowercase())) dirty = true
    }

    @Synchronized
    fun clear() {
        if (words.isNotEmpty() || unreadable) dirty = true
        unreadable = false      // tout effacer, c'est aussi ce qu'on n'a pas su lire
        words.clear()
    }

    @Synchronized
    fun all(): List<String> = words.toList().sorted()

    companion object {
        const val MAX_LENGTH = 64
    }
}
