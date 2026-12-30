package com.board36.app.audit

import android.text.InputType
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import com.board36.app.TestKeyboard
import com.board36.app.engine.Suggester
import com.board36.app.engine.UserDictionary
import com.board36.app.engine.WordBlocklist
import com.board36.app.ime.Codes
import com.board36.app.ime.Layouts
import com.board36.app.ime.PopupOverlayView
import com.board36.app.ime.ThemeBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Un test par défaut trouvé pendant l'audit du 30/12/2026. Chacun échouait sur la 1.15. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class DefautsTest {

    @get:Rule val dossier = TemporaryFolder()

    private fun propose(debut: String, max: Int = 3) = Suggester(TestKeyboard.dictionary, UserDictionary(null)).suggest(debut, null, max)

    // ------------------------------------------------------------ propositions

    @Test fun `B-10 les mots courants sont proposes des la premiere lettre`() {
        for ((debut, mots) in listOf("e" to listOf("et", "est"), "p" to listOf("pas", "pour"), "r" to listOf("rien"), "s" to listOf("si"),
            "d" to listOf("de", "du"), "co" to listOf("comme"), "de" to listOf("des"), "re" to listOf("reste")))
            assertTrue("« $debut » propose ${propose(debut, 4).words}", propose(debut, 4).words.containsAll(mots))
    }

    @Test fun `B-04 un debut de mot n'est pas raccourci`() {
        for ((debut, mot) in listOf("bonj" to "bon", "pourq" to "pour", "aujour" to "au", "maintena" to "main"))
            assertFalse("« $debut » devient « $mot »", propose(debut).autoCorrect == mot)
    }

    @Test fun `B-11 choisir un mot du dictionnaire ne l'ajoute pas aux mots personnels`() {
        val b = Banc()
        b.tape("mais"); b.service.onPickSuggestion(1, "maison"); b.curseur()
        b.tape("l'éco"); b.service.onPickSuggestion(1, "l'école"); b.curseur()
        assertEquals(emptyList<String>(), b.appris().words())
    }

    @Test fun `B-11 taper un mot elide ou compose ne l'ajoute pas aux mots personnels`() {
        val b = Banc { autoCorrect = false }
        b.tape("l'école m'est-il qu'elle dit-on ")
        assertEquals(emptyList<String>(), b.appris().words())
    }

    @Test fun `B-11 un mot courant deja range chez les mots personnels ne passe pas devant tout`() {
        val u = UserDictionary(null); u.addWord("pompe")
        val r = Suggester(TestKeyboard.dictionary, u).suggest("p", null, 3).words
        assertFalse("propositions : $r", "pompe" in r)
    }

    @Test fun `B-12 une faute validee une fois reste corrigee ensuite`() {
        val b = Banc()
        b.tape("bonjuor"); b.service.onEmoji("🙂"); b.curseur()
        b.nouveauChamp(Banc.TEXTE); b.tape("bonjuor ")
        assertEquals("bonjour ", b.texte)
    }

    @Test fun `B-12 un mot inconnu que l'on confirme n'est plus corrige`() {
        val b = Banc()
        b.tape("bonjuor"); b.service.onPickSuggestion(0, "bonjuor"); b.curseur()
        b.nouveauChamp(Banc.TEXTE); b.tape("bonjuor ")
        assertEquals("bonjuor ", b.texte)
    }

    // ------------------------------------------------------------ saisie

    @Test fun `B-13 un mot trace ne s'ecrit pas dans le champ suivant`() {
        val b = Banc()
        b.service.enAttente = true
        b.trace("bonjour")
        b.nouveauChamp(Banc.SECRET)
        b.service.finirLesTravaux()
        assertEquals("", b.texte)
    }

    @Test fun `B-14 la proposition touchee est celle qui s'insere`() {
        val b = Banc(); b.tape("bon")
        val mot = b.bande.suggestions()[1]; val x = b.bande.width / 2f; val y = b.bande.height / 2f
        Banc.evenement(b.bande, MotionEvent.ACTION_DOWN, x, y)
        b.bande.setSuggestions(listOf("un", "deux", "trois"), -1)
        Banc.evenement(b.bande, MotionEvent.ACTION_UP, x, y)
        assertEquals("$mot ", b.texte)
    }

    @Test fun `B-16 une lettre etrangere ne coupe pas le mot`() {
        val b = Banc()
        for (mot in listOf("søren", "dušan", "józef", "đoković", "erdoğan", "łódź")) {
            b.nouveauChamp(Banc.TEXTE)
            for (c in mot) { b.service.onKey(Codes.NONE, c.toString()); b.curseur() }
            assertEquals(mot, b.texte); assertEquals(mot, b.service.composingText())
        }
    }

    @Test fun `B-17 un champ tout en majuscules le reste`() {
        val b = Banc(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS) { autoCap = true }
        b.curseur(); for (l in listOf("a", "b", "c")) b.appuie(l)
        assertEquals("ABC", b.texte)
    }

    @Test fun `B-18 retour arriere envoie une vraie touche aux applications qui l'attendent`() {
        val touches = ArrayList<Int>()
        val b = Banc(InputType.TYPE_NULL, connexion = { v -> object : BaseInputConnection(v, false) {
            override fun sendKeyEvent(e: KeyEvent): Boolean { if (e.action == KeyEvent.ACTION_DOWN) touches.add(e.keyCode); return true }
        } })
        b.service.onKey(Codes.DELETE, null)
        assertEquals(listOf(KeyEvent.KEYCODE_DEL), touches)
    }

    @Test fun `B-19 la touche entree n'annonce pas une action qu'elle ne fait pas`() {
        val b = Banc(Banc.TEXTE, EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_ENTER_ACTION)
        assertEquals("", b.touche { it.code == Codes.ENTER }.label)
        b.nouveauChamp(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_ACTION_SEARCH)
        assertTrue(b.touche { it.code == Codes.ENTER }.label.isNotEmpty())
    }

    @Test @Config(sdk = [34], qualifiers = "w320dp-h640dp-xhdpi")
    fun `B-20 tous les signes d'un appui long sont atteignables`() {
        val vue = PopupOverlayView(Banc().context)
        vue.measure(View.MeasureSpec.makeMeasureSpec(640, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.EXACTLY))
        vue.layout(0, 0, 640, 500)
        val plan = Layouts.letters(true); plan.layout(640f, 500f, 6f, 10f)
        for (k in plan.keys.filter { it.popup.length > 5 }) {
            val signes = listOf(k.label) + k.popup.map { it.toString() }
            val vus = LinkedHashSet<String>()
            for (x in 0..640 step 4) {
                vue.showAccents(k, signes, 100f); vue.moveAccents(k.centerX()); vue.moveAccents(x.toFloat()); vue.hideAccents(true)?.let(vus::add)
            }
            assertEquals("touche « ${k.label} »", signes.toSet(), vus)
        }
    }

    @Test fun `B-21 une virgule se colle au mot choisi`() {
        val b = Banc()
        b.tape("bonj"); b.service.onPickSuggestion(1, "bonjour"); b.curseur(); b.tape(",")
        assertEquals("bonjour,", b.texte)
        b.nouveauChamp(Banc.TEXTE); b.tape("bonj"); b.service.onPickSuggestion(1, "bonjour"); b.curseur(); b.tape("!")
        assertEquals("le point d'exclamation garde son espace en français", "bonjour !", b.texte)
        b.nouveauChamp(Banc.TEXTE); b.tape("bonjour ,")
        assertEquals("l'espace tapée est gardée", "bonjour ,", b.texte)
    }

    @Test fun `B-22 un mot trace en majuscules verrouillees est tout en majuscules`() {
        val b = Banc(); b.clavier.shiftState = 2; b.trace("bonjour")
        assertEquals("BONJOUR", b.texte)
    }

    @Test fun `B-23 effacer depuis les emoji retire la selection`() {
        val b = Banc(); b.tape("un deux trois "); b.place(3, 7)
        b.service.onEmojiKey(Codes.DELETE)
        assertEquals("un  trois ", b.texte)
    }

    @Test fun `B-23 arreter le defilement n'insere pas d'emoji`() {
        val b = Banc(); b.service.onToolbarAction(1)
        b.racine.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.AT_MOST))
        b.racine.layout(0, 0, 1080, b.racine.measuredHeight)
        val v = b.emoji; var t = 0L
        fun e(action: Int, y: Float) { val m = MotionEvent.obtain(0, t, action, 500f, y, 0); v.dispatchTouchEvent(m); m.recycle(); t += 8 }
        e(MotionEvent.ACTION_DOWN, 500f); for (i in 1..10) e(MotionEvent.ACTION_MOVE, 500f - i * 30); e(MotionEvent.ACTION_UP, 180f)
        e(MotionEvent.ACTION_DOWN, 400f); e(MotionEvent.ACTION_UP, 400f)
        assertEquals("", b.texte)
    }

    // ------------------------------------------------------------ pavé numérique, lecteur d'écran

    @Test fun `B-02 un champ de chiffres recoit un pave numerique`() {
        for (type in listOf(InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME,
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)) {
            val b = Banc(type); val cles = b.clavier.currentLayout()!!.keys
            assertFalse("des lettres dans un champ de type $type", cles.any { it.isLetter })
            for (c in '0'..'9') assertTrue("pas de $c", cles.any { it.label == c.toString() })
            for (c in "1234567890") b.appuie(c.toString())
            assertEquals("1234567890", b.texte)
        }
    }

    @Test fun `B-01 un lecteur d'ecran trouve les touches, les propositions et les emoji`() {
        val b = Banc(); b.tape("bonj")
        assertNotNull("clavier muet", b.clavier.accessibilityNodeProvider)
        assertNotNull("bande muette", b.bande.accessibilityNodeProvider)
        assertNotNull("emoji muets", b.emoji.accessibilityNodeProvider)
    }

    // ------------------------------------------------------------ thème, fichiers

    @Test fun `B-03 chaque palette reste lisible`() {
        for (p in ThemeBuilder.PALETTES) {
            val t = ThemeBuilder.build(p)
            assertTrue("${p.name} : Entrée ${ThemeBuilder.contrastRatio(t.actionText, t.actionKey)}", ThemeBuilder.contrastRatio(t.actionText, t.actionKey) >= 4.5f)
            assertTrue("${p.name} : indices ${ThemeBuilder.contrastRatio(t.secondaryText, t.key)}", ThemeBuilder.contrastRatio(t.secondaryText, t.key) >= 4.5f)
        }
    }

    @Test fun `B-26 les enchainements d'un mot sont bornes`() {
        val f = dossier.newFile("d.txt"); val u = UserDictionary(f)
        for (i in 1..3000) u.learnBigram("de", "mot$i")
        repeat(5) { u.learnBigram("de", "demain") }
        u.save()
        assertTrue("${f.readLines().size} enchaînements gardés", f.readLines().size <= 100)
        assertEquals(listOf("demain"), u.nextWords("de"))
    }

    @Test fun `B-28 la liste des mots bloques n'est reecrite que si elle change`() {
        val f = dossier.newFile("b.txt"); f.writeText("truc"); val l = WordBlocklist(f); l.load()
        f.setLastModified(1_000_000_000_000L); l.save()
        assertEquals(1_000_000_000_000L, f.lastModified())
        l.add("machin"); l.save()
        assertEquals(setOf("truc", "machin"), f.readLines().toSet())
    }
}
