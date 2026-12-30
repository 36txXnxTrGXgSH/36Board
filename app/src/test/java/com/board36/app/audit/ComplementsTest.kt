package com.board36.app.audit

import android.content.Context
import android.text.InputType
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnectionWrapper
import com.board36.app.TestKeyboard
import com.board36.app.data.Prefs
import com.board36.app.engine.Fr
import com.board36.app.engine.Suggester
import com.board36.app.engine.UserDictionary
import com.board36.app.engine.WordBlocklist
import com.board36.app.ime.Codes
import com.board36.app.ime.Layouts
import com.board36.app.ime.PopupOverlayView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** Ce qui entoure chaque correction : les cas qu'elle ne doit pas casser. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ComplementsTest {

    @get:Rule val dossier = TemporaryFolder()

    // ------------------------------------------------------------ tracé et frappe

    @Test fun `une lettre tapee pendant le decodage s'ecrit apres le mot trace`() {
        val b = Banc()
        b.service.enAttente = true
        b.trace("bonjour"); b.tape("toi")
        assertEquals("", b.texte)
        b.service.finirLesTravaux()
        assertEquals("bonjour toi", b.texte)
        b.tape(" et"); b.service.finirLesTravaux()
        assertEquals("bonjour toi et", b.texte)
    }

    @Test fun `le meme champ relance garde le mot trace`() {
        val b = Banc(); b.service.enAttente = true
        b.trace("bonjour"); b.service.onStartInputView(b.service.champ, true); b.service.finirLesTravaux()
        assertEquals("bonjour", b.texte)
    }

    // ------------------------------------------------------------ balayage d'effacement

    /** Un éditeur qui ne signale pas ses déplacements de curseur, ou ne dit pas où il est. */
    private fun editeur(texte: String, position: Int, place: Int?): Banc {
        val b = Banc()
        b.edit.setText(texte); b.edit.setSelection(position)
        b.service.connexion = object : InputConnectionWrapper(b.edit.onCreateInputConnection(EditorInfo())!!, false) {
            override fun getExtractedText(r: ExtractedTextRequest?, flags: Int): ExtractedText? =
                place?.let { ExtractedText().apply { text = texte; selectionStart = it; selectionEnd = it } }
        }
        return b
    }

    private fun Banc.balaie(crans: Int) { service.onDeleteSwipeStart(); service.onDeleteSwipe(crans, false); service.onDeleteSwipeEnd(true) }

    @Test fun `B-29 le balayage efface ce qui precede le curseur meme s'il n'a pas ete signale`() {
        val b = editeur("un deux trois quatre", 13, 13); b.balaie(1)
        assertEquals("un deux  quatre", b.texte)
    }

    @Test fun `B-29 sans la place du curseur le balayage efface quand meme le bon mot`() {
        val b = editeur("un deux trois quatre", 13, null); b.balaie(1)
        assertEquals("un deux  quatre", b.texte)
    }

    @Test fun `B-29 si le champ se trompe de place rien d'autre n'est efface`() {
        val b = editeur("un deux trois quatre", 13, 20); b.balaie(1)
        assertEquals("un deux trois quatre", b.texte)
    }

    @Test fun `un balayage sur une selection efface la selection`() {
        val b = Banc(); b.edit.setText("un deux trois"); b.place(3, 7); b.balaie(3)
        assertEquals("un  trois", b.texte)
        val c = Banc(); c.edit.setText("un deux trois"); c.place(3, 7)
        c.service.onDeleteSwipeStart(); c.service.onDeleteSwipe(3, false); c.service.onDeleteSwipeEnd(false)
        assertEquals("un deux trois", c.texte)
    }

    // ------------------------------------------------------------ fichiers

    @Test fun `le dictionnaire d'avant garde tous ses mots en service`() {
        val f = dossier.newFile("d.txt"); f.writeText("W\tPayneau\t1\nW\tzorglub\t5\nB\tde\tdemain\t3\n")
        val u = UserDictionary(f); u.load()
        assertTrue(u.isTrusted("Payneau")); assertTrue(u.isTrusted("zorglub")); assertEquals(listOf("demain"), u.nextWords("de"))
        u.learnWord("nouveau"); u.save()
        val v = UserDictionary(f); v.load()
        assertTrue(v.isTrusted("Payneau")); assertFalse("vu une fois", v.isTrusted("nouveau")); assertTrue(v.contains("nouveau"))
        assertEquals(5, v.countOf("zorglub")); assertEquals(listOf("demain"), v.nextWords("de"))
    }

    @Test fun `un fichier illisible n'est jamais remplace`() {
        val d = dossier.newFolder("illisible.txt"); File(d, "x").writeText("x")
        val u = UserDictionary(d); u.load(); u.learnWord("bidule"); u.save()
        val l = WordBlocklist(d); l.load(); l.add("bidule"); l.save()
        assertTrue(d.isDirectory); assertEquals(listOf("x"), d.list()!!.toList())
    }

    // ------------------------------------------------------------ mots

    @Test fun `lettres etrangeres`() {
        for ((mot, base) in listOf("Søren" to "soren", "ŁÓDŹ" to "lodz", "đoković" to "dokovic", "Škoda" to "skoda", "ŵ" to "w", "ĝ" to "g",
            "l’été-là" to "letela", "πµƒ√†®" to "", "привет" to "", "日本" to "", "½²" to "", "ẞ" to "ss"))
            assertEquals(mot, base, Fr.normalize(mot))
    }

    @Test fun `un mot compose est connu par ses morceaux`() {
        val d = TestKeyboard.dictionary
        for (m in listOf("l'école", "qu’elle", "dit-il", "m'est-il", "prends-en", "aujourd'hui", "École", "ÉCOLE")) assertTrue(m, d.knows(m))
        for (m in listOf("zorglub", "l'zorglub", "école-", "'école", "xx'école", "maison-crayon", "")) assertFalse(m, d.knows(m))
        assertTrue("deux mots français collés ne se corrigent pas", d.knows("maison-crayon", anyCompound = true))
    }

    @Test fun `un nom compose s'apprend et ne se corrige pas`() {
        val b = Banc(); repeat(2) { b.tape("maison-crayon ") }
        assertEquals("maison-crayon maison-crayon ", b.texte)
        assertEquals(2, b.appris().countOf("maison-crayon"))
    }

    @Test fun `un identifiant n'est ni corrige ni appris`() {
        val b = Banc(); b.tape("dupnot@exemple kzrt12 ")
        assertTrue(b.texte, b.texte.startsWith("dupnot@"))
        assertFalse(b.appris().contains("dupnot")); assertFalse(b.appris().contains("kzrt"))
    }

    @Test fun `un mot personnel vu deux fois se propose`() {
        val u = UserDictionary(null); val s = Suggester(TestKeyboard.dictionary, u)
        u.learnWord("Payneau"); assertFalse("Payneau" in s.suggest("payn", null).words)
        u.learnWord("Payneau"); assertTrue("Payneau" in s.suggest("payn", null).words)
        assertEquals("Payneau", s.suggest("payneau", null).words.first())
    }

    // ------------------------------------------------------------ clavier

    @Test fun `le clavier garde sa hauteur en changeant de page`() {
        val b = Banc { numberRow = true }
        val h = b.clavier.desiredHeight
        for (code in listOf(Codes.SYMBOLS, Codes.SYMBOLS2, Codes.LETTERS)) { b.service.onKey(code, null); assertEquals(h, b.clavier.desiredHeight) }
        b.nouveauChamp(InputType.TYPE_CLASS_PHONE); assertEquals(h, b.clavier.desiredHeight)
    }

    @Test fun `depuis le pave numerique on va aux lettres et on en revient`() {
        val b = Banc(InputType.TYPE_CLASS_NUMBER)
        b.service.onKey(Codes.LETTERS, null); assertTrue(b.clavier.currentLayout()!!.keys.any { it.isLetter })
        b.service.onKey(Codes.SYMBOLS, null); assertFalse(b.clavier.currentLayout()!!.keys.any { it.isLetter })
        b.service.onToolbarAction(1); b.service.onEmojiKey(Codes.LETTERS)
        assertFalse(b.clavier.currentLayout()!!.keys.any { it.isLetter })
    }

    @Test fun `un appui long sans bouger garde la touche meme au bord`() {
        val vue = PopupOverlayView(Banc().context)
        vue.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(700, View.MeasureSpec.EXACTLY))
        vue.layout(0, 0, 1080, 700)
        val plan = Layouts.letters(true); plan.layout(1080f, 700f, 9f, 15f)
        val point = plan.keys.first { it.label == "." }
        vue.showAccents(point, listOf(".") + point.popup.map { it.toString() }, 100f)
        for (dx in listOf(0f, 4f, -6f, 10f)) vue.moveAccents(point.centerX() + dx)
        assertEquals(".", vue.hideAccents(true))
        assertNull(vue.hideAccents(true))
    }

    // ------------------------------------------------------------ lecteur d'écran

    private fun AccessibilityNodeProvider.tous(): List<Pair<Int, AccessibilityNodeInfo>> {
        val hote = createAccessibilityNodeInfo(AccessibilityNodeProvider.HOST_VIEW_ID)!!
        return (0..5000).mapNotNull { id -> createAccessibilityNodeInfo(id)?.let { id to it } }.also { assertEquals(hote.childCount, it.size) }
    }
    private fun List<Pair<Int, AccessibilityNodeInfo>>.nomme(nom: String) =
        firstOrNull { it.second.contentDescription == nom } ?: throw AssertionError("« $nom » absent de ${map { it.second.contentDescription }}")

    @Test fun `le lecteur d'ecran ecrit une phrase`() {
        val b = Banc()
        fun touche(nom: String) { val p = b.clavier.accessibilityNodeProvider; assertTrue(p.performAction(p.tous().nomme(nom).first, AccessibilityNodeInfo.ACTION_CLICK, null)); b.curseur() }
        for (n in listOf("Majuscule", "S", "a", "l", "u", "t", "Espace", "o", "Effacer", "Chiffres et symboles", "4", "Lettres", "Entrée")) touche(n)
        assertEquals("Salut 4\n", b.texte)
    }

    @Test fun `le lecteur d'ecran atteint les accents, les propositions et le blocage`() {
        val b = Banc(); var p = b.clavier.accessibilityNodeProvider
        val (id, e) = p.tous().nomme("e")
        val accent = e.actionList.first { it.label == "é" }
        assertTrue(p.performAction(id, accent.id, null)); b.curseur()
        assertEquals("é", b.texte)
        b.tape("co"); p = b.bande.accessibilityNodeProvider
        val propositions = p.tous().filter { "proposition" in it.second.contentDescription }
        assertTrue(propositions.isNotEmpty())
        val mot = propositions.last().second.contentDescription.toString().substringBefore(",")
        assertTrue(p.performAction(propositions.last().first, propositions.last().second.actionList.first { it.label == "Ne plus proposer" }.id, null))
        assertTrue(p.performAction(p.tous().nomme("Ne plus proposer $mot").first, AccessibilityNodeInfo.ACTION_CLICK, null))
        assertEquals(listOf(mot), b.service.blockedWords())
        assertTrue(p.performAction(0, AccessibilityNodeInfo.ACTION_CLICK, null))
        assertTrue(b.texte, b.texte.endsWith(" "))
        p.tous().nomme("Réglages de 36Board")
    }

    @Test fun `le lecteur d'ecran choisit un emoji et fait defiler`() {
        val b = Banc(); b.service.onToolbarAction(1)
        b.racine.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.AT_MOST))
        b.racine.layout(0, 0, 1080, b.racine.measuredHeight)
        val p = b.emoji.accessibilityNodeProvider
        val avant = p.tous().map { it.second.contentDescription }
        assertTrue(p.performAction(AccessibilityNodeProvider.HOST_VIEW_ID, AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null))
        assertTrue(p.tous().map { it.second.contentDescription } != avant)
        val (id, n) = p.tous().first { it.first >= 1000 }
        assertTrue(p.performAction(id, AccessibilityNodeInfo.ACTION_CLICK, null))
        assertEquals(n.contentDescription, b.texte)
        assertTrue(p.performAction(p.tous().nomme("Emoji : animaux").first, AccessibilityNodeInfo.ACTION_CLICK, null))
        assertTrue(p.tous().nomme("Emoji : animaux").second.isSelected)
    }

    @Test fun `sans lecteur d'ecran le survol ne change rien, avec lui il est pris`() {
        val b = Banc()
        fun survol(): Boolean {
            val e = MotionEvent.obtain(0, 0, MotionEvent.ACTION_HOVER_ENTER, 60f, 60f, 0); e.source = InputDevice.SOURCE_TOUCHSCREEN
            return b.clavier.dispatchGenericMotionEvent(e).also { e.recycle() }
        }
        assertFalse(survol())
        shadowOf(b.context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager).apply { setEnabled(true); setTouchExplorationEnabled(true) }
        assertTrue(survol())
    }

    // ------------------------------------------------------------ emoji

    @Test fun `les recents ne bougent pas sous le doigt`() {
        val b = Banc { recentEmoji = listOf("🍎", "🍌", "🍒") }
        b.service.onToolbarAction(1); b.emoji.setCategory(0)
        b.service.onEmoji("🍒")
        assertEquals(listOf("🍎", "🍌", "🍒"), b.emoji.items())
        assertEquals(listOf("🍒", "🍎", "🍌"), Prefs(b.context).recentEmoji)
        b.emoji.setCategory(1); b.emoji.setCategory(0)
        assertEquals(listOf("🍒", "🍎", "🍌"), b.emoji.items())
    }
}
