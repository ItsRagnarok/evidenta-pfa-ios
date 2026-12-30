package ro.evidentapfa.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ro.evidentapfa.core.*
import java.time.Instant
import java.time.ZoneOffset

val Cobalt = Color(0xFF2337E0)
val Portocaliu = Color(0xFFFF9447)
val Pal = Color(0xFFDFE4FF)
val Cerneala = Color(0xFF11132B)

private val luminos = lightColorScheme(primary = Cobalt, onPrimary = Color.White, primaryContainer = Pal, onPrimaryContainer = Cerneala, secondary = Cobalt, secondaryContainer = Pal, onSecondaryContainer = Cerneala, tertiary = Color(0xFF9A4A00),
    background = Color(0xFFFBFBFF), surface = Color(0xFFFBFBFF), onSurface = Cerneala, onSurfaceVariant = Color(0xFF50536B), surfaceContainer = Color(0xFFF1F2FA), surfaceContainerLow = Color(0xFFF1F2FA), surfaceContainerHigh = Color(0xFFEAECF7), surfaceContainerHighest = Color(0xFFE4E6F2))
private val intunecat = darkColorScheme(primary = Color(0xFFB9C3FF), onPrimary = Color(0xFF00137A), primaryContainer = Color(0xFF2B3ACB), onPrimaryContainer = Color.White, secondary = Color(0xFFB9C3FF), secondaryContainer = Color(0xFF353B63), onSecondaryContainer = Color.White, tertiary = Color(0xFFFFB787),
    background = Color(0xFF111318), surface = Color(0xFF111318), onSurface = Color(0xFFE5E6F2), onSurfaceVariant = Color(0xFFB4B7CC), surfaceContainer = Color(0xFF1D2028), surfaceContainerLow = Color(0xFF1D2028), surfaceContainerHigh = Color(0xFF272A34), surfaceContainerHighest = Color(0xFF31343F))

@Composable fun Tema(inchis: Boolean = isSystemInDarkTheme(), continut: @Composable () -> Unit) = MaterialTheme(if (inchis) intunecat else luminos, content = continut)

/** Cifre de aceeași lățime, ca sumele să stea aliniate. */
@Composable fun stilSuma(gros: Boolean = false) = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum", fontWeight = if (gros) FontWeight.Bold else FontWeight.SemiBold)

/** Sumă mare cu banii scriși mai mic: nimic nu se rotunjește pe ecran. */
@Composable fun SumaMare(b: Bani, marime: Int, culoare: Color = LocalContentColor.current) {
    val (l, z) = b.text.split(',')
    val m = if (l.length > 7) marime * 7 / l.length else marime   // sumele lungi încap pe un rând
    Row(Modifier.clearAndSetSemantics { contentDescription = "${b.text} lei" }) {
        Text(l, Modifier.alignByBaseline(), culoare, fontSize = m.sp, lineHeight = (m * 1.1).sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-m * .03).sp, maxLines = 1, softWrap = false)
        Text(",$z", Modifier.alignByBaseline(), culoare, fontSize = maxOf(17, m * 45 / 100).sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
        Text(" lei", Modifier.alignByBaseline(), culoare, fontSize = maxOf(17, m * 36 / 100).sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
    }
}

/** Ecran cu bară sus, buton de înapoi și lista de grupuri. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Ecran(titlu: String, inapoi: (() -> Unit)? = null, inchide: Boolean = false, actiuni: @Composable RowScope.() -> Unit = {}, locJos: Dp = 32.dp, continut: LazyListScope.() -> Unit) {
    val derulare = TopAppBarDefaults.pinnedScrollBehavior()
    Scaffold(topBar = {
        TopAppBar({ Text(titlu, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = if (inapoi == null) FontWeight.Bold else null) }, scrollBehavior = derulare, actions = actiuni, navigationIcon = {
            if (inapoi != null) IconButton(inapoi) { if (inchide) Icon(Icons.Outlined.Close, "Renunță") else Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Înapoi") }
        })
    }) { p ->
        LazyColumn(Modifier.fillMaxSize().padding(p).consumeWindowInsets(p).imePadding(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, locJos), verticalArrangement = Arrangement.spacedBy(20.dp), content = continut)
    }
}

/** Un grup de rânduri, ca în Setările Androidului: titlu, card, explicație. */
@Composable fun Grup(titlu: String? = null, subsol: String? = null, continut: (@Composable ColumnScope.() -> Unit)? = null) = Column {
    if (titlu != null) Text(titlu, Modifier.padding(start = 16.dp, bottom = 8.dp).semantics { heading() }, MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
    if (continut != null) Surface(Modifier.fillMaxWidth(), RoundedCornerShape(22.dp), MaterialTheme.colorScheme.surfaceContainer) { Column(Modifier.padding(vertical = 6.dp), content = continut) }
    if (!subsol.isNullOrEmpty()) Text(subsol, Modifier.padding(16.dp, 8.dp, 16.dp, 0.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}
fun LazyListScope.grup(titlu: String? = null, subsol: String? = null, continut: (@Composable ColumnScope.() -> Unit)? = null) = item { Grup(titlu, subsol, continut) }

private val spatiu = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(16.dp, 8.dp)
@Composable private fun Detaliu(t: String) = Text(t, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)

@Composable fun RandSuma(titlu: String, suma: String, detaliu: String? = null, tare: Boolean = false, simbol: ImageVector? = null, apasa: (() -> Unit)? = null) =
    Row((if (apasa != null) Modifier.clickable(onClick = apasa) else Modifier).then(spatiu).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(titlu, fontWeight = if (tare) FontWeight.Bold else null); detaliu?.let { Detaliu(it) } }
        Text(suma, style = stilSuma(tare))
        if (simbol != null) Icon(simbol, null, Modifier.size(20.dp), MaterialTheme.colorScheme.primary)
    }

@Composable fun RandText(text: String, simbol: ImageVector? = null, detaliu: String? = null, rosu: Boolean = false, activ: Boolean = true, sageata: Boolean = false, apasa: (() -> Unit)? = null) =
    Row((if (apasa != null) Modifier.clickable(activ, role = Role.Button, onClick = apasa) else Modifier).then(spatiu).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        val c = if (!activ) MaterialTheme.colorScheme.onSurface.copy(alpha = .38f) else if (rosu) MaterialTheme.colorScheme.error else null
        if (simbol != null) Icon(simbol, null, tint = c ?: MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f)) { Text(text, color = c ?: Color.Unspecified); detaliu?.let { Detaliu(it) } }
        if (sageata) Icon(Icons.Outlined.ChevronRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }

@Composable fun Comutator(text: String, pornit: Boolean, schimba: (Boolean) -> Unit) =
    Row(Modifier.toggleable(pornit, role = Role.Switch, onValueChange = schimba).then(spatiu), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Text(text, Modifier.weight(1f)); Switch(pornit, null) }

@Composable fun Pas(text: String, v: Int, interval: IntRange, pas: Int = 1, schimba: (Int) -> Unit) = Row(spatiu, verticalAlignment = Alignment.CenterVertically) {
    Text(text, Modifier.weight(1f))
    IconButton({ schimba((v - pas).coerceIn(interval)) }, enabled = v > interval.first) { Icon(Icons.Outlined.Remove, "Mai puțin") }
    IconButton({ schimba((v + pas).coerceIn(interval)) }, enabled = v < interval.last) { Icon(Icons.Outlined.Add, "Mai mult") }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun <T> Alegere(titlu: String, ales: T, optiuni: List<Pair<T, String>>, schimba: (T) -> Unit) {
    var deschis by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(deschis, { deschis = it }, Modifier.padding(16.dp, 6.dp)) {
        OutlinedTextField(optiuni.firstOrNull { it.first == ales }?.second.orEmpty(), {}, Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable), readOnly = true, singleLine = true, label = { Text(titlu) }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(deschis) })
        ExposedDropdownMenu(deschis, { deschis = false }) { for ((v, t) in optiuni) DropdownMenuItem({ Text(t) }, { schimba(v); deschis = false }, contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun <T> Segmente(ales: T, optiuni: List<Pair<T, String>>, schimba: (T) -> Unit) = SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
    optiuni.forEachIndexed { i, (v, t) -> SegmentedButton(v == ales, { schimba(v) }, SegmentedButtonDefaults.itemShape(i, optiuni.size)) { Text(t) } }
}

@Composable fun CampText(titlu: String, text: String, tastatura: KeyboardOptions = KeyboardOptions.Default, ascuns: Boolean = false, schimba: (String) -> Unit) =
    OutlinedTextField(text, schimba, Modifier.fillMaxWidth().padding(16.dp, 6.dp), singleLine = true, label = { Text(titlu) }, keyboardOptions = tastatura,
        visualTransformation = if (ascuns) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None)

/** O sumă completată: la atingere se selectează toată, ca să scrii direct peste ea. */
@Composable fun CampBani(titlu: String, text: String, schimba: (String) -> Unit) {
    var v by remember { mutableStateOf(TextFieldValue(text)) }
    if (v.text != text) v = TextFieldValue(text, TextRange(text.length))
    var abiaAtins by remember { mutableStateOf(false) }
    OutlinedTextField(v, { n ->
        if (abiaAtins && n.text == v.text) { abiaAtins = false; v = n.copy(selection = TextRange(0, n.text.length)) }
        else { abiaAtins = false; val t = n.text.filter { it.isDigit() || it in ",." }; v = if (t == n.text) n else v; schimba(v.text) }
    }, Modifier.padding(16.dp, 6.dp).fillMaxWidth().onFocusChanged { if (it.isFocused) { abiaAtins = v.text.isNotEmpty(); v = v.copy(selection = TextRange(0, v.text.length)) } else abiaAtins = false },
        singleLine = true, label = { Text(titlu) }, placeholder = { Text("0,00") }, textStyle = stilSuma(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), isError = text.isNotEmpty() && Bani.citeste(text) == null)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun CampData(titlu: String, z: Zi, pana: Zi? = null, schimba: (Zi) -> Unit) {
    var deschis by remember { mutableStateOf(false) }
    RandText(titlu, Icons.Outlined.CalendarToday, z.text) { deschis = true }
    if (!deschis) return
    fun ms(x: Zi) = x.local.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val s = rememberDatePickerState(ms(z), selectableDates = object : SelectableDates {
        override fun isSelectableDate(utcTimeMillis: Long) = pana == null || utcTimeMillis <= ms(pana)
        override fun isSelectableYear(year: Int) = year >= 2000 && (pana == null || year <= pana.an)
    })
    DatePickerDialog({ deschis = false }, { TextButton({ s.selectedDateMillis?.let { schimba(Zi.din(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())) }; deschis = false }) { Text("Alege") } }, dismissButton = { TextButton({ deschis = false }) { Text("Renunță") } }) { DatePicker(s) }
}

@Composable fun Nota(text: String) = Row(Modifier.padding(horizontal = 16.dp), Arrangement.spacedBy(10.dp)) { Icon(Icons.Outlined.Info, null, Modifier.size(18.dp), MaterialTheme.colorScheme.onSurfaceVariant); Detaliu(text) }
@Composable fun Pasi(pasi: List<String>) = pasi.forEachIndexed { i, p ->
    Row(Modifier.padding(16.dp, 8.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(14.dp)) { Text("${i + 1}", Modifier.widthIn(min = 18.dp), MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold); Text(p) }
}
@Composable fun Gol(simbol: ImageVector, titlu: String, text: String) = Column(Modifier.fillMaxWidth().padding(24.dp, 40.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
    Icon(simbol, null, Modifier.size(44.dp), MaterialTheme.colorScheme.onSurfaceVariant); Text(titlu, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
}
@Composable fun ButonMare(text: String, activ: Boolean = true, lucreaza: Boolean = false, apasa: () -> Unit) = Button(apasa, Modifier.fillMaxWidth().heightIn(min = 52.dp), activ && !lucreaza, RoundedCornerShape(16.dp)) {
    if (lucreaza) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.5.dp) else Text(text, style = MaterialTheme.typography.titleMedium)
}
@Composable fun Confirma(titlu: String, text: String, buton: String, periculos: Boolean = true, renunta: () -> Unit, da: () -> Unit) = AlertDialog(renunta, { TextButton({ renunta(); da() }) { Text(buton, color = if (periculos) MaterialTheme.colorScheme.error else Color.Unspecified) } }, dismissButton = { TextButton(renunta) { Text("Renunță") } }, title = { Text(titlu) }, text = { Text(text) })

/** Locul unde ajung erorile unui ecran, ca să nu se piardă pe tăcute. */
class Erori {
    var text by mutableStateOf<String?>(null)
    inline fun incearca(f: () -> Unit): Boolean = try { f(); true } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { text = e.mesaj; false }
}
@Composable fun rememberErori(): Erori {
    val e = remember { Erori() }
    e.text?.let { t -> AlertDialog({ e.text = null }, { TextButton({ e.text = null }) { Text("OK") } }, title = { Text("Nu a mers") }, text = { Text(t) }) }
    return e
}
@Composable fun Eticheta(text: String, fond: Color = Portocaliu) = Text(text, Modifier.padding(top = 4.dp).clip(RoundedCornerShape(7.dp)).background(fond).padding(8.dp, 3.dp), Cerneala, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
@Composable fun Patrat(fond: Color, marime: Dp, continut: @Composable BoxScope.() -> Unit) = Box(Modifier.size(marime).clip(RoundedCornerShape(16.dp)).background(fond), Alignment.Center) { CompositionLocalProvider(LocalContentColor provides Cerneala) { continut() } }

/** Pe ecranele cu albastru sus, ceasul și bateria se scriu cu alb. */
@Composable fun BaraDeSusAlba() {
    val v = androidx.compose.ui.platform.LocalView.current
    val inchis = isSystemInDarkTheme()
    DisposableEffect(v) {
        val b = v.context.activitate()?.window?.let { androidx.core.view.WindowCompat.getInsetsController(it, v) }
        b?.isAppearanceLightStatusBars = false
        onDispose { b?.isAppearanceLightStatusBars = !inchis }
    }
}
tailrec fun android.content.Context.activitate(): android.app.Activity? = when (this) { is android.app.Activity -> this; is android.content.ContextWrapper -> baseContext.activitate(); else -> null }
