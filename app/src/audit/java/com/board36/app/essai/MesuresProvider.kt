package com.board36.app.essai

import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.os.Bundle
import android.os.Debug
import com.board36.app.engine.Fr
import com.board36.app.engine.FrenchDictionary
import com.board36.app.engine.GestureDecoder
import com.board36.app.engine.KeyGeometry
import com.board36.app.engine.Suggester
import com.board36.app.engine.UserDictionary
import java.io.File

/**
 * Version d'essai seulement : mesure le moteur sans écran et sans toucher au clavier de l'appareil.
 *     adb shell content call --uri content://com.board36.app.audit.mesures --method moteur
 * Mots tirés du dictionnaire livré ; dictionnaire personnel inventé, dans le cache, effacé ensuite.
 */
class MesuresProvider : ContentProvider() {

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val out = Bundle(); val ctx = context!!
        val file = File(ctx.cacheDir, "mesures_dico.txt")
        fun ms(block: () -> Unit): Double { val t = System.nanoTime(); block(); return (System.nanoTime() - t) / 1e6 }

        var dict: FrenchDictionary? = null
        out.putString("chargement_a_froid_ms", "%.0f".format(ms { dict = ctx.assets.open("fr_dict.txt").use { FrenchDictionary.load(it) } }))
        val d = dict!!
        Runtime.getRuntime().gc()
        out.putString("memoire_java_mo", "%.1f".format((Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1e6))
        out.putString("pss_mo", "%.1f".format(Debug.getPss() / 1e3))

        // 600 mots courants : un sur cinq parmi les 3 000 plus fréquents
        val common = (0 until COUNT).sortedByDescending { d.freq(it) }.take(3000).filterIndexed { i, _ -> i % 5 == 0 }.map { d.word(it) }
            .filter { w -> Fr.normalize(w).let { n -> n.length >= 3 && n.all { it in 'a'..'z' } } }

        // dictionnaire personnel de 2 000 mots inventés et 4 000 enchaînements
        file.delete()
        val user = UserDictionary(file)
        val r = java.util.Random(36); fun made() = String(CharArray(8) { 'a' + r.nextInt(26) })
        val mine = List(2000) { made() }; mine.forEach { user.learnWord(it); user.learnWord(it) }
        repeat(4000) { user.learnBigram(common[r.nextInt(common.size)], common[r.nextInt(common.size)]) }
        out.putString("dico_personnel_enregistrer_ms", "%.1f".format(ms { user.save() }))
        out.putString("dico_personnel_charger_ms", "%.1f".format(ms { UserDictionary(file).load() }))

        // ce qui est fait à chaque lettre tapée
        val s = Suggester(d, user); val t = ArrayList<Double>()
        repeat(2) { round -> t.clear(); for (w in common) for (n in 1..w.length) t += ms { s.suggest(w.take(n), "de") } }
        out.putString("proposition_ms", stats(t))
        val one = ArrayList<Double>(); repeat(20) { for (c in 'a'..'z') one += ms { s.suggest(c.toString(), null) } }
        out.putString("proposition_1_lettre_ms", stats(one))

        // ce qui est fait à la fin d'un tracé
        val geo = KeyGeometry().apply {
            keyW = 108f; keyH = 141f
            listOf("azertyuiop" to 0f, "qsdfghjklm" to 0f, " wxcvbn" to 54f).forEachIndexed { row, (keys, dx) ->
                keys.forEachIndexed { i, c -> if (c != ' ') { val k = c - 'a'; cx[k] = dx + i * 108f + 54f; cy[k] = row * 141f + 70f; present[k] = true } }
            }
        }
        val g = GestureDecoder(d, user); val traces = ArrayList<Double>(); var found = 0; var total = 0
        repeat(2) { round -> traces.clear(); found = 0; total = 0
            for (w in common) {
                val keys = Fr.normalize(w).map { it - 'a' }; val x = ArrayList<Float>(); val y = ArrayList<Float>()
                for (i in 0 until keys.size - 1) for (k in 0 until 8) {
                    x += geo.cx[keys[i]] + (geo.cx[keys[i + 1]] - geo.cx[keys[i]]) * k / 8 + r.nextFloat() * 24 - 12
                    y += geo.cy[keys[i]] + (geo.cy[keys[i + 1]] - geo.cy[keys[i]]) * k / 8 + r.nextFloat() * 24 - 12
                }
                x += geo.cx[keys.last()]; y += geo.cy[keys.last()]
                val px = x.toFloatArray(); val py = y.toFloatArray(); var found1 = emptyList<String>()
                traces += ms { found1 = g.decode(px, py, px.size, geo) }
                total++; if (found1.any { Fr.normalize(it) == Fr.normalize(w) }) found++
            }
        }
        out.putString("trace_ms", stats(traces)); out.putString("traces_reconnus", "$found/$total")
        file.delete()
        return out
    }

    private fun stats(t: List<Double>): String { val s = t.sorted(); return "%.2f/%.2f/%.2f".format(s[s.size / 2], s[s.size * 95 / 100], s.last()) }

    override fun onCreate() = true
    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, v: ContentValues?) = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0

    private companion object { const val COUNT = 150_047 }
}
