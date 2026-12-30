package com.board36.app.audit

import android.text.InputType
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import android.view.inputmethod.EditorInfo
import com.board36.app.TestKeyboard
import com.board36.app.engine.GestureDecoder
import com.board36.app.engine.Suggester
import com.board36.app.engine.UserDictionary
import com.board36.app.engine.WordBlocklist
import com.board36.app.ime.Board36Service
import com.board36.app.ime.Codes
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Défauts trouvés par la seconde lecture : dans les corrections de la 1.16, ou restés de la 1.15. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RelectureTest {

    @get:Rule val dossier = TemporaryFolder()
    private val dico = TestKeyboard.dictionary
    private fun corrige(mot: String, u: UserDictionary = UserDictionary(null)) = Suggester(dico, u).suggest(mot, null).autoCorrect

    // ------------------------------------------------------------ mots

    @Test fun `R-1 l'apostrophe oubliee revient`() {
        val attendus = listOf("cetait" to "c'était", "cest" to "c'est", "jespere" to "j'espère", "lheure" to "l'heure", "dhabitude" to "d'habitude",
            "daccord" to "d'accord", "lecole" to "l'école", "Jarrive" to "J'arrive", "sil" to "s'il", "jai" to "j'ai", "quil" to "qu'il",
            "dun" to "d'un", "quon" to "qu'on", "sagit" to "s'agit", "nimporte" to "n'importe", "taime" to "t'aime", "detre" to "d'être", "jen" to "j'en")
        assertEquals(attendus, attendus.map { it.first to corrige(it.first) })
        for (m in listOf("quelle", "dune", "lavait", "mange", "savoir", "jetais", "lune", "test")) assertNull(m, corrige(m))
    }

    @Test fun `R-1 un mot ordinaire inacheve ne recoit pas d'apostrophe`() {
        for (m in listOf("tan", "den", "sou", "nai", "mai", "cavion", "tun", "dau", "lar")) assertFalse(m, corrige(m).orEmpty().contains('\''))
    }

    @Test fun `R-1 un mot compose ajoute a la main se propose et se trace`() {
        val u = UserDictionary(null); u.addWord("abonne-toi")
        assertTrue("abonne-toi" in Suggester(dico, u).suggest("abonnet", null).words)
        val (x, y, n) = TestKeyboard.gestureFor("abonnetoi")
        assertTrue("abonne-toi" in GestureDecoder(dico, u).decode(x, y, n, TestKeyboard.geometry))
    }

    @Test fun `R-2 les accents reviennent dans les mots composes`() {
        val attendus = listOf("la-bas" to "là-bas", "celui-la" to "celui-là", "la-haut" to "là-haut", "vis-a-vis" to "vis-à-vis", "peut-etre" to "peut-être")
        assertEquals(attendus, attendus.map { it.first to corrige(it.first) })
        for (m in listOf("l'a", "d'une", "s'en", "l'an", "maison-crayon", "dit-il", "là-bas", "porte-la")) assertNull(m, corrige(m))
    }

    @Test fun `R-15 le signe final d'un mot connu reste`() {
        val b = Banc(); b.tape("porte- mot' ")
        assertEquals("porte- mot' ", b.texte)
    }

    @Test fun `R-14 un mot bloque n'est plus propose comme suite`() {
        val u = UserDictionary(null); repeat(3) { u.learnBigram("de", "zut"); u.learnBigram("de", "la") }
        val l = WordBlocklist(null); l.add("zut")
        assertEquals(listOf("la"), Suggester(dico, u, l).suggest("", "de").words)
    }

    // ------------------------------------------------------------ ordre d'écriture

    @Test fun `R-3 trace, virgule, trace s'ecrivent dans l'ordre`() {
        val b = Banc(); b.service.enAttente = true
        b.trace("bonjour"); b.service.onKey(','.code, ","); b.trace("demain"); b.service.finirLesTravaux(); b.curseur()
        assertEquals("bonjour, demain", b.texte)
    }

    @Test fun `R-3 une seule majuscule apres un trace en attente`() {
        val b = Banc(); b.clavier.shiftState = 1; b.service.enAttente = true
        b.trace("bonjour"); for (c in listOf("t", "o", "i")) b.appuie(c)
        b.service.finirLesTravaux(); b.curseur()
        assertEquals("Bonjour toi", b.texte)
    }

    @Test fun `R-3 la majuscule demandee pendant l'attente est gardee`() {
        val b = Banc(); b.service.enAttente = true
        b.trace("bonjour"); b.clavier.shiftState = 1; b.service.finirLesTravaux(); b.appuie("p")
        assertEquals("bonjour P", b.texte)
    }

    @Test fun `R-3 ce qui est tape avant de quitter le champ y reste`() {
        val b = Banc(); val ancien = b.edit; b.service.enAttente = true
        b.trace("bonjour"); b.service.onKey('o'.code, "o"); b.service.onKey('k'.code, "k"); b.service.onKey(Codes.ENTER, null)
        b.service.onFinishInputView(true); b.nouveauChamp(Banc.TEXTE); b.service.finirLesTravaux()
        assertEquals("ok", ancien.text.toString()); assertEquals("", b.texte)
    }

    // ------------------------------------------------------------ réglages

    @Test fun `R-4 un champ des reglages garde le mot tel quel`() {
        val b = Banc(); b.service.champ = EditorInfo().apply { inputType = InputType.TYPE_CLASS_TEXT; imeOptions = EditorInfo.IME_ACTION_DONE; privateImeOptions = Board36Service.AS_TYPED }
        b.service.onStartInputView(b.service.champ, false)
        b.tape("kevina"); b.service.onKey(Codes.ENTER, null)
        assertEquals("kevina", b.texte); assertFalse(b.appris().contains("kevina"))
    }

    @Test fun `R-8 tout effacer efface aussi un fichier illisible`() {
        val d = File(dossier.root, "d.txt"); d.mkdir()
        val u = UserDictionary(d); u.load(); val l = WordBlocklist(d); l.load()
        d.delete(); d.writeText("W\tsecret\t3\n")
        u.clear(); u.save(); assertFalse("secret" in d.readText())
        d.writeText("secret\n"); l.clear(); l.save(); assertFalse("secret" in d.readText())
    }

    // ------------------------------------------------------------ gestes

    @Test fun `R-7 revenir en arriere garde la selection`() {
        val b = Banc(); b.edit.setText("un deux trois"); b.place(3, 7)
        b.service.onDeleteSwipeStart(); b.service.onDeleteSwipe(2, false); b.service.onDeleteSwipe(0, false); b.service.onDeleteSwipeEnd(true)
        assertEquals("un deux trois", b.texte)
    }

    @Test fun `R-13 un cran de balayage n'efface que le nombre`() {
        val b = Banc(); b.edit.setText("le 0612345678"); b.place(13)
        b.service.onDeleteSwipeStart(); b.service.onDeleteSwipe(1, false); b.service.onDeleteSwipeEnd(true)
        assertEquals("le ", b.texte)
    }

    @Test fun `R-12 un second doigt n'interrompt pas le balayage d'effacement`() {
        val b = Banc(); b.edit.setText("un deux trois"); b.place(13)
        val v = b.clavier; val k = b.touche { it.code == Codes.DELETE }; val x = k.centerX(); val y = k.centerY()
        Banc.evenement(v, MotionEvent.ACTION_DOWN, x, y); Banc.evenement(v, MotionEvent.ACTION_MOVE, x - k.w * 0.7f, y)
        val c = { px: Float, py: Float -> MotionEvent.PointerCoords().apply { this.x = px; this.y = py; pressure = 1f; size = 1f } }
        val p = { i: Int -> MotionEvent.PointerProperties().apply { id = i } }
        fun deux(action: Int) { val e = MotionEvent.obtain(0, 0, action or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 2, arrayOf(p(0), p(1)), arrayOf(c(x - k.w * 0.7f, y), c(200f, y)), 0, 0, 1f, 1f, 0, 0, 0, 0); v.dispatchTouchEvent(e); e.recycle() }
        deux(MotionEvent.ACTION_POINTER_DOWN); deux(MotionEvent.ACTION_POINTER_UP)
        Banc.evenement(v, MotionEvent.ACTION_UP, x - k.w * 0.7f, y); b.curseur()
        assertEquals("un ", b.texte)
        b.tape("ok"); assertEquals("un ok", b.texte)
        b.place(1); assertTrue("le clavier suit de nouveau le curseur", b.service.visibleSuggestions().isNotEmpty())
    }

    @Test fun `R-11 bloquer le mot qu'on tape ne l'efface pas`() {
        val b = Banc(); b.tape("maison"); b.service.onBlockWord("maison"); b.curseur()
        assertEquals("maison", b.texte); b.tape(" "); assertEquals("maison ", b.texte)
    }

    @Test fun `R-6 les symboles restent accessibles dans un champ de chiffres`() {
        val b = Banc(InputType.TYPE_CLASS_NUMBER); b.service.onKey(Codes.LETTERS, null); b.service.onKey(Codes.SYMBOLS, null)
        assertTrue(b.clavier.currentLayout()!!.keys.any { it.label == "@" })
    }

    // ------------------------------------------------------------ lecteur d'écran

    private fun AccessibilityNodeProvider.numero(nom: String) = (0..200).first { createAccessibilityNodeInfo(it)?.contentDescription?.startsWith(nom) == true }

    @Test fun `R-5 une proposition disparue puis revenue se selectionne de nouveau`() {
        val b = Banc(); b.tape("bonj"); val p = b.bande.accessibilityNodeProvider; val id = p.numero("bonjour")
        assertTrue(p.performAction(id, AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null))
        b.bande.clear(); p.performAction(id, AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS, null)
        b.efface(); b.tape("j")
        assertTrue(p.performAction(p.numero("bonjour"), AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null))
    }

    @Test fun `R-10 le lecteur d'ecran verrouille les majuscules`() {
        val b = Banc(); val p = b.clavier.accessibilityNodeProvider; val id = p.numero("Majuscule")
        val verrou = p.createAccessibilityNodeInfo(id)!!.actionList.first { it.label == "Verrouiller les majuscules" }
        assertTrue(p.performAction(id, verrou.id, null)); assertEquals(2, b.clavier.shiftState)
        for (n in listOf("A", "B")) { p.performAction(p.numero(n), AccessibilityNodeInfo.ACTION_CLICK, null); b.curseur() }
        assertEquals("AB", b.texte)
    }
}
