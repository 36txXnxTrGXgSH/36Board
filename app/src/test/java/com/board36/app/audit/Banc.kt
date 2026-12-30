package com.board36.app.audit

import android.content.Context
import android.text.InputType
import android.text.Selection
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import com.board36.app.TestKeyboard
import com.board36.app.data.Prefs
import com.board36.app.data.UserData
import com.board36.app.engine.UserDictionary
import com.board36.app.ime.Board36Service
import com.board36.app.ime.Codes
import com.board36.app.ime.EmojiPanelView
import com.board36.app.ime.Key
import com.board36.app.ime.KeyboardView
import com.board36.app.ime.SuggestionStripView
import org.robolectric.Robolectric
import java.io.File

/** Un vrai service branché sur un vrai champ, avec le fil d'arrière-plan sous la main. */
class Banc(
    inputType: Int = TEXTE,
    imeOptions: Int = 0,
    connexion: ((View) -> InputConnection)? = null,
    reglages: Prefs.() -> Unit = {}
) {
    class Service : Board36Service() {
        lateinit var connexion: InputConnection
        var champ = EditorInfo()
        /** Vrai : les travaux d'arrière-plan attendent [finirLesTravaux]. */
        var enAttente = false
        private val travaux = ArrayDeque<() -> Unit>()
        override fun getCurrentInputConnection(): InputConnection = connexion
        override fun getCurrentInputEditorInfo(): EditorInfo = champ
        override fun runBackground(task: () -> Unit) { if (enAttente) travaux.add(task) else task() }
        override fun runMain(task: () -> Unit) = task()
        fun finirLesTravaux() { while (travaux.isNotEmpty()) travaux.removeFirst()() }
    }

    val context: Context = ApplicationProvider.getApplicationContext()
    val prefs = Prefs(context).apply {
        autoCap = false; vibrate = false; sound = false; suggestions = true; autoCorrect = true; learnWords = true
        reglages()
    }
    var edit = EditText(context)
    val service: Service = Robolectric.buildService(Service::class.java).create().get()
    val racine: View

    init {
        service.connexion = connexion?.invoke(edit) ?: edit.onCreateInputConnection(EditorInfo())!!
        racine = service.onCreateInputView()
        ouvre(inputType, imeOptions)
    }

    /** Passe au champ suivant, vide, comme quand on touche un autre champ. */
    fun nouveauChamp(inputType: Int, imeOptions: Int = 0) {
        edit = EditText(context)
        service.connexion = edit.onCreateInputConnection(EditorInfo())!!
        ouvre(inputType, imeOptions)
    }

    private fun ouvre(inputType: Int, imeOptions: Int) {
        service.champ = EditorInfo().apply { this.inputType = inputType; this.imeOptions = imeOptions }
        service.onStartInputView(service.champ, false)
        racine.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.AT_MOST))
        racine.layout(0, 0, racine.measuredWidth, racine.measuredHeight)
    }

    val texte: String get() = edit.text.toString()
    val clavier get() = trouve(racine, KeyboardView::class.java)!!
    val bande get() = trouve(racine, SuggestionStripView::class.java)!!
    val emoji get() = trouve(racine, EmojiPanelView::class.java)!!

    private fun <T : View> trouve(v: View, c: Class<T>): T? {
        if (c.isInstance(v)) return c.cast(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) trouve(v.getChildAt(i), c)?.let { return it }
        return null
    }

    /** Ce qu'Android dit au clavier après chaque changement du champ. */
    fun curseur() {
        val a = Selection.getSelectionStart(edit.text); val b = Selection.getSelectionEnd(edit.text)
        service.onUpdateSelection(a, b, a, b,
            BaseInputConnection.getComposingSpanStart(edit.text), BaseInputConnection.getComposingSpanEnd(edit.text))
    }

    fun place(debut: Int, fin: Int = debut) { Selection.setSelection(edit.text, debut, fin); curseur() }

    fun tape(s: String) {
        for (c in s) { if (c == ' ') service.onKey(Codes.SPACE, null) else service.onKey(c.code, c.toString()); curseur() }
    }

    fun efface() { service.onKey(Codes.DELETE, null); curseur() }

    fun trace(mot: String) {
        val (x, y, n) = TestKeyboard.gestureFor(mot)
        service.onGestureFinished(x, y, n, TestKeyboard.geometry)
    }

    fun touche(quoi: (Key) -> Boolean): Key = clavier.currentLayout()!!.keys.first(quoi)

    /** Appuie sur une touche, là où elle est dessinée. */
    fun appuie(label: String) { val k = touche { it.label == label }; doigt(clavier, k.centerX(), k.centerY()); curseur() }

    fun appris() = UserDictionary(File(context.filesDir, UserData.DICTIONARY_FILE)).also { service.onFinishInputView(false); it.load() }

    companion object {
        const val TEXTE = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        const val SECRET = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD

        fun evenement(v: View, action: Int, x: Float, y: Float) {
            val e = MotionEvent.obtain(0, 0, action, x, y, 0); v.dispatchTouchEvent(e); e.recycle()
        }
        fun doigt(v: View, x: Float, y: Float) { evenement(v, MotionEvent.ACTION_DOWN, x, y); evenement(v, MotionEvent.ACTION_UP, x, y) }
    }
}
