package com.board36.app.audit

import com.board36.app.TestKeyboard
import com.board36.app.engine.AzertyModel
import com.board36.app.engine.Fr
import com.board36.app.engine.Suggester
import com.board36.app.engine.UserDictionary
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Ce que fait l'espace après un mot mal tapé ou pas fini, sur les 3 000 mots les plus courants
 * d'au moins quatre lettres. Les fautes sont tirées au sort, toujours les mêmes (graine fixe).
 */
class CorrectionAutomatiqueTest {

    private val dict = TestKeyboard.dictionary
    private val suggester = Suggester(dict, UserDictionary(null))
    private val mots = (0 until dict.size).filter { dict.normLength(it) >= 4 && Fr.normalize(dict.word(it)).length == dict.wordLength(it) }
        .sortedByDescending { dict.freq(it) }.take(3000).map { dict.word(it) }

    private class Compte(var bon: Int = 0, var laisse: Int = 0, var suite: Int = 0, var faux: Int = 0) {
        val total get() = bon + laisse + suite + faux
        fun part(n: Int) = 100f * n / total
    }

    private fun mesure(nom: String, abime: (String, Random) -> String?): Compte {
        val hasard = Random(36); val c = Compte(); val exemples = ArrayList<String>()
        for (mot in mots) {
            val tape = abime(Fr.normalize(mot), hasard) ?: continue
            if (dict.knows(tape) || dict.indexOfNorm(tape) >= 0) continue
            when (val auto = suggester.suggest(tape, null).autoCorrect) {
                null -> c.laisse++
                mot -> c.bon++
                else -> if (Fr.normalize(auto).startsWith(tape)) c.suite++ else { c.faux++; if (hasard.nextInt(40) == 0) exemples.add("$tape→$auto") }
            }
        }
        println("%-22s %4d cas : bon %5.1f %%, laissé %5.1f %%, prolongé %5.1f %%, autre mot %5.1f %%   %s".format(nom, c.total, c.part(c.bon), c.part(c.laisse), c.part(c.suite), c.part(c.faux), exemples.take(6)))
        return c
    }

    @Test fun `un mot pas fini n'est pas change en un autre`() {
        for (n in 2..3) { val c = mesure("il manque $n lettres") { m, _ -> if (m.length - n >= 3) m.dropLast(n) else null }
            assertTrue("${c.part(c.faux)} % changés en un autre mot", c.part(c.faux) < 8f) }
    }

    @Test fun `les fautes courantes restent corrigees`() {
        val bon = listOf(
            mesure("dernière lettre oubliée") { m, _ -> m.dropLast(1) },
            mesure("lettre oubliée") { m, h -> h.nextInt(1, m.length - 1).let { m.removeRange(it, it + 1) } },
            mesure("touche voisine") { m, h -> val i = h.nextInt(m.length); val v = AzertyModel.neighborsOf(m[i]); m.replaceRange(i, i + 1, v[h.nextInt(v.length)].toString()) },
            mesure("lettre doublée") { m, h -> val i = h.nextInt(m.length); m.substring(0, i + 1) + m.substring(i) },
            mesure("deux lettres inversées") { m, h -> val i = h.nextInt(m.length - 1); if (m[i] == m[i + 1]) null else m.substring(0, i) + m[i + 1] + m[i] + m.substring(i + 2) }
        ).map { it.part(it.bon) }
        assertTrue("part corrigée : $bon", bon.average() > 60)
    }
}
