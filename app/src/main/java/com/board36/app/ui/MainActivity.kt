package com.board36.app.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PlatformImeOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.board36.app.data.CacheMarkers
import com.board36.app.data.Prefs
import com.board36.app.data.UserData
import com.board36.app.engine.UserDictionary
import com.board36.app.engine.WordBlocklist
import com.board36.app.ime.Board36Service
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CacheMarkers.dropStale(dataDir)
        enableEdgeToEdge()
        setContent {
            val dark = isSystemInDarkTheme()
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    App(this)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun App(activity: ComponentActivity) {
    var screen by rememberSaveable { mutableStateOf("main") }
    // gardé ici : revenir d'un sous-écran remontait en haut des réglages
    val scroll = rememberScrollState()
    BackHandler(enabled = screen != "main") { screen = "main" }
    Scaffold(
        topBar = {
            TopAppBar(title = {
                Text(
                    when (screen) {
                        "dict" -> "Dictionnaire personnel"
                        "theme" -> "Thème du clavier"
                        "blocked" -> "Mots bloqués"
                        "licences" -> "Sources et licences"
                        else -> "36Board"
                    },
                    fontWeight = FontWeight.SemiBold
                )
            }, navigationIcon = {
                if (screen != "main") {
                    TextButton(onClick = { screen = "main" }) { Text("Retour") }
                }
            })
        }
    ) { padding ->
        Box(Modifier.padding(padding)) {
            when (screen) {
                "dict" -> PersonalDictionaryScreen(activity)
                "theme" -> ThemeScreen(activity)
                "blocked" -> BlockedWordsScreen(activity)
                "licences" -> LicencesScreen(activity)
                else -> SettingsScreen(activity, scroll) { screen = it }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsScreen(activity: ComponentActivity, scroll: ScrollState, navigate: (String) -> Unit) {
    val prefs = remember { Prefs(activity) }

    var height by remember { mutableStateOf(prefs.heightPercent) }
    var bottomMargin by remember { mutableStateOf(prefs.bottomMargin) }
    var numberRow by remember { mutableStateOf(prefs.numberRow) }
    var preview by remember { mutableStateOf(prefs.keyPreview) }
    var gesture by remember { mutableStateOf(prefs.gestureTyping) }
    var gestureSpace by remember { mutableStateOf(prefs.autoSpaceAfterGesture) }
    var suggestions by remember { mutableStateOf(prefs.suggestions) }
    var autoCorrect by remember { mutableStateOf(prefs.autoCorrect) }
    var autoCap by remember { mutableStateOf(prefs.autoCap) }
    var doubleSpace by remember { mutableStateOf(prefs.doubleSpacePeriod) }
    var learn by remember { mutableStateOf(prefs.learnWords) }
    var spaceCursor by remember { mutableStateOf(prefs.spaceCursor) }
    var vibrate by remember { mutableStateOf(prefs.vibrate) }
    var vibrateMs by remember { mutableStateOf(prefs.vibrateMs) }
    var sound by remember { mutableStateOf(prefs.sound) }

    // relu au retour des paramètres d'Android comme à la fermeture de la liste des claviers
    var state by remember { mutableStateOf(keyboardState(activity)) }
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focused) { state = keyboardState(activity) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Installation", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Spacer(Modifier.height(4.dp))
                Text(
                    when (state) {
                        KeyboardState.IN_USE -> "36Board est votre clavier."
                        KeyboardState.ENABLED -> "Étape 2 : choisissez 36Board comme clavier."
                        KeyboardState.DISABLED -> "Étape 1 : activez 36Board dans la liste des claviers."
                    },
                    fontSize = 14.sp
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        activity.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
                    }) { Text("Activer le clavier") }
                    OutlinedButton(onClick = {
                        val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE)
                                as InputMethodManager
                        imm.showInputMethodPicker()
                    }) { Text("Choisir 36Board") }
                }
            }
        }

        Section("Apparence")
        ElevatedCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Thème du clavier", fontWeight = FontWeight.Medium, fontSize = 15.sp)
                Text(
                    "Couleurs du fond, des touches et des caractères, contraste, et " +
                        "mise en couleur des lettres du mot en cours.",
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Button(onClick = { navigate("theme") }) { Text("Ouvrir l'éditeur de thème") }
            }
        }
        Spacer(Modifier.height(12.dp))
        Text("Hauteur du clavier : ${height} %", fontSize = 14.sp)
        Slider(
            modifier = Modifier.semantics { contentDescription = "Hauteur du clavier, $height %" },
            value = height.toFloat(),
            onValueChange = { height = it.roundToInt() },
            onValueChangeFinished = { prefs.heightPercent = height },
            valueRange = 70f..150f,
            steps = 15
        )
        Text("Marge sous le clavier : ${bottomMargin} dp", fontSize = 14.sp)
        Text(
            "Remonte le clavier au-dessus des touches de navigation du téléphone, quand " +
                "le système ne réserve pas la place lui-même.",
            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            modifier = Modifier.semantics { contentDescription = "Marge sous le clavier, $bottomMargin dp" },
            value = bottomMargin.toFloat(),
            onValueChange = { bottomMargin = it.roundToInt() },
            onValueChangeFinished = { prefs.bottomMargin = bottomMargin },
            valueRange = 0f..64f,
            steps = 15
        )
        SwitchRow("Rangée de chiffres", "Affiche 1 à 0 au-dessus des lettres", numberRow) {
            numberRow = it; prefs.numberRow = it
        }
        SwitchRow("Aperçu des touches", "Agrandit la lettre au moment de l'appui", preview) {
            preview = it; prefs.keyPreview = it
        }

        Section("Saisie")
        SwitchRow("Saisie gestuelle (swipe)", "Écrire un mot en glissant le doigt d'une lettre à l'autre", gesture) {
            gesture = it; prefs.gestureTyping = it
        }
        SwitchRow("Espace automatique après un swipe", "Sépare les mots tracés sans lever le pouce", gestureSpace) {
            gestureSpace = it; prefs.autoSpaceAfterGesture = it
        }
        SwitchRow("Suggestions", "Propositions de mots pendant la frappe", suggestions) {
            suggestions = it; prefs.suggestions = it
        }
        SwitchRow("Correction automatique", "Corrige le mot à l'espace si une faute est détectée", autoCorrect) {
            autoCorrect = it; prefs.autoCorrect = it
        }
        SwitchRow("Majuscule en début de phrase", "", autoCap) { autoCap = it; prefs.autoCap = it }
        SwitchRow("Double espace = point", "Deux espaces insèrent « . »", doubleSpace) {
            doubleSpace = it; prefs.doubleSpacePeriod = it
        }
        SwitchRow("Apprendre mes mots", "Mémorise le vocabulaire et les enchaînements", learn) {
            learn = it; prefs.learnWords = it
        }
        SwitchRow("Curseur sur la barre d'espace", "Glisser sur l'espace déplace le curseur", spaceCursor) {
            spaceCursor = it; prefs.spaceCursor = it
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 8.dp)) {
            OutlinedButton(onClick = { navigate("dict") }) { Text("Dictionnaire personnel") }
            OutlinedButton(onClick = { navigate("blocked") }) { Text("Mots bloqués") }
        }

        Section("Retour tactile et sonore")
        SwitchRow("Vibration", "", vibrate) { vibrate = it; prefs.vibrate = it }
        if (vibrate) {
            Text("Intensité : ${vibrateMs} ms", fontSize = 14.sp)
            Slider(
                modifier = Modifier.semantics { contentDescription = "Intensité de la vibration, $vibrateMs ms" },
                value = vibrateMs.toFloat(),
                onValueChange = { vibrateMs = it.roundToInt() },
                onValueChangeFinished = { prefs.vibrateMs = vibrateMs },
                valueRange = 0f..40f,
                steps = 8
            )
        }
        SwitchRow("Son des touches", "", sound) { sound = it; prefs.sound = it }

        Section("À propos")
        Text(
            "Version ${versionName(activity)}. 36Board — clavier AZERTY français indépendant, avec saisie gestuelle et " +
                "dictionnaire de 150 000 mots embarqué. " +
                "L'application ne demande qu'une permission : la vibration. Pas de réseau, " +
                "pas de micro, pas d'accès aux fichiers — rien de ce que vous tapez ne peut " +
                "quitter le téléphone, et le dictionnaire personnel est exclu des sauvegardes.",
            fontSize = 14.sp
        )
        Spacer(Modifier.height(8.dp))
        Text("Dictionnaire tiré de Lexique 3.83 (Boris New, Christophe Pallier) et de " +
            "FrequencyWords (Hermit Dave), sous licence CC BY-SA 4.0.", fontSize = 14.sp)
        OutlinedButton(onClick = { navigate("licences") }) { Text("Sources et licences") }
        Spacer(Modifier.height(32.dp))
    }
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(20.dp))
    Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp,
        color = MaterialTheme.colorScheme.primary, modifier = Modifier.semantics { heading() })
    Spacer(Modifier.height(4.dp))
}

/** Toute la ligne bascule, et le lecteur d'écran l'annonce avec son titre. */
@Composable
internal fun SwitchRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, fontSize = 15.sp)
            if (subtitle.isNotEmpty()) {
                Text(subtitle, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

/** Question avant d'effacer ce qu'on ne peut pas retrouver. */
@Composable
private fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } }
    )
}

/** Champ « ajouter un mot » : dit pourquoi un mot est refusé au lieu de l'avaler. */
@Composable
private fun AddWordRow(label: String, button: String, done: String, maxLength: Int, add: (String) -> Boolean) {
    var word by rememberSaveable { mutableStateOf("") }
    var refused by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    fun submit() {
        if (word.isBlank()) return
        refused = !add(word.trim())
        // la liste est souvent cachée par le clavier : on dit ce qui vient d'être fait
        message = if (refused) "Mot refusé : déjà présent, ou plus de $maxLength lettres." else "« ${word.trim()} » $done."
        if (!refused) word = ""
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = word,
            onValueChange = { if (it != word) message = ""; word = it; refused = false },
            label = { Text(label) },
            singleLine = true,
            isError = refused,
            supportingText = { Text(message, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done,
                platformImeOptions = PlatformImeOptions(Board36Service.AS_TYPED)),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            modifier = Modifier.weight(1f)
        )
        Spacer(Modifier.width(8.dp))
        Button(onClick = { submit() }) { Text(button) }
    }
}

/** Textes de licence : leurs auteurs demandent qu'ils accompagnent l'application. */
@Composable
private fun LicencesScreen(activity: ComponentActivity) {
    val paragraphs = remember {
        activity.assets.open("licences.txt").bufferedReader().use { it.readText() }
            .replace("\r\n", "\n").trim().split(Regex("\n{2,}"))
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(paragraphs) { p ->
            if (p.startsWith("■ ")) Section(p.removePrefix("■ ")) else Text(p, fontSize = 13.sp)
        }
    }
}

@Composable
private fun PersonalDictionaryScreen(activity: ComponentActivity) {
    // la même instance que le clavier : une suppression ici n'est plus réécrite par lui
    val dict = remember { UserData.dictionary(activity) }
    var items by remember { mutableStateOf(dict.entries()) }
    var sequences by remember { mutableIntStateOf(dict.sequenceCount()) }
    var asking by remember { mutableStateOf("") }
    fun refresh() { dict.save(); items = dict.entries(); sequences = dict.sequenceCount() }

    if (asking == "words") ConfirmDialog("Tout effacer ?",
        "${items.size} mots et $sequences enchaînements seront effacés. On ne peut pas les retrouver.",
        "Tout effacer", { dict.clear(); refresh() }, { asking = "" })
    if (asking == "sequences") ConfirmDialog("Oublier les enchaînements ?",
        "Le clavier ne proposera plus la suite de vos phrases avant de l'avoir réapprise. Vos mots restent.",
        "Oublier", { dict.clearSequences(); refresh() }, { asking = "" })

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        AddWordRow("Ajouter un mot", "Ajouter", "ajouté", UserDictionary.MAX_LENGTH) { w -> dict.addWord(w).also { refresh() } }
        Spacer(Modifier.height(12.dp))
        Text(
            if (items.isEmpty()) "Aucun mot appris pour le moment. 36Board ajoute ici les mots que vous " +
                "utilisez et qui ne figurent pas dans le dictionnaire français."
            else "Un mot vu une seule fois (×1) n'est pas encore proposé : ce peut être une faute.",
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.weight(1f)) {
            items(items.size) { i ->
                val (w, c) = items[i]
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(w, Modifier.weight(1f), fontSize = 15.sp)
                    Text("×$c", fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(
                        onClick = { dict.removeWord(w); refresh() },
                        modifier = Modifier.semantics { contentDescription = "Supprimer $w" }
                    ) { Text("Supprimer") }
                }
                HorizontalDivider()
            }
        }
        if (sequences > 0) {
            Text("Enchaînements de mots retenus : $sequences", fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = { asking = "sequences" }) { Text("Oublier les enchaînements") }
        }
        if (items.isNotEmpty()) {
            OutlinedButton(onClick = { asking = "words" }) { Text("Tout effacer") }
        }
    }
}

/**
 * Mots que le clavier ne proposera plus. On peut les ajouter ici, ou directement
 * depuis la bande de propositions par un appui long sur le mot fautif.
 */
@Composable
private fun BlockedWordsScreen(activity: ComponentActivity) {
    val list = remember {
        UserData.blocklist(activity)
    }
    var items by remember { mutableStateOf(list.all()) }
    var asking by remember { mutableStateOf(false) }
    if (asking) ConfirmDialog("Tout rétablir ?", "${items.size} mots pourront de nouveau être proposés.",
        "Tout rétablir", { list.clear(); list.save(); items = list.all() }, { asking = false })

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text(
            "Un appui long sur une proposition du clavier ajoute le mot ici. " +
                "Utile quand un tracé donne toujours le même mot indésirable.",
            fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        AddWordRow("Bloquer un mot", "Bloquer", "bloqué", WordBlocklist.MAX_LENGTH) { w ->
            list.add(w).also { list.save(); items = list.all() }
        }
        Spacer(Modifier.height(12.dp))
        if (items.isEmpty()) {
            Text("Aucun mot bloqué pour le moment.", fontSize = 14.sp)
        }
        LazyColumn(Modifier.weight(1f)) {
            items(items.size) { i ->
                val w = items[i]
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(w, Modifier.weight(1f), fontSize = 15.sp)
                    TextButton(
                        onClick = { list.remove(w); list.save(); items = list.all() },
                        modifier = Modifier.semantics { contentDescription = "Rétablir $w" }
                    ) { Text("Rétablir") }
                }
                HorizontalDivider()
            }
        }
        if (items.isNotEmpty()) {
            OutlinedButton(onClick = { asking = true }) { Text("Tout rétablir") }
        }
    }
}

private enum class KeyboardState { DISABLED, ENABLED, IN_USE }

private fun keyboardState(context: Context): KeyboardState {
    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
    if (imm.enabledInputMethodList.none { it.packageName == context.packageName }) return KeyboardState.DISABLED
    // à partir d'Android 14, une application n'est plus censée lire ce réglage elle-même
    val chosen = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) imm.currentInputMethodInfo?.packageName
    else Settings.Secure.getString(context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')
    return if (chosen == context.packageName) KeyboardState.IN_USE else KeyboardState.ENABLED
}

private fun versionName(context: Context): String =
    context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
