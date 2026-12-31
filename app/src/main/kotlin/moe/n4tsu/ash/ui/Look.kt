package moe.n4tsu.ash.ui

import androidx.compose.animation.core.*
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import moe.n4tsu.ash.R

val LocalLive = staticCompositionLocalOf<Live> { error("no Live") }
@Composable @ReadOnlyComposable fun t(@androidx.annotation.StringRes id: Int, vararg x: Any?) = LocalLive.current.say(id, *x)

@Composable fun Theme(content: @Composable () -> Unit) {
    val c = LocalContext.current; val dark = isSystemInDarkTheme()
    MaterialExpressiveTheme(colorScheme = if (dark) dynamicDarkColorScheme(c) else dynamicLightColorScheme(c), motionScheme = MotionScheme.expressive(), content = content)
}

@Composable fun Sign(id: Int, label: String? = null, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current) = Icon(painterResource(id), label, modifier, tint)

/** Droidmony's own icon, round as on the home screen. */
@Composable fun Logo(size: Dp) = Box(Modifier.size(size).clip(CircleShape).background(Color(0xffd3e3fd)), Alignment.Center) { androidx.compose.foundation.Image(painterResource(R.drawable.front), null, Modifier.requiredSize(size * 1.5f)) }
fun outline(kind: String) = when (kind) { "pc" -> R.drawable.ic_laptop_mac; "tablet" -> R.drawable.ic_tablet; else -> R.drawable.ic_phone_android }
/** The device's picture: a circle, in the strong colour while it runs. */
@Composable fun Face(kind: String, awake: Boolean, size: Dp = 64.dp, modifier: Modifier = Modifier) {
    val back by animateColorAsState2(if (awake) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer); val fore by animateColorAsState2(if (awake) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer)
    Box(modifier.size(size).background(back, CircleShape), Alignment.Center) { Sign(outline(kind), null, Modifier.size(size * .46f), fore) }
}
/** The container as a device with its last picture on the screen; before there is one, the circle. */
@Composable fun Shot(d: droidmony.Device, awake: Boolean) { val c = LocalContext.current; val f = remember(d.id) { moe.n4tsu.ash.Store.picture(c, d.id) }; var at by remember(d.id) { mutableLongStateOf(0L) }
    LaunchedEffect(d.id) { while (true) { at = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { f.lastModified() }; kotlinx.coroutines.delay(1500) } }
    val picture by produceState<ImageBitmap?>(null, d.id, at) { if (at > 0) value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { android.graphics.BitmapFactory.decodeFile(f.path)?.apply { setHasMipMap(true) }?.asImageBitmap() } }
    // always the same place, the device in its middle: so the words of all cards begin on one line, whatever shape the screen has
    val l = LocalLive.current; val s = l.states[d.id]; val g = l.stage(d.id); val shows = awake && s?.asleep != true && g != droidmony.Stage.STOPPING && g.ordinal >= droidmony.Stage.PICTURE.ordinal && g != droidmony.Stage.RECOVERY; val size = if (shows) screenSize() else null
    val p = picture; Box(if (p == null && size == null) Modifier.width(96.dp) else Modifier.size(96.dp), Alignment.Center) { if (p == null && size == null) Face(d.kind, awake) else DeviceFrame(p, shape(d), !awake || s?.asleep == true, size) } }
private val folding = mutableMapOf<String, Boolean>()
/** Whether it folds stands in its firmware, which does not change. */
@Composable private fun shape(d: droidmony.Device): Form { val c = LocalContext.current; val folds by produceState(folding[d.id] == true, d.id) { value = folding[d.id] ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { droidmony.Fold.two(moe.n4tsu.ash.Store.firmware(moe.n4tsu.ash.Store.folder(c, d.id), d.conf)) }.getOrDefault(false) }.also { folding[d.id] = it } }
    return when { d.pc -> Form.LAPTOP; d.kind == "tablet" -> Form.TABLET; folds -> Form.FOLD; else -> Form.HAND } }
/** The head of a card: a circle, and right of it what it is and how it stands. */
@Composable fun Head(title: String, below: String, circle: @Composable () -> Unit, end: (@Composable () -> Unit)? = null) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { circle(); Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Text(ltr(title), style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis); if (below.isNotEmpty()) Text(ltr(below), style = MaterialTheme.typography.bodyMedium, color = LocalContentColor.current.copy(alpha = .8f), maxLines = 8, overflow = TextOverflow.Ellipsis) }; end?.invoke() }
/** How far something is, around its percentage. */
@Composable fun Ring(whole: Float, size: Dp) { val p by animateFloatAsState(whole, WavyProgressIndicatorDefaults.ProgressAnimationSpec, label = "ring"); val d = androidx.compose.ui.platform.LocalDensity.current; val line = remember(d, size) { with(d) { androidx.compose.ui.graphics.drawscope.Stroke((size / 15).toPx(), cap = StrokeCap.Round) } }
    Box(Modifier.size(size), Alignment.Center) { CircularWavyProgressIndicator({ p }, Modifier.fillMaxSize(), MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primary.copy(alpha = .2f), line, line, wavelength = size / 4); Text("${(whole * 100).toInt()}%", style = if (size > 80.dp) MaterialTheme.typography.headlineSmallEmphasized else MaterialTheme.typography.labelLargeEmphasized) } }
/** The steps of something longer: done, now, later; at the end of a line what there is to say about it. */
@Composable fun StepList(steps: List<String>, now: Int, end: (Int) -> String?) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) { steps.forEachIndexed { i, x -> Row(verticalAlignment = Alignment.CenterVertically) { val c = LocalContentColor.current
    Box(Modifier.size(24.dp), Alignment.Center) { if (i < now) Sign(R.drawable.ic_check_circle, modifier = Modifier.size(24.dp)) else if (i == now) Busy(20.dp, c) else Box(Modifier.size(20.dp).border(2.dp, c.copy(alpha = .25f), CircleShape)) }
    Spacer(Modifier.width(16.dp)); Text(x, Modifier.weight(1f), c.copy(alpha = if (i > now) .5f else 1f), style = if (i == now) MaterialTheme.typography.bodyLargeEmphasized else MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis); end(i)?.let { Spacer(Modifier.width(8.dp)); Text(it, style = MaterialTheme.typography.labelLarge) } } } }
@Composable private fun animateColorAsState2(c: Color) = androidx.compose.animation.animateColorAsState(c, MaterialTheme.motionScheme.slowEffectsSpec(), label = "colour")

/** Names, versions and sizes without an Arabic letter stay as they are on a page that reads from right to left ("Pura 70 Pro+", not "+Pura 70 Pro"). */
@Composable fun ltr(s: String): String = if (LocalLayoutDirection.current == LayoutDirection.Rtl) android.text.BidiFormatter.getInstance(true).unicodeWrap(s, android.text.TextDirectionHeuristics.ANYRTL_LTR) else s

/** A page: a bar that folds, the way back, and the content below it. */
@Composable fun Page(title: String, back: (() -> Unit)?, subtitle: String? = null, large: Boolean = false, actions: @Composable RowScope.() -> Unit = {}, fab: @Composable () -> Unit = {}, bottom: @Composable () -> Unit = {}, content: @Composable (PaddingValues) -> Unit) {
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(); val colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer, scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
    val head: @Composable () -> Unit = { Text(ltr(title), maxLines = 1, overflow = TextOverflow.Ellipsis) }; val sub: (@Composable () -> Unit)? = subtitle?.let { { Text(ltr(it), maxLines = 1, overflow = TextOverflow.Ellipsis) } }
    val nav: @Composable () -> Unit = { if (back != null) FilledTonalIconButton(back, shapes = IconButtonDefaults.shapes(), modifier = Modifier.padding(horizontal = 4.dp)) { Sign(R.drawable.ic_arrow_back, t(R.string.back)) } }
    Scaffold(Modifier.nestedScroll(scroll.nestedScrollConnection), containerColor = MaterialTheme.colorScheme.surfaceContainer, floatingActionButton = fab, bottomBar = bottom, topBar = {
        if (large) LargeFlexibleTopAppBar(head, subtitle = sub, navigationIcon = nav, actions = actions, scrollBehavior = scroll, colors = colors) else MediumFlexibleTopAppBar(head, subtitle = sub, navigationIcon = nav, actions = actions, scrollBehavior = scroll, colors = colors)
    }, content = content)
}
/** The usual scrolling column of a page, not wider than reads well. */
@Composable fun Column(p: PaddingValues, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Alignment.TopCenter) { Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(p).consumeWindowInsets(p).imePadding().padding(horizontal = 16.dp).padding(top = 8.dp), Arrangement.spacedBy(20.dp)) { content(); Spacer(Modifier.height(8.dp)) } }

/** Pages with one question each: how far it is, the question, and at the foot the ways on. Step -1 is a page before the first, which does not count. */
@Composable fun Steps(step: Int, count: Int, close: (() -> Unit)?, back: (() -> Unit)?, skip: (() -> Unit)? = null, next: @Composable RowScope.(Dp) -> Unit, content: @Composable (Int) -> Unit) {
    val m = MaterialTheme.motionScheme; val slide = m.defaultSpatialSpec<IntOffset>(); val fade = m.defaultEffectsSpec<Float>(); val part by animateFloatAsState((step + 1f) / count, WavyProgressIndicatorDefaults.ProgressAnimationSpec, label = "step")
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (step >= 0) Row(Modifier.fillMaxWidth().padding(12.dp, 8.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) { if (close != null) FilledTonalIconButton(close, shapes = IconButtonDefaults.shapes()) { Sign(R.drawable.ic_close, t(R.string.close)) } else Spacer(Modifier.width(4.dp)); LinearWavyProgressIndicator({ part }, Modifier.weight(1f)); Text("${step + 1} / $count", Modifier.padding(end = if (skip == null) 8.dp else 0.dp), style = MaterialTheme.typography.labelLargeEmphasized); if (skip != null) TextButton(skip, shapes = ButtonDefaults.shapes()) { Text(t(R.string.later)) } }
        androidx.compose.animation.AnimatedContent(step, Modifier.weight(1f).fillMaxWidth(), transitionSpec = { val d = if (targetState >= initialState) 1 else -1; (androidx.compose.animation.slideInHorizontally(slide) { d * it / 3 } + androidx.compose.animation.fadeIn(fade)).togetherWith(androidx.compose.animation.slideOutHorizontally(slide) { -d * it / 3 } + androidx.compose.animation.fadeOut(fade)) }, label = "step") { content(it) }
        val h = ButtonDefaults.MediumContainerHeight; Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(20.dp, 12.dp), Arrangement.spacedBy(8.dp)) {
            if (back != null) FilledTonalButton(back, shapes = ButtonDefaults.shapesFor(h), modifier = Modifier.heightIn(h), contentPadding = ButtonDefaults.contentPaddingFor(h)) { Text(t(R.string.back), style = MaterialTheme.typography.titleMedium) }; next(h) } }
}
/** The button at the foot that leads on. */
@Composable fun RowScope.Onward(text: String, h: Dp, icon: Int? = null, enabled: Boolean = true, onClick: () -> Unit) = Button(onClick, shapes = ButtonDefaults.shapesFor(h), modifier = Modifier.weight(1f).heightIn(h), enabled = enabled) { if (icon != null) { Sign(icon); Spacer(Modifier.width(10.dp)) }; Text(text, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1, overflow = TextOverflow.Ellipsis) }
@Composable fun Question(icon: Int, title: String, below: String, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), Alignment.TopCenter) { Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 20.dp).padding(top = 16.dp, bottom = 24.dp), Arrangement.spacedBy(16.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) { Art(icon, 64.dp); Spacer(Modifier.width(16.dp)); Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Text(title, style = MaterialTheme.typography.headlineSmallEmphasized); if (below.isNotEmpty()) Text(below, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) } }; Spacer(Modifier.height(4.dp)); content() } }

class Rows { internal val l = ArrayList<@Composable (ListItemShapes) -> Unit>(); fun row(r: @Composable (ListItemShapes) -> Unit) { l += r } }
/** A group of rows, joined as Material's segmented lists are, under a heading. */
// inline: what the rows read belongs to the page around them, so that a changed value makes them anew
@Composable inline fun Group(title: String? = null, note: String? = null, rows: @Composable Rows.() -> Unit) { val r = Rows(); r.rows(); Joined(title, note, r) }
@Composable fun Joined(title: String?, note: String?, r: Rows) { if (r.l.isEmpty()) return
    Column { if (title != null) Text(title, Modifier.padding(start = 8.dp, bottom = 8.dp).semantics { heading() }, MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmallEmphasized)
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) { r.l.forEachIndexed { i, x -> x(ListItemDefaults.segmentedShapes(i, r.l.size)) } }
        if (note != null) Text(note, Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp), MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
}
@Composable private fun rowColors() = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright)

fun Rows.tap(icon: Int?, title: String, below: String? = null, enabled: Boolean = true, danger: Boolean = false, end: (@Composable () -> Unit)? = null, onClick: () -> Unit) = row { s ->
    val tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    SegmentedListItem(onClick, s, enabled = enabled, colors = rowColors(), leadingContent = icon?.let { { Sign(it, tint = if (enabled) tint else LocalContentColor.current) } }, supportingContent = below?.let { { Text(it) } }, trailingContent = end) { Text(title, color = if (danger && enabled) tint else Color.Unspecified) } }
/** An icon on a circle: the same everywhere. */
@Composable fun Art(icon: Int, size: Dp = 44.dp, on: Boolean = false) { val s = MaterialTheme.colorScheme; Box(Modifier.size(size).background(if (on) s.primary else s.primaryContainer, CircleShape), Alignment.Center) { Sign(icon, null, Modifier.size(size * .5f), if (on) s.onPrimary else s.onPrimaryContainer) } }
/** Something is going on: the one sign for it. */
@Composable fun Busy(size: Dp = 24.dp, colour: Color = MaterialTheme.colorScheme.primary) = CircularProgressIndicator(Modifier.size(size), colour, strokeWidth = (size / 9).coerceAtLeast(2.dp), trackColor = colour.copy(alpha = .2f))
/** A row that leads to a page. */
fun Rows.page(icon: Int, title: String, below: String, onClick: () -> Unit) = row { s -> SegmentedListItem(onClick, s, colors = rowColors(), verticalAlignment = Alignment.CenterVertically, contentPadding = PaddingValues(16.dp, 12.dp), leadingContent = { Art(icon) }, supportingContent = { Text(ltr(below), maxLines = 1, overflow = TextOverflow.Ellipsis) }, trailingContent = { Sign(R.drawable.ic_expand_more, null, Modifier.turned(), MaterialTheme.colorScheme.onSurfaceVariant) }) { Text(ltr(title), style = MaterialTheme.typography.titleMediumEmphasized) } }
/** One of several, each with a line about it. */
fun Rows.pick(icon: Int, title: String, below: String, on: Boolean, enabled: Boolean = true, onClick: () -> Unit) = row { s -> SegmentedListItem(selected = on, onClick = onClick, shapes = s, enabled = enabled, colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright, selectedContainerColor = MaterialTheme.colorScheme.primaryContainer, selectedContentColor = MaterialTheme.colorScheme.onPrimaryContainer, selectedSupportingContentColor = MaterialTheme.colorScheme.onPrimaryContainer), verticalAlignment = Alignment.CenterVertically, contentPadding = PaddingValues(16.dp, 14.dp), leadingContent = { Art(icon, on = on) }, supportingContent = { Text(ltr(below)) }, trailingContent = { RadioButton(on, null, enabled = enabled) }) { Text(ltr(title), style = MaterialTheme.typography.titleMediumEmphasized) } }
/** Something to read that is longer than a value. */
fun Rows.line(icon: Int?, title: String, below: String?) = row { s -> SegmentedListItem(s, colors = rowColors(), leadingContent = icon?.let { { Sign(it) } }, supportingContent = below?.let { { Text(ltr(it)) } }) { Text(ltr(title)) } }
/** A long value stands under its title: beside it, it would leave the title one letter of width. */
fun Rows.info(icon: Int?, title: String, value: String) = row { s -> val long = value.sumOf { (if (it.code > 0x2e80) 2 else 1).toInt() } > 24
    SegmentedListItem(s, colors = rowColors(), leadingContent = icon?.let { { Sign(it) } }, supportingContent = if (long) { { Text(ltr(value)) } } else null,
        trailingContent = if (long) null else { { Text(ltr(value), style = MaterialTheme.typography.bodyMediumEmphasized, textAlign = androidx.compose.ui.text.style.TextAlign.End) } }) { Text(title) } }
fun Rows.switch(icon: Int?, title: String, below: String? = null, on: Boolean, enabled: Boolean = true, set: (Boolean) -> Unit) = row { s ->
    SegmentedListItem(on, set, s.copy(selectedShape = s.shape), enabled = enabled, colors = ListItemDefaults.segmentedColors(containerColor = MaterialTheme.colorScheme.surfaceBright, selectedContainerColor = MaterialTheme.colorScheme.surfaceBright, selectedContentColor = MaterialTheme.colorScheme.onSurface, selectedSupportingContentColor = MaterialTheme.colorScheme.onSurfaceVariant, selectedLeadingContentColor = MaterialTheme.colorScheme.primary),
        leadingContent = icon?.let { { Sign(it) } }, supportingContent = below?.let { { Text(it) } }, trailingContent = { Switch(on, null, enabled = enabled, thumbContent = if (on) { { Sign(R.drawable.ic_check_circle, modifier = Modifier.size(SwitchDefaults.IconSize)) } } else null) }) { Text(title) } }
/** One of a few, as joined buttons below the title. */
fun <T> Rows.choice(icon: Int?, title: String, options: List<Pair<T, String>>, now: T, enabled: Boolean = true, set: (T) -> Unit) = row { s ->
    SegmentedListItem(s, colors = rowColors(), leadingContent = icon?.let { { Sign(it) } }, verticalAlignment = Alignment.Top, supportingContent = { Choice(options, now, enabled, Modifier.padding(top = 8.dp), set) }) { Text(title) } }
/** Few short ones are joined in one line, as Material's connected group; longer ones stand by themselves in as many lines as it takes. */
@Composable fun <T> Choice(options: List<Pair<T, String>>, now: T, enabled: Boolean = true, modifier: Modifier = Modifier, set: (T) -> Unit) {
    val joined = options.sumOf { it.second.sumOf { c -> (if (c.code > 0x2e80) 2 else 1).toInt() } + 3 } <= 34
    @Composable fun one(k: T, n: String, m: Modifier, s: ToggleButtonShapes) = ToggleButton(k == now, { if (k != now) set(k) }, m.semantics { role = Role.RadioButton }, enabled = enabled, shapes = s, contentPadding = if (joined) PaddingValues(4.dp, 10.dp) else PaddingValues(16.dp, 10.dp)) { Text(n, maxLines = 1) }
    if (joined) Row(modifier.fillMaxWidth().selectableGroup(), Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) { options.forEachIndexed { i, (k, n) -> one(k, n, Modifier.weight(1f + n.sumOf { c -> (if (c.code > 0x2e80) 2 else 1).toInt() } * .25f), when (i) { 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes(); options.size - 1 -> ButtonGroupDefaults.connectedTrailingButtonShapes(); else -> ButtonGroupDefaults.connectedMiddleButtonShapes() }) } }
    else FlowRow(modifier.selectableGroup(), Arrangement.spacedBy(6.dp)) { for ((k, n) in options) one(k, n, Modifier, ToggleButtonDefaults.shapesFor(ToggleButtonDefaults.size)) }
}
/** A value that is typed: the row shows it, a dialog changes it. `check` says what is wrong, or null. */
fun Rows.edit(icon: Int?, title: String, value: String, hint: String = "", number: Boolean = false, enabled: Boolean = true, check: (String) -> String? = { null }, set: (String) -> Unit) = row { s ->
    var open by remember { mutableStateOf(false) }; if (open) Ask(title, value, hint, number, check, { open = false }) { open = false; set(it) }
    SegmentedListItem({ open = true }, s, enabled = enabled, colors = rowColors(), leadingContent = icon?.let { { Sign(it) } }, supportingContent = { Text(value.ifEmpty { hint.ifEmpty { "—" } }) }, trailingContent = { Sign(R.drawable.ic_edit, t(R.string.change)) }) { Text(title) } }

@Composable fun Ask(title: String, value: String, hint: String = "", number: Boolean = false, check: (String) -> String? = { null }, close: () -> Unit, done: (String) -> Unit) {
    var v by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(value, androidx.compose.ui.text.TextRange(0, value.length))) }; val wrong = check(v.text); val f = remember { FocusRequester() }; LaunchedEffect(Unit) { f.requestFocus() }
    AlertDialog(close, { Button({ done(v.text.trim()) }, shapes = ButtonDefaults.shapes(), enabled = wrong == null) { Text("OK") } }, dismissButton = { TextButton(close, shapes = ButtonDefaults.shapes()) { Text(t(R.string.cancel)) } }, title = { Text(title) },
        text = { OutlinedTextField(v, { v = it }, Modifier.fillMaxWidth().focusRequester(f), singleLine = true, placeholder = { Text(hint) }, isError = wrong != null, supportingText = wrong?.let { { Text(it) } }, shape = MaterialTheme.shapes.large, keyboardOptions = KeyboardOptions(keyboardType = if (number) KeyboardType.Number else KeyboardType.Text, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { if (wrong == null) done(v.text.trim()) }) })
}
@Composable fun Sure(title: String, text: String, yes: String, danger: Boolean = false, close: () -> Unit, done: () -> Unit) = AlertDialog(close, { Button({ close(); done() }, shapes = ButtonDefaults.shapes(), colors = if (danger) ButtonDefaults.buttonColors(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError) else ButtonDefaults.buttonColors()) { Text(yes) } }, dismissButton = { TextButton(close, shapes = ButtonDefaults.shapes()) { Text(t(R.string.cancel)) } }, title = { Text(title) }, text = { Text(text) }, icon = if (danger) { { Sign(R.drawable.ic_warning) } } else null)

/** Something is not there, or not possible right now. */
@Composable fun Nothing(icon: Int, title: String, below: String, action: (@Composable () -> Unit)? = null) = Surface(Modifier.fillMaxWidth(), RoundedCornerShape(36.dp), MaterialTheme.colorScheme.surfaceBright) { Column(Modifier.padding(24.dp), Arrangement.spacedBy(20.dp)) { Head(title, below, { Art(icon, 64.dp) }); action?.invoke() } }
/** The page gives way a little while the back gesture is held. */
fun Modifier.graphicsLayerPulled(p: () -> Float) = graphicsLayer { val k = p(); val s = 1f - .08f * k; scaleX = s; scaleY = s; if (k > 0f) { shape = RoundedCornerShape((32 * k).dp); clip = true } }
/** The arrow of a list, turned to where the page comes from. */
@Composable fun Modifier.turned() = rotate(if (LocalLayoutDirection.current == LayoutDirection.Rtl) 90f else -90f)
/** A round button with its name below; without `tap` only its picture. */
@Composable fun Quick(icon: Int, name: String, on: Boolean = false, size: Dp = 56.dp, tap: (() -> Unit)? = null) = Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) { val s = MaterialTheme.colorScheme; val m = Modifier.size(size); val back = if (on) s.primary else s.primaryContainer; val fore = if (on) s.onPrimary else s.onPrimaryContainer; val face = @Composable { Box(contentAlignment = Alignment.Center) { Sign(icon, name, Modifier.size(size * .46f)) } }
    if (tap != null) Surface(tap, m, shape = CircleShape, color = back, contentColor = fore, content = face) else Surface(m, CircleShape, back, fore, content = face); Text(name, style = MaterialTheme.typography.labelMedium, maxLines = 1) }
