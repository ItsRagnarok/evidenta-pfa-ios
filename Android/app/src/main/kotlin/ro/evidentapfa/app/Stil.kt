package ro.evidentapfa.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import ro.evidentapfa.core.*
import java.time.Instant
import java.time.ZoneOffset

val Cobalt = Color(0xFF2337E0)
val Portocaliu = Color(0xFFFF9447)
val Pal = Color(0xFFDFE4FF)
val Cerneala = Color(0xFF11132B)
/** Textul stins de pe fondul de cerneală. */
val PeCerneala = Color(0xFFC9CDF0)

/** Culorile aplicației, aceleași pe telefon și în browser. */
class Culori(val fond: Color, val card: Color, val card2: Color, val linie: Color, val text: Color, val stins: Color, val prim: Color, val pal: Color, val rosu: Color, val verde: Color, val verdeF: Color, val atent: Color, val atentF: Color, val serie2: Color, val grafic: Color, /** Bucata aleasă dintr-un comutator cu mai multe file. */ val sel: Color, val oprit: Color)
private val LUMINOS = Culori(Color(0xFFF3F4FA), Color.White, Color(0xFFECEEF7), Color(0xFFE0E3EF), Cerneala, Color(0xFF5B5E77), Cobalt, Pal, Color(0xFFC40D1E), Color(0xFF0B6B3A), Color(0xFFDCF3E5), Color(0xFF8A4200), Color(0xFFFFE6D3), Color(0xFF9AA6F7), Cobalt, Color.White, Color(0xFF8084A0))
private val INTUNECAT = Culori(Color(0xFF15172B), Color(0xFF1F2240), Color(0xFF2B2F52), Color(0xFF343860), Color(0xFFF4F5FF), Color(0xFFB1B5D6), Color(0xFFAAB4FF), Color(0xFF2F3670), Color(0xFFFF8F8F), Color(0xFF7BE3A6), Color(0xFF173D2C), Color(0xFFFFC08F), Color(0xFF4A2C17), Color(0xFF66719F), Color(0xFF8F9CFF), Color(0xFF4A5086), Color(0xFF8084A0))
val LocalCulori = staticCompositionLocalOf { LUMINOS }
val cul: Culori @Composable @ReadOnlyComposable get() = LocalCulori.current

// Ferestrele, calendarul și meniurile sistemului iau aceleași culori.
private fun schema(c: Culori, inchis: Boolean) = (if (inchis) darkColorScheme() else lightColorScheme()).copy(primary = c.prim, onPrimary = if (inchis) Cerneala else Color.White, primaryContainer = c.pal, onPrimaryContainer = c.text, secondary = c.prim, secondaryContainer = c.pal, onSecondaryContainer = c.text, tertiary = c.atent,
    background = c.fond, onBackground = c.text, surface = c.fond, onSurface = c.text, onSurfaceVariant = c.stins, surfaceVariant = c.card2, outline = c.stins, outlineVariant = c.linie, error = c.rosu, surfaceTint = Color.Transparent, surfaceContainerLowest = c.card, surfaceContainer = c.card, surfaceContainerLow = c.card, surfaceContainerHigh = c.card, surfaceContainerHighest = c.card2)
private fun TextStyle.a(m: Int, r: Int) = copy(fontSize = m.sp, lineHeight = r.sp, letterSpacing = 0.sp)
private val literele = Typography().let { t -> t.copy(bodyLarge = t.bodyLarge.a(16, 22), bodyMedium = t.bodyMedium.a(14, 19), bodySmall = t.bodySmall.a(13, 18), labelLarge = t.labelLarge.a(15, 20), titleMedium = t.titleMedium.a(17, 23), headlineSmall = t.headlineSmall.a(22, 27).copy(fontWeight = FontWeight.ExtraBold)) }

/** Tema aleasă pe telefonul acesta: "" urmează telefonul. */
object Aspect {
    var tema by mutableStateOf(""); private set
    private fun p(c: android.content.Context) = c.getSharedPreferences("aspect", android.content.Context.MODE_PRIVATE)
    fun citeste(c: android.content.Context) { tema = p(c).getString("tema", "").orEmpty() }
    fun alege(c: android.content.Context, t: String) { tema = t; p(c).edit().putString("tema", t).apply() }
}
@Composable fun eIntunecat() = when (Aspect.tema) { "intunecata" -> true; "luminoasa" -> false; else -> isSystemInDarkTheme() }
@Composable fun Tema(inchis: Boolean = eIntunecat(), continut: @Composable () -> Unit) { val c = if (inchis) INTUNECAT else LUMINOS
    MaterialTheme(remember(inchis) { schema(c, inchis) }, typography = literele) { CompositionLocalProvider(LocalCulori provides c, LocalContentColor provides c.text, content = continut) } }

/** Un text cu mărimea și grosimea din desen. strans: cât se apropie literele, în em. */
@Composable fun T(text: String, m: Modifier = Modifier, marime: Number = 16, gros: Int = 400, c: Color = Color.Unspecified, rand: Number = 1.4, strans: Number = 0, aliniat: TextAlign? = null, randuri: Int = Int.MAX_VALUE, taiat: Boolean = false, cifre: Boolean = false) =
    Text(text, m, c, fontSize = marime.toFloat().sp, lineHeight = (marime.toFloat() * rand.toFloat()).sp, fontWeight = FontWeight(gros), letterSpacing = strans.toFloat().em, textAlign = aliniat, maxLines = randuri, overflow = if (randuri < 99) TextOverflow.Ellipsis else TextOverflow.Clip, textDecoration = if (taiat) TextDecoration.LineThrough else null, style = if (cifre) LocalTextStyle.current.copy(fontFeatureSettings = "tnum") else LocalTextStyle.current)

/** Sumă mare cu banii scriși mai mic: nimic nu se rotunjește pe ecran. Dacă nu încape, se micșorează toată. */
@Composable fun SumaMare(b: Bani, marime: Int, culoare: Color = LocalContentColor.current, m: Modifier = Modifier, lei: Boolean = true, semn: String = "") {
    val (l, z) = b.abs.text.split(','); val s = if (b < Bani.zero) "−" else semn
    NumarMare(s + l, ",$z" + if (lei) " lei" else "", marime, culoare, m, (if (b < Bani.zero) "-" else semn) + b.abs.text + " lei")
}
@Composable fun NumarMare(mare: String, mic: String, marime: Int, culoare: Color = LocalContentColor.current, m: Modifier = Modifier, spus: String = mare + mic) {
    val masor = rememberTextMeasurer(); val stil = LocalTextStyle.current; val asezat = remember { mutableStateOf<TextLayoutResult?>(null) }
    val p = remember(mare, mic, marime, stil, masor) { MasoaraNumar(masor, stil, mare, mic, marime, asezat) }
    Layout({}, m.clearAndSetSemantics { contentDescription = spus }.drawBehind { asezat.value?.let { drawText(it, culoare) } }, p)
}
private class MasoaraNumar(val masor: TextMeasurer, val stil: TextStyle, val mare: String, val mic: String, val marime: Int, val asezat: MutableState<TextLayoutResult?>) : MeasurePolicy {
    private fun asaza(d: androidx.compose.ui.unit.Density, k: Float) = masor.measure(buildAnnotatedString { append(mare); withStyle(SpanStyle(fontSize = (maxOf(marime * .46f, 12f) * k).sp, letterSpacing = 0.em, fontWeight = FontWeight(750))) { append(mic) } },
        stil.copy(fontSize = (marime * k).sp, lineHeight = (marime * k * 1.12f).sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-.035f).em, fontFeatureSettings = "tnum"), maxLines = 1, softWrap = false, density = d)
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        var r = asaza(this, 1f); if (r.size.width > constraints.maxWidth) r = asaza(this, constraints.maxWidth.toFloat() / r.size.width * .985f)
        asezat.value = r; val b = r.firstBaseline.toInt()
        return layout(r.size.width.coerceIn(constraints.minWidth, constraints.maxWidth), r.size.height, mapOf(androidx.compose.ui.layout.FirstBaseline to b, androidx.compose.ui.layout.LastBaseline to b)) { }
    }
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = 0
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = asaza(this, 1f).size.width
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = asaza(this, 1f).size.height
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = asaza(this, 1f).size.height
}

// ---- ecranul

/** Butonul pătrat din antet. */
@Composable fun IB(simbol: ImageVector, nume: String, activ: Boolean = true, fond: Color = cul.card, c: Color = cul.text, contur: Boolean = true, apasa: () -> Unit) = Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(fond).then(if (contur) Modifier.border(1.dp, cul.linie, RoundedCornerShape(14.dp)) else Modifier).clickable(activ, role = Role.Button, onClick = apasa).semantics { contentDescription = nume }, Alignment.Center) { Icon(simbol, null, Modifier.size(22.dp), if (activ) c else c.copy(alpha = .4f)) }
private val sus: WindowInsets @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
/** Spațiul de sub gesturile telefonului, când nu e deja luat de bara de jos. */
@Composable fun LocJos() = Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)))
/** Bara lipită de marginea de jos, cu acțiunea principală. */
@Composable fun Jos(m: Modifier = Modifier, continut: @Composable RowScope.() -> Unit) = Column(m.fillMaxWidth().background(cul.card)) { HorizontalDivider(color = cul.linie); Row(Modifier.fillMaxWidth().padding(16.dp, 12.dp, 16.dp, 14.dp).windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom)), Arrangement.spacedBy(10.dp), Alignment.CenterVertically, continut) }

/** Un ecran: antet, conținut care curge și, dacă e nevoie, bara cu butonul principal. Fără [inapoi] e unul din cele patru de bază, cu titlu mare. */
@Composable fun Ecran(titlu: String, inapoi: (() -> Unit)? = null, sub: String? = null, act: @Composable RowScope.() -> Unit = {}, jos: (@Composable RowScope.() -> Unit)? = null, bara: (@Composable () -> Unit)? = null, sus: (@Composable () -> Unit)? = null, intre: Dp = 14.dp, lista: LazyListState = rememberLazyListState(), continut: LazyListScope.() -> Unit) = Column(Modifier.fillMaxSize().background(cul.fond).windowInsetsPadding(ro.evidentapfa.app.sus).imePadding()) {
    if (inapoi == null) Row(Modifier.fillMaxWidth().padding(20.dp, 8.dp, 16.dp, 14.dp).heightIn(min = 44.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { T(titlu, Modifier.semantics { heading() }, 31, 850, rand = 1.08, strans = -.04, randuri = 1); if (sub != null) T(sub, Modifier.padding(top = 3.dp), 14.5, c = cul.stins) }; act()
    } else Row(Modifier.fillMaxWidth().padding(16.dp, 8.dp, 16.dp, 14.dp).heightIn(min = 44.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        IB(Icons.AutoMirrored.Outlined.ArrowBack, "Înapoi", apasa = inapoi)
        Column(Modifier.weight(1f)) { if (titlu.isNotEmpty()) T(titlu, Modifier.semantics { heading() }, 20, 800, rand = 1.15, strans = -.025, randuri = 2); if (sub != null) T(sub, marime = 13.5, c = cul.stins, randuri = 2) }; act()
    }
    sus?.invoke()
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), lista, PaddingValues(16.dp, 0.dp, 16.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(intre)) { continut(); if (jos == null && bara == null) item { LocJos() } }
    if (jos != null) Jos(continut = jos) else bara?.invoke()
}

// ---- bucățile din care se fac ecranele

/** Rânduri unul sub altul, despărțite de o linie subțire. */
@Composable fun Randuri(liniaDeSus: Boolean, continut: @Composable () -> Unit) {
    val linie = cul.linie; val y = remember { mutableListOf<Int>() }   // se scrie la așezare și se citește la desenare, fără să ceară altă așezare
    Layout(continut, Modifier.fillMaxWidth().drawWithContent { drawContent(); for (v in y) drawLine(linie, Offset(0f, v.toFloat()), Offset(size.width, v.toFloat()), 1.dp.toPx()) }) { m, c ->
        val p = m.map { it.measure(c.copy(minHeight = 0)) }; var sus = 0; y.clear()
        for (x in p) { if (x.height > 0 && (sus > 0 || liniaDeSus)) y += sus; sus += x.height }
        layout(c.maxWidth, sus) { var loc = 0; for (x in p) { x.place(0, loc); loc += x.height } }
    }
}
/** Un card cu titlu și rânduri. [linie]: titlul e despărțit de primul rând. */
@Composable fun Cart(titlu: String? = null, m: Modifier = Modifier, act: (@Composable RowScope.() -> Unit)? = null, linie: Boolean = true, continut: @Composable () -> Unit) = Column(m.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cul.card).border(1.dp, cul.linie, RoundedCornerShape(20.dp))) {
    if (titlu != null) Row(Modifier.fillMaxWidth().padding(18.dp, 14.dp, 18.dp, if (linie) 12.dp else 8.dp).heightIn(min = 24.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { T(titlu, Modifier.weight(1f).semantics { heading() }, 17, 750, strans = -.015); act?.invoke(this) }
    Randuri(titlu != null && linie, continut)
}
fun LazyListScope.cart(titlu: String? = null, act: (@Composable RowScope.() -> Unit)? = null, linie: Boolean = true, cheie: Any? = null, continut: @Composable () -> Unit) = item(cheie) { Cart(titlu, act = act, linie = linie, continut = continut) }
/** Câmpurile unui formular, în card. */
@Composable fun Campuri(sus: Dp = 16.dp, jos: Dp = 16.dp, continut: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxWidth().padding(18.dp, sus, 18.dp, jos), Arrangement.spacedBy(13.dp), content = continut)
/** Două câmpuri alături. La text mărit se așază unul sub altul, ca să nu se taie. [prag]: de la ce mărime a literei. */
@Composable fun Doua(a: @Composable (Modifier) -> Unit, prag: Float = 1.45f, b: @Composable (Modifier) -> Unit) = if (literaMare(prag)) { a(Modifier.fillMaxWidth()); b(Modifier.fillMaxWidth()) } else Row(horizontalArrangement = Arrangement.spacedBy(13.dp), verticalAlignment = Alignment.Bottom) { a(Modifier.weight(1f)); b(Modifier.weight(1f)) }
@Composable fun literaMare(prag: Float = 1.45f) = androidx.compose.ui.platform.LocalDensity.current.fontScale > prag

/** v bine, a atenție, o urgent, b ales, n neutru. */
@Composable fun Et(text: String, fel: Char = 'n', m: Modifier = Modifier) { val (f, c) = when (fel) { 'b' -> cul.pal to cul.text; 'v' -> cul.verdeF to cul.verde; 'a' -> cul.atentF to cul.atent; 'o' -> Portocaliu to Cerneala; else -> cul.card2 to cul.text }
    T(text, m.clip(RoundedCornerShape(8.dp)).background(f).padding(9.dp, 3.dp), 12.5, 700, c) }
/** Pătratul cu simbol din stânga unui rând. fel: 0 obișnuit, 1 urgent, 2 stins. */
@Composable fun Patrat(simbol: ImageVector, fel: Int = 0, s: Dp = 44.dp, fond: Color = when (fel) { 1 -> Portocaliu; 2 -> cul.card2; else -> cul.pal }, c: Color = when (fel) { 1 -> Cerneala; 2 -> cul.stins; else -> cul.text }) = Box(Modifier.size(s).clip(RoundedCornerShape(s * .3f)).background(fond), Alignment.Center) { Icon(simbol, null, Modifier.size(s * .52f), c) }
/** Ziua unui termen, în pătrat. */
@Composable fun PatratZi(z: Zi, urgent: Boolean, s: Dp = 46.dp) = Column(Modifier.size(s).clip(RoundedCornerShape(s * .3f)).background(if (urgent) Portocaliu else cul.pal), Arrangement.Center, Alignment.CenterHorizontally) { val c = if (urgent) Cerneala else cul.text
    val f = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f); T("${z.zi}", marime = (if (s > 48.dp) 20 else 18) / f, gros = 850, c = c, rand = 1.05); T(z.lunaScurta, marime = 11.5 / f, gros = 700, c = c, rand = 1.05) }
@Composable fun Litera(nume: String, s: Dp, fond: Color = Portocaliu, c: Color = Cerneala) = Box(Modifier.size(s).clip(CircleShape).background(fond), Alignment.Center) { T((nume.trim().firstOrNull { it.isLetterOrDigit() } ?: '?').uppercase(), marime = (s.value * .41f) / androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f), gros = 850, c = c, rand = 1) }

/** Rândul obișnuit: simbol, nume, detaliu, apoi suma sau săgeata. */
@Composable fun Rand(titlu: String, sub: String? = null, suma: String? = null, m: Modifier = Modifier, ico: (@Composable () -> Unit)? = null, dr: (@Composable () -> Unit)? = null, sub2: (@Composable () -> Unit)? = null, sageata: Boolean = false, rosu: Boolean = false, plus: Boolean = false, sters: Boolean = false, taiat: Boolean = false, activ: Boolean = true, eticheta: String? = null, apasa: (() -> Unit)? = null) =
    Row(m.fillMaxWidth().then(if (apasa != null) Modifier.clickable(activ, eticheta, Role.Button, onClick = apasa) else Modifier).heightIn(min = 60.dp).padding(18.dp, 11.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
        ico?.invoke()
        Column(Modifier.weight(1f)) { T(titlu, gros = 650, rand = 1.3, c = if (!activ) cul.stins else if (rosu) cul.rosu else Color.Unspecified, taiat = taiat); if (!sub.isNullOrEmpty()) T(sub, marime = 14, c = cul.stins, rand = 1.35); if (sub2 != null) Box(Modifier.padding(top = 5.dp)) { sub2() } }
        if (suma != null) Val(suma, plus, sters)
        dr?.invoke()
        if (sageata) Icon(Icons.Outlined.ChevronRight, null, Modifier.size(20.dp), cul.stins)
    }
@Composable fun Val(v: String, plus: Boolean = false, sters: Boolean = false, m: Modifier = Modifier) = T(v, m, gros = 750, c = if (plus) cul.prim else if (sters) cul.stins else Color.Unspecified, randuri = 1, cifre = true)
/** Mai multe etichete pe același rând; trec pe următorul când nu încap. */
@Composable fun Etichete(continut: @Composable () -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) { continut() }
/** Nume și valoare, ca într-o fișă. */
/** [valoareStinsa]: valoarea nu se ia de aici, deci numele e cel care se vede. */
@Composable fun Pereche(a: String, b: String, valoareStinsa: Boolean = false) = Layout({ T(a, c = if (valoareStinsa) cul.text else cul.stins); T(b, c = if (valoareStinsa) cul.stins else Color.Unspecified, gros = if (valoareStinsa) 400 else 650, aliniat = TextAlign.End, cifre = true) }, Modifier.fillMaxWidth().padding(18.dp, 12.dp).semantics(mergeDescendants = true) { }) { m, c ->
    // Valoarea ia cât îi trebuie, cel mult două treimi; numele, restul.
    val loc = 16.dp.roundToPx(); val nume = minOf(m[0].maxIntrinsicWidth(Constraints.Infinity), (c.maxWidth - loc) * 38 / 100); val v = m[1].measure(Constraints(maxWidth = c.maxWidth - loc - nume)); val n = m[0].measure(Constraints(maxWidth = c.maxWidth - loc - v.width)); val h = maxOf(v.height, n.height)
    layout(c.maxWidth, h) { n.place(0, 0); v.place(c.maxWidth - v.width, 0) } }
/** Rândul de sub o listă: total sau concluzie. */
@Composable fun RandTotal(a: String, b: String) = Row(Modifier.fillMaxWidth().padding(18.dp, 14.dp).semantics(mergeDescendants = true) { }, Arrangement.SpaceBetween) { T(a, Modifier.weight(1f), gros = 750); Val(b) }

/** p plin, s simplu, r roșu, o portocaliu, g fără fond, a alb, x ștergere. */
@Composable fun Buton(text: String, simbol: ImageVector? = null, fel: Char = 's', m: Modifier = Modifier, activ: Boolean = true, lucreaza: Boolean = false, inalt: Dp = 52.dp, marime: Number = 16, margini: Dp = 18.dp, apasa: () -> Unit) {
    val (f, c) = when (fel) { 'p' -> Cobalt to Color.White; 'r' -> cul.card to cul.rosu; 'o' -> Portocaliu to Cerneala; 'g' -> Color.Transparent to cul.prim; 'a' -> Color.White to Cerneala; 'x' -> Color(0xFFC40D1E) to Color.White; else -> cul.card to cul.text }
    val bun = activ && !lucreaza; val plin = fel in "pox"
    Row(m.heightIn(min = inalt).clip(RoundedCornerShape(if (inalt < 50.dp) 14.dp else 15.dp)).background(if (bun || !plin) f else cul.card2).then(if (fel in "sr") Modifier.border(1.dp, cul.linie, RoundedCornerShape(if (inalt < 50.dp) 14.dp else 15.dp)) else Modifier).clickable(bun, role = Role.Button, onClick = apasa).padding(margini, 6.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        val cc = if (bun) c else if (plin) cul.stins else c.copy(alpha = .45f)
        if (lucreaza) CircularProgressIndicator(Modifier.size(20.dp), if (plin) cul.stins else c, 2.5.dp) else if (simbol != null) Icon(simbol, null, Modifier.size(21.dp), cc)
        T(text, Modifier.weight(1f, false).cuvinteIntregi(), marime, 700, cc, rand = 1.2, aliniat = TextAlign.Center)
    }
}
/** Butonul lat din capul unei liste sau din mijlocul ecranului. */
@Composable fun ButonLat(text: String, simbol: ImageVector? = null, fel: Char = 's', activ: Boolean = true, lucreaza: Boolean = false, apasa: () -> Unit) = Buton(text, simbol, fel, Modifier.fillMaxWidth(), activ, lucreaza, apasa = apasa)
/** „Adaugă un rând”, la capătul unui card. */
@Composable fun RandAdauga(text: String, activ: Boolean = true, apasa: () -> Unit) = Box(Modifier.padding(10.dp, 4.dp, 10.dp, 8.dp)) { Buton(text, Icons.Outlined.Add, 'g', Modifier.fillMaxWidth(), activ, apasa = apasa) }
/** O legătură scurtă din antetul unui card. */
@Composable fun Leg(text: String, activ: Boolean = true, apasa: () -> Unit) = T(text, Modifier.clip(RoundedCornerShape(10.dp)).clickable(activ, role = Role.Button, onClick = apasa).padding(4.dp, 2.dp), 15, 700, if (activ) cul.prim else cul.stins)

@Composable fun <X> Segmente(ales: X, optiuni: List<Pair<X, String>>, m: Modifier = Modifier.fillMaxWidth(), inchis: Boolean = false, schimba: (X) -> Unit) = Row(m.clip(RoundedCornerShape(15.dp)).background(if (inchis) Color(0x1AFFFFFF) else cul.card2).padding(4.dp).height(IntrinsicSize.Min).selectableGroup()) {
    for ((v, t) in optiuni) Box(Modifier.weight(1f).fillMaxHeight().heightIn(min = 44.dp).then(if (v == ales) Modifier.umbraMica() else Modifier).clip(RoundedCornerShape(11.dp)).background(if (v != ales) Color.Transparent else if (inchis) Color.White else cul.sel).selectable(v == ales, role = Role.RadioButton) { schimba(v) }.padding(4.dp), Alignment.Center) { T(t, Modifier.cuvinteIntregi(), marime = 14.5, gros = 700, c = if (inchis) (if (v == ales) Cerneala else PeCerneala) else if (v == ales) cul.text else cul.stins, rand = 1.15, aliniat = TextAlign.Center) }
}
private fun Modifier.umbraMica() = drawBehind { drawRoundRect(Color(0x140B0E2A), Offset(0f, 1.5.dp.toPx()), size, androidx.compose.ui.geometry.CornerRadius(11.dp.toPx())) }
/** Un cuvânt nu se rupe în două: dacă nu încape, textul se micșorează cât trebuie. */
private fun Modifier.cuvinteIntregi() = layout { m, c -> val w = m.minIntrinsicWidth(Constraints.Infinity); val x = if (w <= c.maxWidth) m.measure(c) else m.measure(Constraints(maxWidth = w)); val k = minOf(1f, c.maxWidth.toFloat() / maxOf(1, x.width))
    layout((x.width * k).toInt(), (x.height * k).toInt()) { x.placeWithLayer(0, 0) { scaleX = k; scaleY = k; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f) } } }
/** Rândul care se trage iese din marginile listei, până la marginea ecranului. */
private fun Modifier.panaLaMargine() = layout { m, c -> val p = 16.dp.roundToPx(); val x = m.measure(c.copy(minWidth = 0, maxWidth = c.maxWidth + 2 * p)); layout(c.maxWidth, x.height) { x.place(-p, 0) } }
/** Filtre sau variante, pe un rând care se trage cu degetul. */
@Composable fun <X> Filtre(ales: X, optiuni: List<Pair<X, String>>, schimba: (X) -> Unit) = Row(Modifier.panaLaMargine().fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp).selectableGroup(), Arrangement.spacedBy(8.dp)) { for ((v, t) in optiuni) Filtru(t, v == ales) { schimba(v) } }
@Composable fun Filtru(t: String, ales: Boolean, stins: Boolean = false, apasa: () -> Unit) = Box(Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(14.dp)).background(if (ales) Cobalt else if (stins) cul.card2 else cul.card).then(if (ales || stins) Modifier else Modifier.border(1.dp, cul.linie, RoundedCornerShape(14.dp))).selectable(ales, role = Role.RadioButton, onClick = apasa).padding(15.dp, 6.dp), Alignment.Center) { T(t, marime = 14.5, gros = 700, c = if (ales) Color.White else cul.text) }

@Composable fun Comutator(text: String, pornit: Boolean, detaliu: String? = null, activ: Boolean = true, margini: Dp = 18.dp, schimba: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().toggleable(pornit, activ, Role.Switch, onValueChange = schimba).heightIn(min = 58.dp).padding(margini, 11.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { T(text, gros = 600); if (!detaliu.isNullOrEmpty()) T(detaliu, marime = 13.5, c = cul.stins) }
    Switch(pornit, null, enabled = activ, colors = SwitchDefaults.colors(Color.White, Cobalt, Color.Transparent, uncheckedThumbColor = Color.White, uncheckedTrackColor = cul.oprit, uncheckedBorderColor = Color.Transparent, disabledCheckedThumbColor = Color.White, disabledCheckedTrackColor = Cobalt.copy(alpha = .5f), disabledUncheckedThumbColor = Color.White, disabledUncheckedTrackColor = cul.oprit.copy(alpha = .5f), disabledUncheckedBorderColor = Color.Transparent), thumbContent = { })
}
/** Bifa din liste: mare, ca să se nimerească ușor. */
@Composable fun Bifa(da: Boolean, activ: Boolean = true, rosu: Boolean = false) { val f = if (rosu) Color(0xFFC40D1E) else Cobalt; Box(Modifier.size(26.dp).clip(RoundedCornerShape(5.dp)).background(if (da) (if (activ) f else cul.oprit) else cul.card).border(if (da) 0.dp else 1.5.dp, if (da) Color.Transparent else if (activ) cul.oprit else cul.linie, RoundedCornerShape(5.dp)), Alignment.Center) { if (da) Icon(Icons.Outlined.Check, null, Modifier.size(20.dp), Color.White) } }
@Composable fun Radio(da: Boolean) = Box(Modifier.size(24.dp).border(1.5.dp, if (da) cul.prim else cul.oprit, CircleShape), Alignment.Center) { if (da) Box(Modifier.size(14.dp).background(cul.prim, CircleShape)) }
/** O variantă mare de ales, cu contur. */
@Composable fun Optiune(t: String, d: String?, ales: Boolean, maiMulte: Boolean = false, dr: (@Composable () -> Unit)? = null, apasa: () -> Unit) = Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(17.dp)).border(if (ales) 2.5.dp else 1.5.dp, if (ales) cul.prim else cul.linie, RoundedCornerShape(17.dp)).then(if (maiMulte) Modifier.toggleable(ales, role = Role.Checkbox) { apasa() } else Modifier.selectable(ales, role = Role.RadioButton, onClick = apasa)).padding(16.dp, 14.dp), Arrangement.spacedBy(13.dp), Alignment.CenterVertically) {
    if (maiMulte) Bifa(ales) else Radio(ales); Column(Modifier.weight(1f)) { T(t, marime = 17, gros = 700, rand = 1.35); if (d != null) T(d, marime = 14.5, c = cul.stins, rand = 1.35) }; dr?.invoke()
}

@Composable fun Pas(text: String, v: Int, interval: IntRange, pas: Int = 1, schimba: (Int) -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 58.dp).padding(18.dp, 6.dp, 8.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) {
    T(text, Modifier.weight(1f), gros = 600)
    IconButton({ schimba((v - pas).coerceIn(interval)) }, enabled = v > interval.first) { Icon(Icons.Outlined.Remove, "Mai puțin", tint = if (v > interval.first) cul.prim else cul.linie) }
    IconButton({ schimba((v + pas).coerceIn(interval)) }, enabled = v < interval.last) { Icon(Icons.Outlined.Add, "Mai mult", tint = if (v < interval.last) cul.prim else cul.linie) }
}
@Composable fun Bara(parte: Double, nume: String, c: Color = cul.grafic) = Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(cul.card2).semantics { contentDescription = nume; progressBarRangeInfo = ProgressBarRangeInfo(parte.coerceIn(0.0, 1.0).toFloat(), 0f..1f) }) { Box(Modifier.fillMaxWidth(parte.coerceIn(0.0, 1.0).toFloat()).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(c)) }
@Composable fun Prag(titlu: String, parte: Double, procent: String, detaliu: String) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(7.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { T(titlu, Modifier.weight(1f), gros = 650); T(procent, gros = 800, strans = -.035) }
    Bara(parte, "$titlu: $procent", if (parte > .8 && parte < 1) Portocaliu else cul.grafic); T(detaliu, marime = 13.5, c = cul.stins)
}
@Composable fun Nota(text: String, simbol: ImageVector = Icons.Outlined.Info) = Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), Arrangement.spacedBy(9.dp)) { Icon(simbol, null, Modifier.padding(top = 1.dp).size(18.dp), cul.stins); T(text, marime = 14, c = cul.stins) }
/** Un avertisment care nu are voie să treacă neobservat. */
@Composable fun Atentie(text: String, titlu: String? = null, simbol: ImageVector? = Icons.Outlined.Warning, jos: (@Composable () -> Unit)? = null) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(cul.atentF).padding(18.dp, 15.dp), Arrangement.spacedBy(10.dp)) { Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { if (simbol != null) Icon(simbol, null, Modifier.size(22.dp), cul.atent); Column(Modifier.weight(1f)) { if (titlu != null) T(titlu, gros = 700, c = cul.atent); T(text, c = cul.atent, marime = if (titlu != null) 14.5 else 16) } }; jos?.invoke() }
/** Pași numerotați; cei făcuți au bifă. */
@Composable fun PasiFacuti(l: List<Triple<String, String?, Boolean>>) = Column(Modifier.padding(18.dp, 10.dp, 18.dp, 14.dp), Arrangement.spacedBy(15.dp)) { l.forEachIndexed { i, (t, d, gata) -> Row(Modifier.semantics(mergeDescendants = true) { if (gata) stateDescription = "Făcut" }, Arrangement.spacedBy(13.dp)) {
    Box(Modifier.size(28.dp).clip(CircleShape).background(if (gata) Cobalt else cul.card2), Alignment.Center) { if (gata) Icon(Icons.Outlined.Check, null, Modifier.size(17.dp), Color.White) else T("${i + 1}", marime = 13 / androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtLeast(1f), gros = 800, c = cul.stins, rand = 1) }
    Column(Modifier.weight(1f).padding(top = 2.dp)) { T(t, gros = 600); if (!d.isNullOrEmpty()) T(d, marime = 14, c = cul.stins) }
} } }
@Composable fun Gol(simbol: ImageVector, titlu: String, text: String) = Column(Modifier.fillMaxWidth().padding(24.dp, 36.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
    Patrat(simbol, s = 58.dp); T(titlu, Modifier.padding(top = 6.dp), 19, 800, aliniat = TextAlign.Center, strans = -.02, rand = 1.2); if (text.isNotEmpty()) T(text, c = cul.stins, aliniat = TextAlign.Center)
}
@Composable fun Roata(m: Modifier = Modifier) = Box(m.fillMaxWidth().padding(48.dp), Alignment.Center) { CircularProgressIndicator(color = cul.prim, modifier = Modifier.semantics { contentDescription = "Se încarcă" }) }
/** Bloc colorat cu o sumă mare. */
@Composable fun Bloc(titlu: String, suma: Bani, marime: Int, detaliu: String?, fond: Color, c: Color, m: Modifier = Modifier, colt: Dp = 20.dp, sus: Dp = 5.dp) = Column(m.clip(RoundedCornerShape(colt)).background(fond).padding(16.dp, 14.dp).semantics(mergeDescendants = true) { }) { T(titlu, marime = 14, gros = 650, c = c); SumaMare(suma, marime, c, Modifier.padding(top = sus, bottom = 3.dp)); if (detaliu != null) T(detaliu, marime = 13, c = c) }

// ---- câmpuri

/** Rama unui câmp: numele deasupra, ce scrie omul în chenar. Tot ce e aici face parte din câmp, deci se aude împreună. */
@Composable private fun Rama(titlu: String, gol: Boolean, sugestie: String, inalt: Dp = 50.dp, focalizat: Boolean = false, capat: (@Composable () -> Unit)? = null, camp: @Composable () -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    if (titlu.isNotEmpty()) T(titlu, marime = 13, gros = 600, c = cul.stins)
    Row(Modifier.fillMaxWidth().heightIn(min = inalt).clip(RoundedCornerShape(13.dp)).background(cul.card).border(if (focalizat) 2.dp else 1.dp, if (focalizat) cul.prim else cul.linie, RoundedCornerShape(13.dp)).padding(14.dp, 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { Box(Modifier.weight(1f)) { if (gol && sugestie.isNotEmpty()) T(sugestie, c = cul.stins, randuri = 1); camp() }; capat?.invoke() }
}
@Composable private fun stilCamp(marime: Int = 16, gros: Int = 550, c: Color = cul.text) = LocalTextStyle.current.copy(color = c, fontSize = marime.sp, lineHeight = (marime * 1.35).sp, fontWeight = FontWeight(gros))
@Composable fun CampText(titlu: String, text: String, tastatura: KeyboardOptions = KeyboardOptions.Default, ascuns: Boolean = false, m: Modifier = Modifier.fillMaxWidth(), sugestie: String = "", inalt: Dp = 50.dp, marime: Int = 16, gros: Int = 550, capat: (@Composable () -> Unit)? = null, schimba: (String) -> Unit) {
    if (tastatura.keyboardType == KeyboardType.Number || tastatura.keyboardType == KeyboardType.Decimal) return CampSelectat(titlu, text, tastatura, stilCamp(marime, gros), sugestie, m, inalt, schimba)
    var f by remember { mutableStateOf(false) }
    BasicTextField(text, schimba, m.onFocusChanged { f = it.isFocused }, singleLine = true, keyboardOptions = tastatura, textStyle = stilCamp(marime, gros), cursorBrush = SolidColor(cul.prim), visualTransformation = if (ascuns) PasswordVisualTransformation() else VisualTransformation.None, decorationBox = { Rama(titlu, text.isEmpty(), sugestie, inalt, f, capat, it) })
}
/** O sumă completată: la atingere se selectează toată, ca să scrii direct peste ea. */
@Composable fun CampBani(titlu: String, text: String, m: Modifier = Modifier.fillMaxWidth(), schimba: (String) -> Unit) = CampSelectat(titlu, text, KeyboardOptions(keyboardType = KeyboardType.Decimal), stilCamp(c = if (text.isNotEmpty() && Bani.citeste(text) == null) cul.rosu else cul.text).copy(fontFeatureSettings = "tnum"), "0,00", m, 50.dp, schimba)
/** Un număr: cifra nouă o înlocuiește pe cea veche, nu se lipește de ea. */
@Composable private fun CampSelectat(titlu: String, text: String, tastatura: KeyboardOptions, stil: TextStyle, sugestie: String, m: Modifier, inalt: Dp, schimba: (String) -> Unit) = Selectat(text, tastatura, stil, m, schimba) { gol, f, camp -> Rama(titlu, gol, sugestie, inalt, f, camp = camp) }
@Composable private fun Selectat(text: String, tastatura: KeyboardOptions, stil: TextStyle, m: Modifier, schimba: (String) -> Unit, rama: @Composable (Boolean, Boolean, @Composable () -> Unit) -> Unit) {
    var v by remember { mutableStateOf(TextFieldValue(text)) }; var f by remember { mutableStateOf(false) }
    if (v.text != text) v = TextFieldValue(text, TextRange(text.length))
    var abiaAtins by remember { mutableStateOf(false) }
    BasicTextField(v, { n ->
        if (abiaAtins && n.text == v.text) { abiaAtins = false; v = n.copy(selection = TextRange(0, n.text.length)) }
        else { abiaAtins = false; val numar = tastatura.keyboardType == KeyboardType.Number; val t = n.text.filter { it.isDigit() || !numar && it in ",." }
            // La un număr lipit („RO12345674”) rămân cifrele; o sumă nu se schimbă niciodată pe tăcute.
            v = if (t == n.text) n else if (numar && t.isNotEmpty()) TextFieldValue(t, TextRange(t.length)) else v; schimba(v.text) }
    }, m.onFocusChanged { f = it.isFocused; if (it.isFocused) { abiaAtins = v.text.isNotEmpty(); v = v.copy(selection = TextRange(0, v.text.length)) } else abiaAtins = false },
        singleLine = true, textStyle = stil, keyboardOptions = tastatura, cursorBrush = SolidColor(cul.prim), decorationBox = { rama(v.text.isEmpty(), f, it) })
}
/** Câte bucăți: se scrie sau se apasă minus și plus. */
@Composable fun CampCantitate(titlu: String, text: String, m: Modifier, schimba: (String) -> Unit) = Selectat(text, KeyboardOptions(keyboardType = KeyboardType.Decimal), stilCamp(18, 750).copy(textAlign = TextAlign.Center), m, schimba) { gol, f, camp -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    T(titlu, marime = 13, gros = 600, c = cul.stins); fun pas(n: Long) { val v = (Cantitate.citeste(text) ?: 0) + n; if (v > 0) schimba(Cantitate.text(v)) }
    @Composable fun b(i: ImageVector, t: String, n: Long) = Box(Modifier.size(38.dp, 50.dp).clickable(role = Role.Button) { pas(n) }.semantics { contentDescription = t }, Alignment.Center) { Icon(i, null, Modifier.size(20.dp), cul.prim) }
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(13.dp)).background(cul.card).border(if (f) 2.dp else 1.dp, if (f) cul.prim else cul.linie, RoundedCornerShape(13.dp)), verticalAlignment = Alignment.CenterVertically) { b(Icons.Outlined.Remove, "Scade", -1000); Box(Modifier.weight(1f), Alignment.Center) { if (gol) T("0", c = cul.stins); camp() }; b(Icons.Outlined.Add, "Crește", 1000) } } }
/** Suma mare din capul formularului. */
@Composable fun SumaCamp(titlu: String, text: String, culoare: Color = cul.text, schimba: (String) -> Unit) { val n = text.length; val marime = if (n <= 8) 54 else if (n <= 10) 46 else if (n <= 13) 36 else 28
    val gresit = text.isNotEmpty() && Bani.citeste(text) == null
    Selectat(text, KeyboardOptions(keyboardType = KeyboardType.Decimal), LocalTextStyle.current.copy(color = if (gresit) cul.rosu else culoare, fontSize = marime.sp, lineHeight = (marime * 1.1).sp, fontWeight = FontWeight(850), letterSpacing = (-.045).em, textAlign = TextAlign.Center), Modifier.fillMaxWidth(), schimba) { gol, _, camp ->
        Column(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) { T(titlu, marime = 14, gros = 650, c = cul.stins); Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), Alignment.Center) { if (gol) T("0,00", marime = marime, gros = 850, c = cul.oprit.copy(alpha = .5f), strans = -.045, rand = 1.1); camp() } }
    } }

/** Un câmp care nu se scrie, ci se apasă. */
@Composable private fun CampApasat(titlu: String, valoare: String, simbol: ImageVector, m: Modifier, rol: Role, apasa: () -> Unit) { val atins = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Column(m.semantics(mergeDescendants = true) { }.clickable(atins, null, role = rol, onClick = apasa), Arrangement.spacedBy(6.dp)) {
    if (titlu.isNotEmpty()) T(titlu, marime = 13, gros = 600, c = cul.stins)
    Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(13.dp)).background(cul.card).border(1.dp, cul.linie, RoundedCornerShape(13.dp)).indication(atins, androidx.compose.material3.ripple()).padding(14.dp, 8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { T(valoare, Modifier.weight(1f), gros = 550, randuri = if (rol == Role.Button) 1 else 2, rand = 1.25); if (rol != Role.Button || androidx.compose.ui.platform.LocalDensity.current.fontScale <= 1.15f) Icon(simbol, null, Modifier.size(20.dp), cul.stins) }
} }
@Composable fun <X> Alegere(titlu: String, ales: X, optiuni: List<Pair<X, String>>, m: Modifier = Modifier.fillMaxWidth(), schimba: (X) -> Unit) { var deschis by remember { mutableStateOf(false) }
    Box(m) { CampApasat(titlu, optiuni.firstOrNull { it.first == ales }?.second.orEmpty(), Icons.Outlined.KeyboardArrowDown, Modifier.fillMaxWidth(), Role.DropdownList) { deschis = true }
        DropdownMenu(deschis, { deschis = false }, shape = RoundedCornerShape(16.dp)) { for ((v, t) in optiuni) DropdownMenuItem({ T(t, gros = if (v == ales) 700 else 500) }, { schimba(v); deschis = false }, trailingIcon = if (v == ales) ({ Icon(Icons.Outlined.Check, null, tint = cul.prim) }) else null) } } }
fun Zi.cifre() = "%02d.%02d.%d".format(zi, luna, an)
@Composable fun CampData(titlu: String, z: Zi, pana: Zi? = null, m: Modifier = Modifier.fillMaxWidth(), schimba: (Zi) -> Unit) { var deschis by remember { mutableStateOf(false) }
    CampApasat(titlu, z.cifre(), Icons.Outlined.CalendarToday, m, Role.Button) { deschis = true }
    if (deschis) AlegeZiua(z, pana, { deschis = false }, schimba) }
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun AlegeZiua(z: Zi, pana: Zi?, inchide: () -> Unit, schimba: (Zi) -> Unit) {
    fun ms(x: Zi) = x.local.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val s = rememberDatePickerState(ms(z), selectableDates = object : SelectableDates {
        override fun isSelectableDate(utcTimeMillis: Long) = pana == null || utcTimeMillis <= ms(pana)
        override fun isSelectableYear(year: Int) = year >= 2000 && (pana == null || year <= pana.an)
    })
    DatePickerDialog(inchide, { TextButton({ s.selectedDateMillis?.let { schimba(Zi.din(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate())) }; inchide() }) { Text("Alege") } }, dismissButton = { TextButton(inchide) { Text("Renunță") } }) { DatePicker(s) }
}
/** Căutarea într-o listă. */
@Composable fun CampCauta(sugestie: String, text: String, m: Modifier = Modifier, schimba: (String) -> Unit) { var f by remember { mutableStateOf(false) }
    BasicTextField(text, schimba, m.fillMaxWidth().onFocusChanged { f = it.isFocused }.semantics { contentDescription = sugestie }, singleLine = true, textStyle = stilCamp(), cursorBrush = SolidColor(cul.prim), keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search), decorationBox = { camp ->
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(16.dp)).background(cul.card).border(if (f) 2.dp else 1.dp, if (f) cul.prim else cul.linie, RoundedCornerShape(16.dp)).padding(start = 15.dp, end = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Icon(Icons.Outlined.Search, null, Modifier.size(21.dp), if (f) cul.prim else cul.stins); Box(Modifier.weight(1f)) { if (text.isEmpty()) T(sugestie, c = cul.stins, randuri = 1); camp() }; if (text.isNotEmpty()) IconButton({ schimba("") }) { Icon(Icons.Outlined.Close, "Șterge căutarea", tint = cul.stins) } } }) }

// ---- ferestre

/** Foaia care urcă de jos. Se închide trăgând de ea, cu înapoi sau atingând în afară. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable fun Foaie(inchide: () -> Unit, jos: (@Composable ColumnScope.() -> Unit)? = null, continut: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(inchide, sheetState = rememberModalBottomSheetState(true), shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), containerColor = cul.card, contentColor = cul.text, scrimColor = Color(0x990B0E2A), dragHandle = { Box(Modifier.padding(top = 10.dp, bottom = 16.dp).size(40.dp, 5.dp).background(cul.linie, CircleShape)) }) {
    Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(20.dp, 0.dp, 20.dp, if (jos == null) 20.dp else 12.dp), Arrangement.spacedBy(16.dp), content = continut)
    if (jos != null) Column(Modifier.padding(20.dp, 4.dp, 20.dp, 20.dp), content = jos)
}
@Composable fun H2(t: String, sub: String? = null, act: (@Composable () -> Unit)? = null) = Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { Column(Modifier.weight(1f)) { T(t, Modifier.semantics { heading() }, 23, 800, strans = -.03, rand = 1.15); if (sub != null) T(sub, Modifier.padding(top = 4.dp), c = cul.stins) }; act?.invoke() }
@Composable fun Confirma(titlu: String, text: String, buton: String, periculos: Boolean = true, renunta: () -> Unit, da: () -> Unit) = AlertDialog(renunta, { TextButton({ renunta(); da() }) { T(buton, gros = 700, c = if (periculos) cul.rosu else cul.prim) } }, dismissButton = { TextButton(renunta) { T("Renunță", gros = 700, c = cul.stins) } }, title = { T(titlu, marime = 21, gros = 800, strans = -.025, rand = 1.2) }, text = { T(text, c = cul.stins) }, shape = RoundedCornerShape(24.dp))
/** O întrebare cu mai multe răspunsuri, unul sub altul, și „Înapoi”. */
@Composable fun Alegere(titlu: String, text: String, butoane: List<Pair<String, () -> Unit>>, inapoi: () -> Unit) = AlertDialog(inapoi, { Column(horizontalAlignment = Alignment.End) { for ((t, f) in butoane) TextButton({ inapoi(); f() }) { T(t, gros = 700, c = cul.prim) }; TextButton(inapoi) { T("Înapoi", gros = 700, c = cul.stins) } } }, title = { T(titlu, marime = 21, gros = 800, strans = -.025, rand = 1.2) }, text = { T(text, c = cul.stins) }, shape = RoundedCornerShape(24.dp))
@Composable fun Mesaj(text: String, titlu: String? = null, buton: String = "Am înțeles", inchide: () -> Unit) = AlertDialog(inchide, { TextButton(inchide) { T(buton, gros = 700, c = cul.prim) } }, title = titlu?.let { { T(it, marime = 21, gros = 800, strans = -.025, rand = 1.2) } }, text = { T(text, c = if (titlu == null) cul.text else cul.stins) }, shape = RoundedCornerShape(24.dp))

/** Locul unde ajung erorile unui ecran, ca să nu se piardă pe tăcute. */
class Erori {
    var text by mutableStateOf<String?>(null)
    inline fun incearca(f: () -> Unit): Boolean = try { f(); true } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Cont.RaspunsTarziu) { false } catch (e: Exception) { text = e.mesaj; false }
}
@Composable fun rememberErori(tinute: Erori? = null): Erori { val e = tinute ?: remember { Erori() }; e.text?.let { Mesaj(it, "Nu a mers", "OK") { e.text = null } }; return e }

/** Pe ecranele colorate sus, ceasul și bateria se scriu cu alb sau cu negru, după fond. */
@Composable fun BaraDeSus(alba: Boolean = true) {
    val v = androidx.compose.ui.platform.LocalView.current
    val inchis by rememberUpdatedState(eIntunecat())
    DisposableEffect(v, alba) {
        val b = v.context.activitate()?.window?.let { androidx.core.view.WindowCompat.getInsetsController(it, v) }
        b?.isAppearanceLightStatusBars = !alba
        onDispose { b?.isAppearanceLightStatusBars = !inchis }
    }
}
tailrec fun android.content.Context.activitate(): android.app.Activity? = when (this) { is android.app.Activity -> this; is android.content.ContextWrapper -> baseContext.activitate(); else -> null }
