package com.board36.app.essai

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.InputType.*
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout

/** Version d'essai seulement : un champ de saisie du type demandé (« --es champ pin »). */
class ChampActivity : Activity() {

    override fun onCreate(state: Bundle?) { super.onCreate(state); montre(intent) }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); montre(intent) }

    private fun montre(intent: Intent) {
        val champ = intent.getStringExtra("champ") ?: "texte"
        val vue: View = if (champ == "touches") Touches(this) else EditText(this).apply {
            contentDescription = "essai"
            inputType = TYPES.getValue(champ)
            if (champ == "recherche") imeOptions = EditorInfo.IME_ACTION_SEARCH
            if (champ == "prive") imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            setOnEditorActionListener { _, action, _ -> append("[action $action]"); true }
            setText(intent.getStringExtra("texte") ?: ""); setSelection(text.length)
        }
        setContentView(FrameLayout(this).apply { fitsSystemWindows = true; addView(vue) })
        vue.requestFocus()
        vue.postDelayed({ getSystemService(InputMethodManager::class.java).showSoftInput(vue, 0) }, 200)
    }

    /** Ni texte ni curseur : seulement les touches reçues, comme un terminal ou un jeu. */
    private class Touches(c: Activity) : View(c) {
        init { isFocusableInTouchMode = true; contentDescription = "touches" }
        override fun onCheckIsTextEditor() = true
        override fun onCreateInputConnection(e: EditorInfo) = BaseInputConnection(this, false).also { e.inputType = TYPE_NULL }
        override fun onKeyDown(code: Int, event: KeyEvent): Boolean { contentDescription = "$contentDescription $code"; return true }
    }

    private companion object {
        val TYPES = mapOf(
            "texte" to (TYPE_CLASS_TEXT or TYPE_TEXT_FLAG_MULTI_LINE or TYPE_TEXT_FLAG_CAP_SENTENCES),
            "minuscules" to (TYPE_CLASS_TEXT or TYPE_TEXT_FLAG_MULTI_LINE), "prive" to (TYPE_CLASS_TEXT or TYPE_TEXT_FLAG_MULTI_LINE),
            "recherche" to TYPE_CLASS_TEXT, "majuscules" to (TYPE_CLASS_TEXT or TYPE_TEXT_FLAG_CAP_CHARACTERS),
            "secret" to (TYPE_CLASS_TEXT or TYPE_TEXT_VARIATION_PASSWORD), "adresse" to (TYPE_CLASS_TEXT or TYPE_TEXT_VARIATION_URI),
            "nombre" to TYPE_CLASS_NUMBER, "montant" to (TYPE_CLASS_NUMBER or TYPE_NUMBER_FLAG_DECIMAL),
            "pin" to (TYPE_CLASS_NUMBER or TYPE_NUMBER_VARIATION_PASSWORD), "telephone" to TYPE_CLASS_PHONE, "date" to TYPE_CLASS_DATETIME)
    }
}
