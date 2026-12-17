package com.iamjarl.itschoppedyo

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.core.content.FileProvider
import com.iamjarl.design.DesignTokens
import com.iamjarl.design.DesignTokens.ColorToken
import com.iamjarl.itschoppedyo.core.Describe
import com.iamjarl.itschoppedyo.core.Edit
import com.iamjarl.itschoppedyo.core.FadeCurve
import com.iamjarl.itschoppedyo.core.OutputFormat
import com.iamjarl.itschoppedyo.core.Preset
import com.iamjarl.itschoppedyo.core.Presets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * "The panel": the app looks like a small piece of studio gear. A display that is always dark sits
 * on a panel of keys with LEDs and small printed group labels. Every colour is a design token
 * (iamjarl-design 1.38.0): the panel follows light and dark, the display always uses the dark
 * theme's colours. The same screens and words as the iOS app.
 */

/** The types the importer offers: WAV and AIFF only (the owner's decision for the first version). */
private val importTypes = arrayOf("audio/wav", "audio/x-wav", "audio/vnd.wave", "audio/wave", "audio/aiff", "audio/x-aiff")

/** The system's "save as" dialog, with the type and the suggested name chosen at launch. */
private object CreateAudioDocument : ActivityResultContract<Pair<String, String>, Uri?>() {
    override fun createIntent(context: Context, input: Pair<String, String>) =
        Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(input.first)
            .putExtra(Intent.EXTRA_TITLE, input.second)

    override fun parseResult(resultCode: Int, intent: Intent?): Uri? = intent?.data
}

// ---- The panel's colours and type

private object Panel {
    val key: Color @Composable get() = DesignTokens.Palette.Background.card
    val keyBorder: Color @Composable get() = DesignTokens.Palette.Border.default
    val rule: Color @Composable get() = DesignTokens.Palette.Border.subtle
    val ledOff: Color @Composable get() = DesignTokens.Palette.Border.default
    val displayBorder: Color @Composable get() = DesignTokens.adaptive(ColorToken.Dark.Background.app, ColorToken.Dark.Border.default)

    val display = ColorToken.Dark.Background.app
    val displayText = ColorToken.Dark.primary
    val displayText2 = ColorToken.Dark.Text.secondary
    val displayText3 = ColorToken.Dark.Text.tertiary
    val displayDim = ColorToken.Dark.primarySubtle
    val displayInk = ColorToken.Dark.onPrimary
    val playhead = ColorToken.Dark.Text.primary
}

private object Size {
    val xs = DesignTokens.Typography.Size.xs
    val sm = DesignTokens.Typography.Size.sm
    val base = DesignTokens.Typography.Size.base
    val lg = DesignTokens.Typography.Size.lg
    val xl = DesignTokens.Typography.Size.xl
    val xxl = DesignTokens.Typography.Size.xxl
}

private fun mono(size: TextUnit, tracking: Float = 0.06f) =
    TextStyle(fontFamily = FontFamily.Monospace, fontSize = size, letterSpacing = tracking.em)

private fun ui(size: TextUnit, weight: FontWeight = FontWeight.Normal) = TextStyle(fontSize = size, fontWeight = weight)

// ---- Root

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScreens(model: AppModel) {
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        when (model.importTarget) {
            AppModel.ImportTarget.CHAIN -> model.addToChain(uris)
            AppModel.ImportTarget.BATCH_FILES -> model.batch.addFiles(uris)
            AppModel.ImportTarget.FILE -> model.open(uris)
        }
    }
    val doImport = { model.importTarget = AppModel.ImportTarget.FILE; importer.launch(importTypes) }
    val doChainImport = { model.importTarget = AppModel.ImportTarget.CHAIN; importer.launch(importTypes) }

    when (model.screen) {
        Screen.START -> StartScreen(model, doImport)
        Screen.FILE -> FileScreen(model)
        Screen.EDIT -> EditScreen(model)
        Screen.SLICES -> SliceScreen(model)
        Screen.CHAIN -> ChainScreen(model, doChainImport)
        Screen.CUSTOM_PRESET -> CustomPresetScreen(model)
        Screen.RECORD -> RecordScreen(model)
        Screen.BATCH -> BatchScreen(model) { model.importTarget = AppModel.ImportTarget.BATCH_FILES; importer.launch(importTypes) }
        Screen.PRESETS -> PresetScreen(model)
        Screen.SAVED -> SavedScreen(model, doImport)
        Screen.SETTINGS -> SettingsScreen(model)
        Screen.SELF_TEST -> SelfTestScreen(model)
    }

    // Errors and a finished batch are read aloud with TalkBack, wherever they show.
    val batch = model.batch
    Announcer(
        model.error ?: model.chainError ?: batch.error ?: model.recorder.error
            ?: (model.store.status as? Store.Status.Failed)?.message
            ?: if (batch.finished) batchDoneLine(batch) else null,
    )

    if (model.pro != null || model.proFromSettings) {
        val feature = model.pro
        ModalBottomSheet(
            onDismissRequest = { model.pro = null; model.proFromSettings = false },
            // Opens straight to full height, never half open (as skipPartiallyExpanded did).
            sheetState = rememberBottomSheetState(
                initialValue = SheetValue.Hidden,
                enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
            ),
            containerColor = DesignTokens.Palette.Background.app,
        ) { ProSheet(model, feature) }
    }
}

// ---- Building blocks

/**
 * True at the largest font sizes (150 % and up in the system's settings). Keys then sit in fewer
 * columns and the bar under a screen stacks, as iOS does at the accessibility sizes.
 */
@Composable
private fun largeText() = LocalDensity.current.fontScale >= 1.5f

/** The keys in the bar under a screen: side by side, or one above the other at [largeText]. */
private class BarScope(private val row: RowScope?) {
    /** The key's share of the bar's width side by side; the whole width when stacked. */
    fun Modifier.share(weight: Float): Modifier = row?.run { this@share.weight(weight) } ?: this.fillMaxWidth()
}

/** A screen of the app: the panel background, a scrolling column, an optional bar at the bottom. */
@Composable
private fun PanelScreen(bottom: (@Composable BarScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val stacked = largeText()
    Scaffold(
        containerColor = DesignTokens.Palette.Background.app,
        contentColor = DesignTokens.Palette.Text.primary,
        bottomBar = {
            if (bottom != null) {
                // Above the system's navigation bar: three-button navigation is tall (seen on a
                // Galaxy), gesture navigation is a thin line.
                val bar = Modifier.fillMaxWidth().background(DesignTokens.Palette.Background.app)
                    .navigationBarsPadding()
                    .padding(horizontal = DesignTokens.Spacing.xl, vertical = DesignTokens.Spacing.sm)
                    .padding(bottom = DesignTokens.Spacing.sm)
                if (stacked) {
                    Column(bar, verticalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm)) { BarScope(null).bottom() }
                } else {
                    Row(bar, horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm)) { BarScope(this).bottom() }
                }
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = DesignTokens.Spacing.xl, vertical = DesignTokens.Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.lg),
            content = content,
        )
    }
}

/**
 * The small printed label over a group, with a line after it. The title is a heading on its own; a
 * trailing button (RESET, ALL, ADD, CLEAR) stays a button of its own for TalkBack.
 */
@Composable
private fun SilkLabel(title: String, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm),
    ) {
        OneLine(title, mono(Size.xs, 0.14f), DesignTokens.Palette.Text.tertiary, Modifier.semantics { heading() })
        Box(Modifier.weight(1f).height(1.dp).background(Panel.rule))
        trailing()
    }
}

/**
 * A short label on one line: it shrinks a little instead of breaking, like iOS's
 * minimumScaleFactor, and is cut with an ellipsis only past that.
 */
@Composable
private fun OneLine(text: String, style: TextStyle, color: Color = DesignTokens.Palette.Text.primary, modifier: Modifier = Modifier, minScale: Float = 0.75f) {
    BasicText(
        text, modifier, style.copy(color = color), maxLines = 1, overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = style.fontSize * minScale, maxFontSize = style.fontSize),
    )
}

/**
 * A line on the display with something at each end. When both do not fit, as at the largest font
 * sizes, the right one moves to the next line instead of being squeezed letter by letter.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DisplayLine(modifier: Modifier = Modifier, content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(
        modifier.fillMaxWidth(),
        horizontalArrangement = SpaceBetweenWithGap,
        verticalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.xs),
        itemVerticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * Space between, with at least a small gap: without it two values that just fit end up touching
 * ("0.00SEND 6.25S" on a narrow phone at large font sizes). FlowRow wraps on this spacing too.
 */
private val SpaceBetweenWithGap = object : Arrangement.Horizontal {
    override val spacing: Dp = DesignTokens.Spacing.sm
    override fun Density.arrange(totalSize: Int, sizes: IntArray, layoutDirection: LayoutDirection, outPositions: IntArray) =
        with(Arrangement.SpaceBetween) { arrange(totalSize, sizes, layoutDirection, outPositions) }
}

/** Keys in rows of [columns], each the same width; a short last row keeps that width. */
@Composable
private fun <T> KeyRows(items: List<T>, columns: Int, spacing: Dp = DesignTokens.Spacing.sm, key: @Composable RowScope.(T) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
        items.chunked(columns).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
                row.forEach { key(it) }
                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/**
 * Minus, a value and plus as one element for TalkBack, like iOS's adjustable: it reads the label
 * and the value, and adjusting it (as a slider: the volume keys, or TalkBack's adjust gesture) does
 * what plus or minus does. Null means that way is at its end. Its keys are not read on their own.
 *
 * It is a slider of three points to TalkBack, the middle one while both ways are open, so a step up
 * or down is one call to [up] or [down] whatever the value is; [value] is what is read.
 */
private fun Modifier.adjustable(label: String, value: String, up: (() -> Unit)?, down: (() -> Unit)?) =
    clearAndSetSemantics {
        contentDescription = label
        stateDescription = value
        progressBarRangeInfo = ProgressBarRangeInfo(if (down == null) 0f else if (up == null) 2f else 1f, 0f..2f, steps = 1)
        setProgress { target ->
            val now = if (down == null) 0f else if (up == null) 2f else 1f
            when {
                target > now && up != null -> { up(); true }
                target < now && down != null -> { down(); true }
                else -> false
            }
        }
    }

/**
 * Reads [message] aloud with TalkBack when it appears or changes, such as an error under a button
 * or a finished batch, like iOS's announcement. A live region of one point that holds the message
 * for a few seconds and is empty otherwise, so TalkBack does not stop on it while reading a screen.
 */
@Composable
private fun Announcer(message: String?) {
    var spoken by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(message) {
        if (message != null) {
            spoken = message
            delay(4000)
            spoken = null
        }
    }
    Box(Modifier.size(1.dp).semantics {
        liveRegion = LiveRegionMode.Polite
        spoken?.let { contentDescription = it }
    })
}

@Composable
private fun Led(on: Boolean, size: Dp = 10.dp) {
    val primary = DesignTokens.Palette.primary
    val off = Panel.ledOff
    Canvas(Modifier.size(size)) {
        if (on) {
            drawCircle(primary)
        } else {
            val w = 1.5.dp.toPx()
            drawCircle(off, radius = this.size.minDimension / 2 - w / 2, style = Stroke(w))
        }
    }
}

@Composable
private fun ProTag() {
    Text(
        "PRO", style = mono(Size.xs, 0.1f), color = DesignTokens.Palette.primary,
        modifier = Modifier.clip(CircleShape).background(DesignTokens.Palette.primarySubtle)
            .padding(horizontal = DesignTokens.Spacing.sm - 2.dp, vertical = 1.dp),
    )
}

/** A key on the panel. A selected key gets a primary border. */
@Composable
private fun Key(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    radius: Dp = DesignTokens.Radius.md,
    enabled: Boolean = true,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    Box(
        modifier.dimmedWhenDisabled(enabled).clip(shape).background(Panel.key)
            .border(if (selected) BorderStroke(2.dp, DesignTokens.Palette.primary) else BorderStroke(1.dp, Panel.keyBorder), shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected },
        content = content,
    )
}

/**
 * Dims the whole key or pad, background included, while it is disabled. Only added then: with an
 * alpha layer that went from 0.4 to 1 inside the key, its background and border were not drawn
 * again once it was enabled (seen on a Galaxy A17, Android 17).
 */
private fun Modifier.dimmedWhenDisabled(enabled: Boolean) =
    if (enabled) this else this.alpha(DesignTokens.Opacity.disabled)

/** The one big action on a screen: a pad in the primary colour. */
@Composable
private fun Pad(modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(DesignTokens.Radius.lg)
    Box(
        modifier.dimmedWhenDisabled(enabled).clip(shape).background(DesignTokens.Palette.primary)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        content = content,
    )
}

/**
 * The words on a key in the bar under a screen, in the middle. The pad's words wrap at the largest
 * font sizes rather than being cut; a side key's short word (Share, Off) stays on one line and
 * shrinks a little, as on iOS.
 */
@Composable
private fun BoxScope.BarLabel(text: String, primary: Boolean = true, big: Boolean = primary) {
    val style = if (big) ui(Size.lg, FontWeight.Bold) else ui(Size.base, FontWeight.SemiBold)
    val place = Modifier.align(Alignment.Center).padding(horizontal = DesignTokens.Spacing.md, vertical = DesignTokens.Spacing.sm)
    if (primary) {
        Text(text, style = style, color = DesignTokens.Palette.onPrimary, textAlign = TextAlign.Center, modifier = place)
    } else {
        OneLine(text, style, modifier = place, minScale = 0.7f)
    }
}

/** The display: always dark, values in the monospaced face. */
@Composable
private fun DisplayPanel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(DesignTokens.Radius.lg)
    Column(
        modifier.fillMaxWidth().clip(shape).background(Panel.display).border(1.dp, Panel.displayBorder, shape)
            .padding(DesignTokens.Spacing.md + 2.dp),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm),
        content = content,
    )
}

/** The top of a screen: a key to go back, a printed label and a title. */
@Composable
private fun PanelHeader(label: String, title: String, back: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.md)) {
        if (back != null) {
            Key(Modifier.size(44.dp).semantics { contentDescription = "Back" }, onClick = back) {
                ChevronIcon(Modifier.align(Alignment.Center))
            }
        }
        Column(Modifier.weight(1f)) {
            Text(label, style = mono(Size.xs, 0.14f), color = DesignTokens.Palette.Text.tertiary)
            Text(title, style = ui(Size.lg, FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * A Pro tool as a key: the Pro tag while Pro is locked, a tap opens the Pro sheet (or the tool's screen in a debug
 * build), and the LED is lit while the tool is in use on the file.
 */
@Composable
private fun ProKey(model: AppModel, feature: ProFeature, modifier: Modifier, minHeight: Dp, sub: String? = null) {
    Key(
        modifier.semantics { contentDescription = if (model.proUnlocked) feature.title else "${feature.title}, part of Pro" },
        radius = if (sub == null) DesignTokens.Radius.md else DesignTokens.Radius.lg - 2.dp,
        onClick = { model.openTool(feature) },
    ) {
        // At least minHeight, and taller when the text needs it (large font sizes).
        Column(
            Modifier.fillMaxWidth().heightIn(min = minHeight).padding(DesignTokens.Spacing.sm + 2.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Led(model.isActive(feature), if (sub == null) 8.dp else 10.dp)
                Spacer(Modifier.weight(1f))
                if (!model.proUnlocked) ProTag()
            }
            Column {
                OneLine(
                    feature.key, mono(if (sub == null) Size.xs else Size.sm, 0.08f),
                    if (sub == null) DesignTokens.Palette.Text.secondary else DesignTokens.Palette.Text.primary,
                )
                if (sub != null) OneLine(sub, ui(Size.xs), DesignTokens.Palette.Text.tertiary)
            }
        }
    }
}

@Composable
private fun ChevronIcon(modifier: Modifier) {
    val c = DesignTokens.Palette.Text.primary
    Canvas(modifier.size(20.dp)) {
        val s = 1.8.dp.toPx()
        drawLine(c, Offset(size.width * 0.62f, size.height * 0.2f), Offset(size.width * 0.33f, size.height * 0.5f), strokeWidth = s)
        drawLine(c, Offset(size.width * 0.33f, size.height * 0.5f), Offset(size.width * 0.62f, size.height * 0.8f), strokeWidth = s)
    }
}

@Composable
private fun SlidersIcon(modifier: Modifier) {
    val c = DesignTokens.Palette.Text.primary
    val bg = Panel.key
    Canvas(modifier.size(20.dp)) {
        val s = 1.8.dp.toPx()
        val r = 2.6.dp.toPx()
        listOf(0.25f to 0.35f, 0.5f to 0.65f, 0.75f to 0.3f).forEach { (y, x) ->
            drawLine(c, Offset(size.width * 0.1f, size.height * y), Offset(size.width * 0.9f, size.height * y), strokeWidth = s)
            drawCircle(bg, radius = r, center = Offset(size.width * x, size.height * y))
            drawCircle(c, radius = r, center = Offset(size.width * x, size.height * y), style = Stroke(s))
        }
    }
}

private fun Modifier.dashedBorder(color: Color, radius: Dp) = drawBehind {
    val r = radius.toPx()
    drawRoundRect(
        color, cornerRadius = CornerRadius(r, r),
        style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))),
    )
}

// ---- Start

@Composable
private fun StartScreen(model: AppModel, doImport: () -> Unit) {
    PanelScreen {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("SAMPLE PREP", style = mono(Size.xs, 0.14f), color = DesignTokens.Palette.Text.tertiary)
                Text("It's chopped, yo!", style = ui(Size.xl, FontWeight.Bold))
            }
            Key(Modifier.size(44.dp).semantics { contentDescription = "Settings" }, onClick = { model.push(Screen.SETTINGS) }) {
                SlidersIcon(Modifier.align(Alignment.Center))
            }
        }

        DisplayPanel {
            DisplayLine {
                Text("READY", style = mono(Size.xs), color = Panel.displayText)
                Text("WAV · AIFF IN", style = mono(Size.xs), color = Panel.displayText3)
            }
            Box(Modifier.padding(vertical = DesignTokens.Spacing.lg).fillMaxWidth().height(2.dp).background(Panel.displayDim))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm)) {
                Text("NO FILE", style = mono(Size.base), color = Panel.displayText)
                Box(Modifier.width(9.dp).height(16.dp).background(Panel.displayText))
            }
        }

        Pad(Modifier.fillMaxWidth().semantics { contentDescription = "Import a file" }, onClick = doImport) {
            Column(
                Modifier.padding(DesignTokens.Spacing.lg + 2.dp).fillMaxWidth().heightIn(min = 154.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(Modifier.size(12.dp).clip(CircleShape).background(DesignTokens.Palette.onPrimary))
                Column {
                    Text("Import a file", style = ui(Size.xl, FontWeight.Bold), color = DesignTokens.Palette.onPrimary)
                    Text(
                        "Turn a WAV or AIFF file into the format your sampler wants.", style = ui(Size.sm),
                        color = DesignTokens.Palette.onPrimary, modifier = Modifier.alpha(0.85f),
                    )
                }
            }
        }
        if (model.file == null) model.error?.let { Text(it, style = ui(Size.sm), color = DesignTokens.Palette.State.error) }

        SilkLabel("MORE")
        // Three in a row; one per row at the largest font sizes, where the words would not fit.
        val more = listOf(ProFeature.RECORD to "Record", ProFeature.BATCH to "A whole folder", ProFeature.CHAIN to "Sample chains")
        val large = largeText()
        KeyRows(more, if (large) 1 else 3, DesignTokens.Spacing.sm + 2.dp) { (feature, sub) ->
            ProKey(model, feature, Modifier.weight(1f), minHeight = if (large) 64.dp else 104.dp, sub = sub)
        }

        Text(
            "Everything happens on this phone.", style = ui(Size.xs), color = DesignTokens.Palette.Text.tertiary,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = DesignTokens.Spacing.lg),
        )
    }
}

// ---- File

@Composable
private fun FileScreen(model: AppModel) {
    val context = LocalContext.current
    val saver = rememberLauncherForActivityResult(CreateAudioDocument) { uri -> uri?.let { model.saveTo(it) } }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let { model.saveSlicesTo(it) } }
    val file = model.file
    val output = model.output
    val preset = model.preset
    val sliceCount = output?.slices?.size ?: 0

    PanelScreen(bottom = {
        Pad(Modifier.share(2f).heightIn(min = 64.dp), enabled = output != null, onClick = {
            when {
                output == null -> {}
                sliceCount > 0 -> folderPicker.launch(null)
                else -> saver.launch(model.exportMime to output.file.name)
            }
        }) {
            BarLabel(if (sliceCount > 0) "Save $sliceCount slices" else "Save to a folder")
        }
        Key(
            Modifier.share(1f).heightIn(min = 64.dp), radius = DesignTokens.Radius.lg, enabled = output != null,
            onClick = { output?.let { share(context, it) } },
        ) {
            BarLabel("Share", primary = false)
        }
    }) {
        PanelHeader("FILE", output?.file?.name ?: file?.name ?: "") { model.back() }

        DisplayPanel(Modifier.clearAndSetSemantics { contentDescription = displaySentence(model) }) {
            if (file != null) {
                DisplayLine {
                    Text(Describe.inLine(file.audio), style = mono(Size.xs), color = Panel.displayText)
                    Text(Describe.shortPeak(file.audio), style = mono(Size.xs), color = Panel.displayText)
                }
            }
            Box(Modifier.fillMaxWidth().height(84.dp), contentAlignment = Alignment.Center) {
                WaveformDisplay(output?.waveform ?: emptyList(), model.playing, sliceMarks(output)) { model.progress() }
                if (model.working) CircularProgressIndicator(color = Panel.displayText)
            }
            DisplayLine {
                if (output != null && preset != null) {
                    Text(
                        Describe.outLine(output.audio, preset.bits, preset.format), style = mono(Size.sm), color = Panel.displayInk,
                        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Panel.displayText)
                            .padding(horizontal = DesignTokens.Spacing.sm, vertical = 2.dp),
                    )
                    Text(Describe.shortDuration(output.audio.frameCount, output.audio.sampleRate), style = mono(Size.sm), color = Panel.displayText2)
                } else {
                    Text(" ", style = mono(Size.sm))
                }
            }
        }

        PlayResultKey(model)
        model.note?.let { Text(it, style = ui(Size.sm), color = DesignTokens.Palette.Text.tertiary) }
        model.error?.let { Text(it, style = ui(Size.sm), color = DesignTokens.Palette.State.error) }

        SilkLabel("FORMAT") {
            OneLine(
                "ALL ›", mono(Size.xs, 0.14f), DesignTokens.Palette.Text.secondary,
                Modifier.clickable(role = Role.Button) { model.push(Screen.PRESETS) }
                    .padding(vertical = DesignTokens.Spacing.md)
                    .semantics { contentDescription = "All presets" },
            )
        }
        PresetKeys(model)

        SilkLabel("EDIT")
        KeyRows(listOf(ProFeature.TRIM, ProFeature.FADE, ProFeature.NORMALIZE, ProFeature.SLICES), if (largeText()) 2 else 4) {
            ProKey(model, it, Modifier.weight(1f), minHeight = 56.dp)
        }
    }
}

/**
 * The file screen's display in words for TalkBack: "Input 44.1 kHz, stereo, 6.25 s, peak -4.4 dBFS.
 * Output 48 kHz, 16-bit, mono, WAV." The same sentence as iOS.
 */
private fun displaySentence(model: AppModel): String {
    val file = model.file ?: return "No file"
    var s = "Input ${Describe.summary(file.audio).replace(" · ", ", ")}, ${Describe.peak(file.audio)}."
    val o = model.output
    val p = model.preset
    if (o != null && p != null) {
        s += " Output ${Describe.rate(o.audio.sampleRate)}, ${p.bits}-bit, ${Describe.channels(o.audio.channels.size)}, ${if (p.format == OutputFormat.AIFF) "AIFF" else "WAV"}."
    } else if (model.working) {
        s += " Converting."
    }
    return s
}

/** The built-in presets as keys: four in a row, two at [largeText]. */
@Composable
private fun PresetKeys(model: AppModel) {
    KeyRows(model.presets, if (largeText()) 2 else 4) { p -> PresetKey(model, p, Modifier.weight(1f)) }
}

@Composable
private fun PresetKey(model: AppModel, preset: Preset, modifier: Modifier) {
    val on = preset.id == model.presetId
    Key(
        modifier.heightIn(min = 76.dp).semantics { contentDescription = preset.name }, selected = on,
        onClick = { model.choosePreset(preset.id) },
    ) {
        Column(Modifier.padding(DesignTokens.Spacing.sm).heightIn(min = 60.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Led(on)
            Column {
                Text(Describe.shortRate(preset.sampleRate), style = mono(Size.base, 0.02f))
                // Shrinks a little on narrow phones instead of losing a word, like iOS's minimumScaleFactor.
                BasicText(
                    "${preset.bits} · ${Describe.shortChannels(preset.channels)}",
                    style = mono(Size.xs, 0.02f).copy(color = DesignTokens.Palette.Text.tertiary),
                    maxLines = 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = Size.xs * 0.8f, maxFontSize = Size.xs),
                )
            }
        }
    }
}

/** Hands out the file, or every slice when slicing is on. */
private fun share(context: Context, output: Output) =
    shareFiles(context, if (output.slices.isEmpty()) listOf(output.file) else output.slices.map { it.file })

/** Hands out one file, or several. */
private fun shareFiles(context: Context, files: List<java.io.File>) {
    if (files.isEmpty()) return
    fun uri(f: java.io.File) = FileProvider.getUriForFile(context, "${context.packageName}.files", f)
    val type = AppModel.mimeFor(files[0].extension)
    val send = if (files.size == 1) {
        Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, uri(files[0]))
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).setType(type)
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(files.map { uri(it) }))
    }
    context.startActivity(Intent.createChooser(send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
}

/** Where the slices meet, as fractions of the result, for lines on the display. */
private fun sliceMarks(output: Output?): List<Float> {
    if (output == null || output.audio.frameCount == 0 || output.slices.size < 2) return emptyList()
    return output.slices.drop(1).map { it.start.toFloat() / output.audio.frameCount }
}

/**
 * The output's waveform on the display, with a playhead while it plays and a line where each slice
 * starts. Display only.
 */
@Composable
private fun WaveformDisplay(buckets: List<Pair<Float, Float>>, playing: Boolean, marks: List<Float> = emptyList(), progress: () -> Float) {
    var at by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing) {
        while (playing) {
            at = progress()
            delay(16)
        }
        at = 0f
    }
    Canvas(Modifier.fillMaxSize()) {
        val mid = size.height / 2
        if (buckets.isEmpty()) {
            drawLine(Panel.displayDim, Offset(0f, mid), Offset(size.width, mid), strokeWidth = 2.dp.toPx())
            return@Canvas
        }
        val w = size.width / buckets.size
        buckets.forEachIndexed { i, (lo, hi) ->
            val x = i * w + w / 2
            drawLine(Panel.displayText, Offset(x, mid - hi * mid), Offset(x, mid - lo * mid + 1f), strokeWidth = maxOf(1f, w * 0.6f))
        }
        marks.forEach { m ->
            drawLine(Panel.displayText3, Offset(size.width * m, 0f), Offset(size.width * m, size.height), strokeWidth = 1.dp.toPx())
        }
        if (playing) {
            val x = size.width * at
            drawLine(Panel.playhead, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx())
        }
    }
}

// ---- Presets

@Composable
private fun PresetScreen(model: AppModel) {
    PanelScreen {
        PanelHeader("FORMAT", "Presets") { model.back() }
        model.preset?.let { p ->
            DisplayPanel {
                Text("SELECTED", style = mono(Size.xs), color = Panel.displayText3)
                Text(p.name, style = mono(Size.lg, 0.02f), color = Panel.displayText)
                Text(
                    "${if (p.format == OutputFormat.AIFF) "AIFF" else "WAV"} · ${Describe.channelsLine(p.channels)}",
                    style = mono(Size.sm), color = Panel.displayText2,
                )
            }
        }
        SilkLabel("BUILT IN")
        Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm)) {
            model.presets.forEach { p ->
                val on = p.id == model.presetId
                Key(Modifier.fillMaxWidth(), selected = on, onClick = { model.choosePreset(p.id) }) {
                    Row(
                        Modifier.padding(horizontal = DesignTokens.Spacing.lg).heightIn(min = 60.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.md + 2.dp),
                    ) {
                        Led(on)
                        Text(p.name, style = mono(Size.base, 0.02f), modifier = Modifier.weight(1f))
                        Text(if (p.format == OutputFormat.AIFF) "AIFF" else "WAV", style = mono(Size.xs), color = DesignTokens.Palette.Text.tertiary)
                    }
                }
            }
        }
        Text(
            "Presets are named by format. Pick the one your sampler's manual asks for. Mono adds left and right together.",
            style = ui(Size.sm), color = DesignTokens.Palette.Text.tertiary,
        )

        SilkLabel("YOURS")
        model.userPresets.forEach { p ->
            val on = p.id == model.presetId
            Row(horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                Key(Modifier.weight(1f), selected = on, onClick = { model.choosePreset(p.id) }) {
                    Row(
                        Modifier.padding(horizontal = DesignTokens.Spacing.lg).heightIn(min = 60.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.md + 2.dp),
                    ) {
                        Led(on)
                        Text(p.name, style = mono(Size.sm, 0.02f), maxLines = 2, modifier = Modifier.weight(1f))
                    }
                }
                Key(Modifier.width(52.dp).height(60.dp).semantics { contentDescription = "Delete ${p.name}" }, onClick = { model.removeUserPreset(p.id) }) {
                    Text("✕", style = ui(Size.base), modifier = Modifier.align(Alignment.Center))
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).dashedBorder(Panel.keyBorder, DesignTokens.Radius.md)
                .clip(RoundedCornerShape(DesignTokens.Radius.md))
                .clickable(role = Role.Button) { model.openTool(ProFeature.CUSTOM_PRESET) }
                .padding(horizontal = DesignTokens.Spacing.lg)
                .semantics { contentDescription = if (model.proUnlocked) "Make your own preset" else "Make your own preset, part of Pro" },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.md + 2.dp),
        ) {
            Text("+", style = ui(Size.lg), color = DesignTokens.Palette.Text.secondary)
            Text("Make your own preset", style = ui(Size.base), color = DesignTokens.Palette.Text.secondary, modifier = Modifier.weight(1f))
            if (!model.proUnlocked) ProTag()
        }
    }
}

// ---- Saved

@Composable
private fun SavedScreen(model: AppModel, doImport: () -> Unit) {
    val context = LocalContext.current
    PanelScreen(bottom = {
        Pad(Modifier.share(2f).heightIn(min = 64.dp), onClick = { model.newFile(); doImport() }) {
            BarLabel("New file")
        }
        Key(
            Modifier.share(1f).heightIn(min = 64.dp), radius = DesignTokens.Radius.lg, enabled = model.savedShareFiles.isNotEmpty(),
            onClick = { shareFiles(context, model.savedShareFiles) },
        ) {
            BarLabel("Share", primary = false)
        }
    }) {
        PanelHeader("FILE", model.saved ?: "") { model.back() }
        DisplayPanel {
            DisplayLine {
                Text("WRITE", style = mono(Size.xs), color = Panel.displayText)
                Text("OK", style = mono(Size.xs), color = Panel.displayText3)
            }
            Spacer(Modifier.height(DesignTokens.Spacing.xxl))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.md)) {
                Box(Modifier.size(14.dp).clip(CircleShape).background(Panel.displayText))
                Text("SAVED", style = mono(Size.xxl), color = Panel.displayText)
            }
            Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Panel.displayText))
            Spacer(Modifier.height(DesignTokens.Spacing.xxl))
            model.saved?.let { Text(it, style = mono(Size.sm), color = Panel.displayText) }
            model.savedSummary?.let { Text(it, style = mono(Size.sm), color = Panel.displayText2) }
        }
        Text(
            if (model.savedCount > 1) "Put the files on your sampler the way its manual says: a card, USB or the maker's transfer app."
            else "Put the file on your sampler the way its manual says: a card, USB or the maker's transfer app.",
            style = ui(Size.sm), color = DesignTokens.Palette.Text.secondary,
        )
    }
}

// ---- Pro

@Composable
private fun ProSheet(model: AppModel, feature: ProFeature?) {
    val store = model.store
    val activity = LocalActivity.current
    val busy = store.status == Store.Status.Buying || store.status == Store.Status.Loading || store.status == Store.Status.Restoring
    LaunchedEffect(Unit) { store.loadProduct() }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = DesignTokens.Spacing.xl, vertical = DesignTokens.Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.lg),
    ) {
        Column {
            Text("UNLOCK", style = mono(Size.xs, 0.14f), color = DesignTokens.Palette.Text.tertiary)
            Text("Pro", style = ui(Size.xl, FontWeight.Bold), color = DesignTokens.Palette.Text.primary, modifier = Modifier.semantics { heading() })
        }
        DisplayPanel {
            if (feature != null) {
                Text("YOU TAPPED", style = mono(Size.xs), color = Panel.displayText3)
                Text(feature.key, style = mono(Size.lg), color = Panel.displayText)
            } else {
                Text("PRO", style = mono(Size.lg), color = Panel.displayText)
            }
            Text(
                if (store.ownsPro) "UNLOCKED · THANK YOU" else "ONE-TIME PURCHASE · NO SUBSCRIPTION",
                style = mono(Size.sm), color = Panel.displayText2,
            )
        }
        SilkLabel("PRO ADDS")
        ProFeature.entries.chunked(if (largeText()) 1 else 2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm)) {
                pair.forEach { f ->
                    val shape = RoundedCornerShape(DesignTokens.Radius.md)
                    Column(
                        Modifier.weight(1f).heightIn(min = 84.dp).clip(shape).background(Panel.key)
                            .border(if (f == feature) BorderStroke(2.dp, DesignTokens.Palette.primary) else BorderStroke(1.dp, Panel.keyBorder), shape)
                            .padding(DesignTokens.Spacing.sm + 2.dp),
                        verticalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.xs),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm)) {
                            Led(true, 8.dp)
                            Text(f.key, style = mono(Size.xs, 0.08f), color = DesignTokens.Palette.Text.primary)
                        }
                        Text(f.detail, style = ui(Size.xs), color = DesignTokens.Palette.Text.secondary)
                    }
                }
            }
        }
        if (store.ownsPro) {
            Pad(
                Modifier.fillMaxWidth().heightIn(min = 64.dp),
                onClick = {
                    model.pro = null
                    model.proFromSettings = false
                    if (feature != null) model.openTool(feature)
                },
            ) {
                BarLabel(if (feature == null) "Done" else "Open ${feature.key}")
            }
        } else {
            Pad(
                Modifier.fillMaxWidth().heightIn(min = 64.dp),
                enabled = !busy && store.hasProduct && activity != null,
                onClick = { activity?.let { store.buy(it) } },
            ) {
                if (store.status == Store.Status.Buying) {
                    CircularProgressIndicator(
                        color = DesignTokens.Palette.onPrimary, strokeWidth = 2.dp,
                        modifier = Modifier.size(24.dp).align(Alignment.Center),
                    )
                } else {
                    BarLabel(store.price?.let { "Buy Pro · $it" } ?: "Buy Pro")
                }
            }
            Text(
                "Restore purchase", style = ui(Size.base),
                color = if (busy) DesignTokens.Palette.Text.disabled else DesignTokens.Palette.Text.secondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .clickable(enabled = !busy, role = Role.Button) { store.restore() }
                    .padding(vertical = DesignTokens.Spacing.md),
            )
        }
        proStatusLine(store)?.let {
            Text(
                it, style = ui(Size.xs), color = DesignTokens.Palette.Text.tertiary,
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(DesignTokens.Spacing.xl))
    }
}

/** The small line under the keys: what is happening, or what went wrong, in plain words. */
private fun proStatusLine(store: Store): String? = when (val s = store.status) {
    Store.Status.Loading -> if (store.hasProduct) null else "Asking Google Play…"
    Store.Status.Restoring -> "Looking for a Pro purchase on this Google account…"
    Store.Status.Pending -> "Waiting for the payment. Pro opens when it goes through."
    is Store.Status.Failed -> s.message
    Store.Status.Idle, Store.Status.Buying ->
        if (store.ownsPro) null else "Paid once. Restore brings it back on a new phone with the same Google account."
}

// ---- Settings

@Composable
private fun SettingsScreen(model: AppModel) {
    val context = LocalContext.current
    PanelScreen {
        PanelHeader("SYSTEM", "Settings") { model.back() }

        SilkLabel("OUTPUT")
        Key(
            Modifier.fillMaxWidth().semantics { contentDescription = if (model.dither) "Dither, on" else "Dither, off" },
            selected = model.dither, onClick = { model.setDitherOn(!model.dither) },
        ) {
            Row(Modifier.padding(DesignTokens.Spacing.md + 2.dp), horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.md + 2.dp)) {
                Box(Modifier.padding(top = 4.dp)) { Led(model.dither) }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(if (model.dither) "DITHER ON" else "DITHER OFF", style = mono(Size.sm, 0.08f))
                    Text(
                        "A tiny amount of noise when the bit depth goes down, so quiet parts fade out smoothly. On is the usual choice.",
                        style = ui(Size.sm), color = DesignTokens.Palette.Text.tertiary,
                    )
                }
            }
        }

        SilkLabel("PRO")
        Key(Modifier.fillMaxWidth(), onClick = { model.proFromSettings = true }) {
            Row(
                Modifier.padding(horizontal = DesignTokens.Spacing.lg).heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.md + 2.dp),
            ) {
                Led(model.store.ownsPro)
                Text(if (model.store.ownsPro) "Pro, unlocked" else "Pro and restore purchase", style = ui(Size.base), modifier = Modifier.weight(1f))
                if (!model.store.ownsPro) ProTag()
            }
        }

        SilkLabel("ABOUT")
        val shape = RoundedCornerShape(DesignTokens.Radius.md)
        Column(Modifier.fillMaxWidth().clip(shape).background(Panel.key).border(1.dp, Panel.keyBorder, shape)) {
            Column(Modifier.padding(DesignTokens.Spacing.md + 2.dp), verticalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.xs)) {
                Text("Privacy", style = ui(Size.base, FontWeight.SemiBold))
                Text("Everything happens on this phone. No account, no ads, no tracking.", style = ui(Size.sm), color = DesignTokens.Palette.Text.secondary)
                if (Telemetry.dsn() != null) {
                    Text(
                        "If the app crashes, it sends an anonymous crash report so the bug can be fixed. Sample names and paths are left out.",
                        style = ui(Size.sm), color = DesignTokens.Palette.Text.secondary,
                    )
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Panel.rule))
            val uriHandler = LocalUriHandler.current
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { uriHandler.openUri(PRIVACY_POLICY_URL) }
                    .padding(horizontal = DesignTokens.Spacing.md + 2.dp).heightIn(min = 52.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Privacy policy", style = ui(Size.base, FontWeight.SemiBold), modifier = Modifier.weight(1f))
                Text("OPEN ›", style = mono(Size.xs, 0.08f), color = DesignTokens.Palette.Text.tertiary)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Panel.rule))
            Column(Modifier.padding(DesignTokens.Spacing.md + 2.dp), verticalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.xs)) {
                Text("Licenses", style = ui(Size.base, FontWeight.SemiBold))
                Text(
                    "Resampling uses libsamplerate 0.2.2 by Erik de Castro Lopo, under the BSD 2-Clause license.",
                    style = ui(Size.sm), color = DesignTokens.Palette.Text.secondary,
                )
            }
            if (model.hasSelfTest) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Panel.rule))
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { model.push(Screen.SELF_TEST) }
                        .padding(horizontal = DesignTokens.Spacing.md + 2.dp).heightIn(min = 52.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Self-test", style = ui(Size.base, FontWeight.SemiBold), modifier = Modifier.weight(1f))
                    Text("RUN ›", style = mono(Size.xs, 0.08f), color = DesignTokens.Palette.Text.tertiary)
                }
            }
        }

        val version = context.packageManager.getPackageInfo(context.packageName, 0)
            .let { "VERSION ${it.versionName} (${it.longVersionCode}) · IAMJARL" }
        Text(
            version, style = mono(Size.xs, 0.1f), color = DesignTokens.Palette.Text.tertiary,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = DesignTokens.Spacing.lg),
        )
    }
}

/** The privacy policy on the app's site (docs/privacy.html), the same address as on iOS. */
private const val PRIVACY_POLICY_URL = "https://itschoppedyo.iamjarl.com/privacy.html"

// ---- Self-test

@Composable
private fun SelfTestScreen(model: AppModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var running by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<Triple<String, Boolean, List<String>>?>(null) }
    PanelScreen {
        PanelHeader("SYSTEM", "Self-test") { model.back() }
        DisplayPanel {
            val r = result
            Text(
                if (running) "RUNNING" else if (r == null) "READY" else if (r.second) "PASS" else "FAIL",
                style = mono(Size.lg), color = Panel.displayText,
            )
            r?.let { (line, _, problems) ->
                Text(line, style = mono(Size.sm), color = Panel.displayText2)
                problems.forEach { Text(it, style = mono(Size.xs), color = Panel.displayText2) }
            }
        }
        Key(Modifier.fillMaxWidth(), selected = running, enabled = !running, onClick = {
            running = true
            result = null
            scope.launch {
                result = withContext(Dispatchers.Default) { model.runSelfTest(context.assets) }
                running = false
            }
        }) {
            Row(
                Modifier.padding(horizontal = DesignTokens.Spacing.lg).heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.md),
            ) {
                Led(running)
                Text(if (running) "RUNNING…" else "RUN THE SELF-TEST", style = mono(Size.sm, 0.08f))
            }
        }
        Text(
            "Converts every test file on this phone and checks that each result is exactly what the reference gives, byte for byte.",
            style = ui(Size.sm), color = DesignTokens.Palette.Text.tertiary,
        )
    }
}

// ---- Edit (Pro)

/**
 * Pro: trim, fade and normalize on the open file. Reached from the EDIT keys on the file screen
 * (only in debug builds until purchases exist). Every change runs the file again, so PLAY on the
 * file screen plays the edited result. The same screen and words as EditView on iOS.
 */
/** PLAY or STOP for the processed result, on the file screen and the edit screen. */
@Composable
private fun PlayResultKey(model: AppModel) {
    Key(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .semantics { contentDescription = if (model.playing) "Stop the result" else "Play the result" },
        selected = model.playing, radius = DesignTokens.Radius.lg - 2.dp,
        enabled = model.output != null, onClick = { model.togglePlay() },
    ) {
        Row(
            Modifier.padding(horizontal = DesignTokens.Spacing.md + 2.dp).heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm + 2.dp),
        ) {
            Led(model.playing)
            Text(if (model.playing) "■" else "▶", style = ui(Size.base))
            Text(if (model.playing) "STOP" else "PLAY", style = mono(Size.sm, 0.08f))
            Text("the result", style = ui(Size.xs), color = DesignTokens.Palette.Text.tertiary)
        }
    }
}

@Composable
private fun EditScreen(model: AppModel) {
    val file = model.file
    DisposableEffect(Unit) { onDispose { model.stop() } }
    PanelScreen(bottom = {
        Pad(Modifier.share(2f).heightIn(min = 64.dp), onClick = { model.back() }) {
            BarLabel("Done")
        }
        Key(
            Modifier.share(1f).heightIn(min = 64.dp), radius = DesignTokens.Radius.lg, enabled = !model.edit.isEmpty,
            onClick = { model.updateEdit(Edit()) },
        ) {
            BarLabel("Reset all", primary = false)
        }
    }) {
        PanelHeader("EDIT", file?.name ?: "") { model.back() }
        if (file != null) Editor(model, file)
    }
}

@Composable
private fun Editor(model: AppModel, file: LoadedFile) {
    val n = file.audio.frameCount
    val rate = file.audio.sampleRate
    val edit = model.edit
    // While a finger moves a trim handle; written to the model when it lifts, so the file is
    // processed once per drag, not once per movement.
    var liveStart by remember(file) { mutableStateOf<Int?>(null) }
    var liveEnd by remember(file) { mutableStateOf<Int?>(null) }
    val start = liveStart ?: edit.trimStart
    val end = liveEnd ?: edit.trimEnd ?: n
    val current by rememberUpdatedState(start to end)

    // One TalkBack step for a trim handle: 50 ms, more than the snap radius, so a step always moves.
    val step = maxOf(rate / 20, 1)
    DisplayPanel {
        // Read by the trim handles below, not here.
        DisplayLine(Modifier.clearAndSetSemantics {}) {
            Text("START ${Describe.shortDuration(start, rate)}", style = mono(Size.xs), color = Panel.displayText)
            Text("END ${Describe.shortDuration(end, rate)}", style = mono(Size.xs), color = Panel.displayText)
        }
        Box(
            Modifier.fillMaxWidth().height(120.dp)
                .pointerInput(file) {
                    // Moves the nearer trim handle, snapped to a zero crossing within 10 ms.
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        val w = size.width.coerceAtLeast(1).toDouble()
                        fun frame(x: Float) = ((x / w).coerceIn(0.0, 1.0) * n).roundToInt()
                        val (s0, e0) = current
                        val f0 = frame(down.position.x)
                        val moveStart = abs(f0 - s0) <= abs(f0 - e0)
                        fun move(x: Float) {
                            val f = Edit.snap(file.audio, frame(x), rate / 100)
                            if (moveStart) liveStart = minOf(f, (liveEnd ?: e0) - 1) else liveEnd = maxOf(f, (liveStart ?: s0) + 1)
                        }
                        move(down.position.x)
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            // The lift has the last position too: a fast drag (or a busy phone)
                            // can deliver the end of the movement only there.
                            move(change.position.x)
                            change.consume()
                            if (!change.pressed) break
                        }
                        var e = model.edit
                        liveStart?.let { e = e.copy(trimStart = maxOf(it, 0)) }
                        liveEnd?.let { e = e.copy(trimEnd = if (it >= n) null else it) }
                        liveStart = null
                        liveEnd = null
                        model.updateEdit(e)
                    }
                },
        ) {
            TrimDisplay(
                file.waveform, n, start, end, Edit.msToFrames(edit.fadeInMs, rate), Edit.msToFrames(edit.fadeOutMs, rate), edit.curve,
                Modifier.fillMaxSize(),
            )
            // The handles for TalkBack, over the left and right half of the display: adjusting one
            // moves it by a step, snapped like a drag. They take no touches, so a drag still works.
            Row(Modifier.fillMaxSize()) {
                Box(
                    Modifier.weight(1f).fillMaxHeight().adjustable(
                        "Trim start", Describe.duration(start, rate),
                        up = if (start < end - step) ({ moveTrim(model, file, start + step, end) }) else null,
                        down = if (start > 0) ({ moveTrim(model, file, maxOf(start - step, 0), end) }) else null,
                    ),
                )
                Box(
                    Modifier.weight(1f).fillMaxHeight().adjustable(
                        "Trim end", Describe.duration(end, rate),
                        up = if (end < n) ({ moveTrim(model, file, start, minOf(end + step, n)) }) else null,
                        down = if (end > start + step) ({ moveTrim(model, file, start, end - step) }) else null,
                    ),
                )
            }
        }
        DisplayLine(Modifier.clearAndSetSemantics {
            contentDescription = "Length ${Describe.duration(maxOf(end - start, 0), rate)}, normalize ${edit.normalizeDb?.let { Edit.dbLabel(it) } ?: "off"}"
        }) {
            Text("LEN ${Describe.shortDuration(maxOf(end - start, 0), rate)}", style = mono(Size.xs), color = Panel.displayText2)
            Text(edit.normalizeDb?.let { "NORM ${Edit.dbLabel(it)}" } ?: "NORM OFF", style = mono(Size.xs), color = Panel.displayText2)
        }
    }
    PlayResultKey(model)

    SilkLabel("TRIM") {
        Text(
            "RESET", style = mono(Size.xs, 0.14f),
            color = if (edit.isTrimmed) DesignTokens.Palette.Text.secondary else DesignTokens.Palette.Text.disabled,
            modifier = Modifier.clickable(enabled = edit.isTrimmed, role = Role.Button) {
                model.updateEdit(model.edit.copy(trimStart = 0, trimEnd = null))
            }.padding(vertical = DesignTokens.Spacing.md).semantics { contentDescription = "Reset trim" },
        )
    }
    Text(
        "Drag the start or the end on the display. It snaps to the nearest zero crossing.",
        style = ui(Size.sm), color = DesignTokens.Palette.Text.tertiary,
        modifier = Modifier.semantics {
            contentDescription = "Drag the start or the end on the display, or with TalkBack adjust Trim start or Trim end. It snaps to the nearest zero crossing."
        },
    )

    SilkLabel("FADE")
    FadeStepper("IN", edit.fadeInMs) { model.updateEdit(model.edit.copy(fadeInMs = it)) }
    FadeStepper("OUT", edit.fadeOutMs) { model.updateEdit(model.edit.copy(fadeOutMs = it)) }
    Row(horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm)) {
        listOf("LINEAR" to FadeCurve.LINEAR, "EQUAL POWER" to FadeCurve.EQUAL_POWER).forEach { (title, curve) ->
            val on = edit.curve == curve
            Key(Modifier.weight(1f).heightIn(min = 48.dp), selected = on, onClick = { model.updateEdit(model.edit.copy(curve = curve)) }) {
                Row(
                    Modifier.padding(horizontal = DesignTokens.Spacing.md).heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm),
                ) {
                    Led(on, 8.dp)
                    Text(title, style = mono(Size.xs, 0.08f))
                }
            }
        }
    }

    SilkLabel("NORMALIZE")
    // Four in a row, two at large font sizes, so "-0.1" is not broken across lines.
    KeyRows(listOf<Double?>(null) + Edit.normalizeSteps, if (largeText()) 2 else 4) { db ->
        val on = edit.normalizeDb == db
        Key(
            Modifier.weight(1f).heightIn(min = 56.dp).semantics { contentDescription = db?.let { "${Edit.dbLabel(it)} dBFS" } ?: "Off" },
            selected = on, onClick = { model.updateEdit(model.edit.copy(normalizeDb = db)) },
        ) {
            Column(Modifier.padding(DesignTokens.Spacing.sm), verticalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.xs)) {
                Led(on, 8.dp)
                OneLine(db?.let { Edit.dbLabel(it) } ?: "OFF", mono(Size.sm, 0.02f))
            }
        }
    }
    Text("Sets the loudest sample to this level, in dBFS.", style = ui(Size.sm), color = DesignTokens.Palette.Text.tertiary)
}

/** Moves the trim the way a drag ends: snapped to a zero crossing, start before end. The same as iOS. */
private fun moveTrim(model: AppModel, file: LoadedFile, start: Int, end: Int) {
    val n = file.audio.frameCount
    val radius = file.audio.sampleRate / 100
    val s = Edit.snap(file.audio, start, radius)
    val x = if (end >= n) n else Edit.snap(file.audio, end, radius)
    if (s >= x) return
    model.updateEdit(model.edit.copy(trimStart = maxOf(s, 0), trimEnd = if (x >= n) null else x))
}

/** A fade length: minus, the value, plus, through [Edit.fadeSteps]. One adjustable element for TalkBack. */
@Composable
private fun FadeStepper(label: String, ms: Int, set: (Int) -> Unit) {
    val steps = Edit.fadeSteps
    val i = steps.indexOf(ms).coerceAtLeast(0)
    Row(
        Modifier.adjustable(
            "Fade ${label.lowercase()}", if (ms == 0) "Off" else "$ms milliseconds",
            up = if (i < steps.lastIndex) ({ set(steps[i + 1]) }) else null,
            down = if (i > 0) ({ set(steps[i - 1]) }) else null,
        ),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm),
    ) {
        // 40 dp, grown with the font size, so IN and OUT line up and OUT is not broken at large sizes.
        Text(
            label, style = mono(Size.xs, 0.14f), color = DesignTokens.Palette.Text.tertiary, maxLines = 1, softWrap = false,
            modifier = Modifier.width(40.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)),
        )
        Key(
            Modifier.width(56.dp).height(48.dp).semantics { contentDescription = "Shorter fade ${label.lowercase()}" },
            enabled = i > 0, onClick = { set(steps[i - 1]) },
        ) { Text("−", style = ui(Size.lg), modifier = Modifier.align(Alignment.Center)) }
        Text(
            Edit.msLabel(ms), style = mono(Size.base), textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
            color = if (ms == 0) DesignTokens.Palette.Text.tertiary else DesignTokens.Palette.Text.primary,
        )
        Key(
            Modifier.width(56.dp).height(48.dp).semantics { contentDescription = "Longer fade ${label.lowercase()}" },
            enabled = i < steps.lastIndex, onClick = { set(steps[i + 1]) },
        ) { Text("+", style = ui(Size.lg), modifier = Modifier.align(Alignment.Center)) }
    }
}

/**
 * The input's waveform with the trimmed part dimmed, the fades drawn over it and a handle at each
 * end. Display only.
 */
@Composable
private fun TrimDisplay(
    buckets: List<Pair<Float, Float>>, frames: Int, start: Int, end: Int, fadeIn: Int, fadeOut: Int, curve: FadeCurve,
    modifier: Modifier,
) {
    Canvas(modifier) {
        val mid = size.height / 2
        if (buckets.isEmpty() || frames <= 0) {
            drawLine(Panel.displayDim, Offset(0f, mid), Offset(size.width, mid), strokeWidth = 2.dp.toPx())
            return@Canvas
        }
        fun x(f: Int) = size.width * f.toFloat() / frames
        val w = size.width / buckets.size
        buckets.forEachIndexed { i, (lo, hi) ->
            val f = (i.toLong() * frames / buckets.size).toInt()
            val bx = i * w + w / 2
            val color = if (f in start until end) Panel.displayText else Panel.displayDim
            drawLine(color, Offset(bx, mid - hi * mid), Offset(bx, mid - lo * mid + 1f), strokeWidth = maxOf(1f, w * 0.6f))
        }

        // The fades as gain curves: bottom is silent, top is full level.
        val len = maxOf(end - start, 0)
        fun gain(t: Double) = if (curve == FadeCurve.EQUAL_POWER) sqrt(t) else t
        fun ramp(from: Int, n: Int, rising: Boolean) {
            if (n <= 0) return
            val path = Path()
            for (k in 0..24) {
                val t = k / 24.0
                val g = gain(if (rising) t else 1 - t)
                val px = x(from) + (x(from + n) - x(from)) * t.toFloat()
                val py = size.height - g.toFloat() * size.height
                if (k == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            drawPath(path, Panel.playhead, style = Stroke(1.5.dp.toPx()))
        }
        ramp(start, minOf(fadeIn, len), true)
        ramp(end - minOf(fadeOut, len), minOf(fadeOut, len), false)

        // The handles.
        listOf(start, end).forEach { f ->
            val hx = x(f).coerceIn(1f, size.width - 1f)
            drawLine(Panel.playhead, Offset(hx, 0f), Offset(hx, size.height), strokeWidth = 2.dp.toPx())
            drawRoundRect(
                Panel.playhead, topLeft = Offset(hx - 5.dp.toPx(), 0f),
                size = androidx.compose.ui.geometry.Size(10.dp.toPx(), 14.dp.toPx()), cornerRadius = CornerRadius(2.dp.toPx()),
            )
        }
    }
}

// ---- Slices (Pro)

/**
 * Pro: cut the result into equal slices (spec section 9), after trim, fades and normalize. Reached
 * from the SLICE key on the file screen (only in debug builds until purchases exist). Save on the
 * file screen then writes a folder of numbered files, and Share hands out all of them. The same
 * screen and words as SliceView on iOS.
 */
@Composable
private fun SliceScreen(model: AppModel) {
    val output = model.output
    val count = model.sliceCount
    PanelScreen(bottom = {
        Pad(Modifier.share(2f).heightIn(min = 64.dp), onClick = { model.stop(); model.back() }) {
            BarLabel("Done")
        }
        Key(
            Modifier.share(1f).heightIn(min = 64.dp), radius = DesignTokens.Radius.lg, enabled = count != null,
            onClick = { model.stop(); model.updateSlices(null) },
        ) {
            BarLabel("Off", primary = false)
        }
    }) {
        PanelHeader("SLICE", model.file?.name ?: "") { model.stop(); model.back() }

        DisplayPanel {
            DisplayLine {
                Text(count?.let { "SLICES $it" } ?: "SLICES OFF", style = mono(Size.xs), color = Panel.displayText)
                val first = output?.slices?.firstOrNull()
                if (output != null && first != null) {
                    Text("EACH ${Describe.shortDuration(first.end - first.start, output.audio.sampleRate)}", style = mono(Size.xs), color = Panel.displayText)
                }
            }
            val playingSlice = model.playingSlice
            Box(
                Modifier.fillMaxWidth().height(120.dp)
                    // Each slice is an action for TalkBack ("Play slice 3"), in its actions menu.
                    .clearAndSetSemantics {
                        contentDescription = count?.let { "$it slices" } ?: "Slicing off"
                        customActions = output?.slices?.indices?.map { k ->
                            CustomAccessibilityAction("Play slice ${k + 1}") { model.playSlice(k); true }
                        } ?: emptyList()
                    }
                    .pointerInput(output) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                            val o = output ?: return@awaitEachGesture
                            if (o.slices.isEmpty() || o.audio.frameCount == 0) return@awaitEachGesture
                            val f = ((up.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f) * o.audio.frameCount).toInt()
                            val k = o.slices.indexOfFirst { f >= it.start && f < it.end }.let { if (it < 0) o.slices.lastIndex else it }
                            down.consume()
                            model.playSlice(k)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (output != null && playingSlice != null && playingSlice in output.slices.indices && output.audio.frameCount > 0) {
                    val sl = output.slices[playingSlice]
                    Canvas(Modifier.fillMaxSize()) {
                        val x0 = size.width * sl.start / output.audio.frameCount
                        val x1 = size.width * sl.end / output.audio.frameCount
                        drawRect(Panel.displayDim, topLeft = Offset(x0, 0f), size = androidx.compose.ui.geometry.Size(x1 - x0, size.height))
                    }
                }
                WaveformDisplay(output?.waveform ?: emptyList(), model.playing, sliceMarks(output)) { model.progress() }
                if (model.working) CircularProgressIndicator(color = Panel.displayText)
            }
            val first = output?.slices?.firstOrNull()
            val last = output?.slices?.lastOrNull()
            Text(
                when {
                    playingSlice != null -> "PLAYING ${if (playingSlice + 1 < 10) "0" else ""}${playingSlice + 1}"
                    first != null && last != null -> "${first.file.name} … ${last.file.name}".uppercase()
                    count == null -> "ONE FILE"
                    else -> " "
                },
                style = mono(Size.xs), color = Panel.displayText2,
            )
        }

        SilkLabel("SLICES")
        val steps: List<Int?> = listOf<Int?>(null) + Edit.sliceSteps
        val i = steps.indexOf(count).coerceAtLeast(0)
        Row(
            Modifier.adjustable(
                "Slices", count?.toString() ?: "Off",
                up = if (i < steps.lastIndex) ({ model.stop(); model.updateSlices(steps[i + 1]) }) else null,
                down = if (i > 0) ({ model.stop(); model.updateSlices(steps[i - 1]) }) else null,
            ),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm),
        ) {
            Key(
                Modifier.size(56.dp).semantics { contentDescription = "Fewer slices" },
                enabled = i > 0, onClick = { model.stop(); model.updateSlices(steps[i - 1]) },
            ) { Text("−", style = ui(Size.lg), modifier = Modifier.align(Alignment.Center)) }
            Text(
                count?.toString() ?: "OFF", style = mono(Size.xl), textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                color = if (count == null) DesignTokens.Palette.Text.tertiary else DesignTokens.Palette.Text.primary,
            )
            Key(
                Modifier.size(56.dp).semantics { contentDescription = "More slices" },
                enabled = i < steps.lastIndex, onClick = { model.stop(); model.updateSlices(steps[i + 1]) },
            ) { Text("+", style = ui(Size.lg), modifier = Modifier.align(Alignment.Center)) }
        }
        Text(
            "Cuts the result into equal parts after trim, fade and normalize. Save writes them into one folder as numbered files.",
            style = ui(Size.sm), color = DesignTokens.Palette.Text.tertiary,
        )
        model.error?.let { Text(it, style = ui(Size.sm), color = DesignTokens.Palette.State.error) }
    }
}

// ---- Chain (Pro)

/**
 * Pro: a sample chain (spec section 10). Several files in order, each in its own slot as long as the
 * longest file and filled with silence, joined into one file for samplers that slice evenly. Reached
 * from the CHAIN key on the start screen (only in debug builds until purchases exist). Uses the
 * preset only: trim, fades and normalize belong to the file screen. The same screen and words as
 * ChainView on iOS.
 */
@Composable
private fun ChainScreen(model: AppModel, doChainImport: () -> Unit) {
    val context = LocalContext.current
    val saver = rememberLauncherForActivityResult(CreateAudioDocument) { uri -> uri?.let { model.saveChainTo(it) } }
    val output = model.chainOutput
    val preset = model.preset
    val playingChain = model.playing && model.playingChain
    val slots = model.chainSlotCount

    PanelScreen(bottom = {
        Pad(Modifier.share(2f).heightIn(min = 64.dp), enabled = output != null, onClick = {
            if (output != null) saver.launch(model.exportMime to output.file.name)
        }) {
            BarLabel("Save chain")
        }
        Key(
            Modifier.share(1f).heightIn(min = 64.dp), radius = DesignTokens.Radius.lg, enabled = output != null,
            onClick = { output?.let { shareFiles(context, listOf(it.file)) } },
        ) {
            BarLabel("Share", primary = false)
        }
    }) {
        PanelHeader("CHAIN", "Sample chain") { model.stop(); model.back() }

        DisplayPanel {
            DisplayLine {
                Text("FILES ${model.chainFiles.size} · SLOTS $slots", style = mono(Size.xs), color = Panel.displayText)
                if (output != null && slots > 0) {
                    Text(
                        "EACH ${Describe.shortDuration(output.audio.frameCount / slots, output.audio.sampleRate)}",
                        style = mono(Size.xs), color = Panel.displayText,
                    )
                }
            }
            val marks = if (output != null && slots > 1) (1 until slots).map { it.toFloat() / slots } else emptyList()
            val playingSlot = if (model.playingChain) model.playingSlice else null
            Box(
                Modifier.fillMaxWidth().height(100.dp)
                    // Each slot is an action for TalkBack ("Play slot 2, Snare"), in its actions menu.
                    .clearAndSetSemantics {
                        contentDescription = "${model.chainFiles.size} files in $slots slots"
                        customActions = output?.slices?.indices?.map { k ->
                            val name = model.chainFiles.getOrNull(k)?.name
                            CustomAccessibilityAction("Play slot ${k + 1}" + (name?.let { ", $it" } ?: "")) { model.playSlot(k); true }
                        } ?: emptyList()
                    }
                    .pointerInput(output, slots) {
                        awaitEachGesture {
                            awaitFirstDown()
                            val up = waitForUpOrCancellation() ?: return@awaitEachGesture
                            val o = output ?: return@awaitEachGesture
                            if (slots <= 0) return@awaitEachGesture
                            val slot = ((up.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 0.999999f) * slots).toInt()
                            if (slot in o.slices.indices) model.playSlot(slot)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (output != null && playingSlot != null && playingSlot in output.slices.indices && output.audio.frameCount > 0) {
                    val sl = output.slices[playingSlot]
                    Canvas(Modifier.fillMaxSize()) {
                        val x0 = size.width * sl.start / output.audio.frameCount
                        val x1 = size.width * sl.end / output.audio.frameCount
                        drawRect(Panel.displayDim, topLeft = Offset(x0, 0f), size = androidx.compose.ui.geometry.Size(x1 - x0, size.height))
                    }
                }
                WaveformDisplay(output?.waveform ?: emptyList(), playingChain, marks) { model.progress() }
                if (model.chainWorking) CircularProgressIndicator(color = Panel.displayText)
            }
            DisplayLine {
                if (output != null && preset != null) {
                    Text(
                        Describe.outLine(output.audio, preset.bits, preset.format), style = mono(Size.sm), color = Panel.displayInk,
                        modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Panel.displayText)
                            .padding(horizontal = DesignTokens.Spacing.sm, vertical = 2.dp),
                    )
                    Text(Describe.shortDuration(output.audio.frameCount, output.audio.sampleRate), style = mono(Size.sm), color = Panel.displayText2)
                } else {
                    Text(if (model.chainFiles.isEmpty()) "NO FILES" else " ", style = mono(Size.sm), color = Panel.displayText2)
                }
            }
        }

        Key(
            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .semantics { contentDescription = if (playingChain) "Stop the chain" else "Play the chain" },
            selected = playingChain, radius = DesignTokens.Radius.lg - 2.dp,
            enabled = output != null, onClick = { model.toggleChainPlay() },
        ) {
            Row(
                Modifier.padding(horizontal = DesignTokens.Spacing.md + 2.dp).heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm + 2.dp),
            ) {
                Led(playingChain && model.playingSlice == null)
                Text(if (playingChain) "■" else "▶", style = ui(Size.base))
                Text(if (playingChain) "STOP" else "PLAY", style = mono(Size.sm, 0.08f))
                Text("the chain", style = ui(Size.xs), color = DesignTokens.Palette.Text.tertiary)
            }
        }
        model.chainError?.let { Text(it, style = ui(Size.sm), color = DesignTokens.Palette.State.error) }

        SilkLabel("FILES") {
            OneLine(
                "ADD +", mono(Size.xs, 0.14f), DesignTokens.Palette.Text.secondary,
                Modifier.clickable(role = Role.Button) { doChainImport() }
                    .padding(vertical = DesignTokens.Spacing.md)
                    .semantics { contentDescription = "Add files" },
            )
        }
        if (model.chainFiles.isEmpty()) {
            Key(Modifier.fillMaxWidth().heightIn(min = 56.dp).semantics { contentDescription = "Add files" }, onClick = doChainImport) {
                Text("ADD FILES", style = mono(Size.sm, 0.08f), modifier = Modifier.align(Alignment.CenterStart).padding(horizontal = DesignTokens.Spacing.md))
            }
            Text("Add the files to join. Each one gets its own slot, in the order shown.", style = ui(Size.sm), color = DesignTokens.Palette.Text.tertiary)
        }
        model.chainFiles.forEachIndexed { i, f -> ChainRow(model, i, f) }

        SilkLabel("SLOTS")
        val steps = Edit.chainSlotSteps(model.chainFiles.size)
        val i = steps.indexOf(slots).coerceAtLeast(0)
        Row(
            Modifier.adjustable(
                "Slots", if (steps.isEmpty()) "No files" else "$slots",
                up = if (steps.isNotEmpty() && i < steps.lastIndex) ({ model.updateChainSlots(steps[i + 1]) }) else null,
                down = if (steps.isNotEmpty() && i > 0) ({ model.updateChainSlots(steps[i - 1]) }) else null,
            ),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm),
        ) {
            Key(
                Modifier.size(56.dp).semantics { contentDescription = "Fewer slots" },
                enabled = steps.isNotEmpty() && i > 0, onClick = { model.updateChainSlots(steps[i - 1]) },
            ) { Text("−", style = ui(Size.lg), modifier = Modifier.align(Alignment.Center)) }
            Text(if (steps.isEmpty()) "–" else "$slots", style = mono(Size.xl), textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Key(
                Modifier.size(56.dp).semantics { contentDescription = "More slots" },
                enabled = steps.isNotEmpty() && i < steps.lastIndex, onClick = { model.updateChainSlots(steps[i + 1]) },
            ) { Text("+", style = ui(Size.lg), modifier = Modifier.align(Alignment.Center)) }
        }
        Text(
            "Each slot is as long as the longest file; shorter files are followed by silence. Slice the chain on the sampler into as many equal parts as there are slots.",
            style = ui(Size.sm), color = DesignTokens.Palette.Text.tertiary,
        )

        SilkLabel("FORMAT")
        PresetKeys(model)
    }
}

/** One file in the chain: its number, name and format, and keys to move it or take it out. */
@Composable
private fun ChainRow(model: AppModel, i: Int, f: LoadedFile) {
    val shape = RoundedCornerShape(DesignTokens.Radius.md)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(Panel.key).border(1.dp, Panel.keyBorder, shape)
            .padding(start = DesignTokens.Spacing.md, end = DesignTokens.Spacing.xs, top = DesignTokens.Spacing.xs, bottom = DesignTokens.Spacing.xs),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm),
    ) {
        Text(if (i + 1 < 10) "0${i + 1}" else "${i + 1}", style = mono(Size.sm), color = DesignTokens.Palette.Text.tertiary)
        Column(Modifier.weight(1f)) {
            Text(f.name, style = ui(Size.base), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${Describe.shortRate(f.audio.sampleRate)} · ${Describe.shortChannels(f.audio.channels.size)} · ${Describe.shortDuration(f.audio.frameCount, f.audio.sampleRate)}",
                style = mono(Size.xs), color = DesignTokens.Palette.Text.tertiary,
            )
        }
        Key(Modifier.size(44.dp).semantics { contentDescription = "Move ${f.name} up" }, enabled = i > 0, onClick = { model.moveInChain(i, -1) }) {
            Text("↑", style = ui(Size.base), modifier = Modifier.align(Alignment.Center))
        }
        Key(
            Modifier.size(44.dp).semantics { contentDescription = "Move ${f.name} down" }, enabled = i < model.chainFiles.lastIndex,
            onClick = { model.moveInChain(i, 1) },
        ) { Text("↓", style = ui(Size.base), modifier = Modifier.align(Alignment.Center)) }
        Key(Modifier.size(44.dp).semantics { contentDescription = "Remove ${f.name}" }, onClick = { model.removeFromChain(i) }) {
            Text("✕", style = ui(Size.base), modifier = Modifier.align(Alignment.Center))
        }
    }
}

// ---- Batch (Pro)

/** What a finished batch says aloud: "Done. 8 written, 2 skipped." The same words as iOS. */
private fun batchDoneLine(b: BatchModel): String =
    if (b.skipped.isEmpty()) "Done. ${b.written} written." else "Done. ${b.written} written, ${b.skipped.size} skipped."

/**
 * The batch screen. Reached from the BATCH key on the start screen (only in debug builds until
 * purchases exist). The same screen and words as BatchView on iOS.
 */
@Composable
private fun BatchScreen(model: AppModel, addFiles: () -> Unit) {
    val batch = model.batch
    val folderIn = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let { batch.addFolder(it) } }
    val folderOut = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val p = model.preset
        if (uri != null && p != null) batch.run(p.settings(model.dither), uri)
    }
    val preset = model.preset

    PanelScreen(bottom = {
        if (batch.running) {
            Key(Modifier.share(1f).heightIn(min = 64.dp), radius = DesignTokens.Radius.lg, onClick = { batch.stop() }) {
                BarLabel("Stop", primary = false, big = true)
            }
        } else {
            Pad(Modifier.share(1f).heightIn(min = 64.dp), enabled = batch.items.isNotEmpty(), onClick = { folderOut.launch(null) }) {
                BarLabel(if (batch.items.isEmpty()) "Convert" else "Convert ${batch.items.size} file${if (batch.items.size == 1) "" else "s"}")
            }
        }
    }) {
        PanelHeader("BATCH", "Batch") { model.back() }

        DisplayPanel {
            DisplayLine {
                Text(if (batch.running) "CONVERTING" else if (batch.finished) "DONE" else "READY", style = mono(Size.xs), color = Panel.displayText)
                Text("FILES ${batch.total}", style = mono(Size.xs), color = Panel.displayText3)
            }
            Spacer(Modifier.height(DesignTokens.Spacing.md))
            Text(
                when {
                    batch.running -> "${batch.done} / ${batch.total}"
                    batch.finished -> "${batch.written} WRITTEN"
                    batch.items.isEmpty() -> "NO FILES"
                    else -> "${batch.total} FILE${if (batch.total == 1) "" else "S"}"
                },
                style = mono(Size.xl), color = Panel.displayText, maxLines = 1,
            )
            val fraction = if (batch.total > 0) batch.done.toFloat() / batch.total else 0f
            Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Panel.displayDim)) {
                Box(Modifier.fillMaxWidth(fraction).height(8.dp).background(Panel.displayText))
            }
            Text(
                batch.current ?: batch.resultFolder?.takeIf { batch.finished }?.let { f ->
                    if (batch.skipped.isEmpty()) f else "$f · ${batch.skipped.size} SKIPPED"
                } ?: preset?.let { p ->
                    "OUT ${Describe.shortRate(p.sampleRate)} · ${p.bits}B · ${Describe.shortChannels(p.channels)} · ${if (p.format == OutputFormat.AIFF) "AIFF" else "WAV"}"
                } ?: " ",
                // One line, or up to three at large font sizes, so the format is not cut.
                style = mono(Size.xs), color = Panel.displayText2, maxLines = if (largeText()) 3 else 1, overflow = TextOverflow.Ellipsis,
            )
        }
        batch.error?.let { Text(it, style = ui(Size.sm), color = DesignTokens.Palette.State.error) }

        SilkLabel("IN") {
            OneLine(
                "CLEAR", mono(Size.xs, 0.14f),
                if (batch.items.isEmpty() || batch.running) DesignTokens.Palette.Text.disabled else DesignTokens.Palette.Text.secondary,
                Modifier.clickable(enabled = batch.items.isNotEmpty() && !batch.running, role = Role.Button) { batch.clear() }
                    .padding(vertical = DesignTokens.Spacing.md)
                    .semantics { contentDescription = "Clear files" },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm)) {
            listOf(Triple("FILES", "Add files", addFiles), Triple("FOLDER", "Add a folder", { folderIn.launch(null) })).forEach { (key, label, action) ->
                Key(
                    Modifier.weight(1f).heightIn(min = 56.dp).semantics { contentDescription = label },
                    enabled = !batch.running, onClick = action,
                ) {
                    OneLine(key, mono(Size.sm, 0.08f), modifier = Modifier.align(Alignment.CenterStart).padding(horizontal = DesignTokens.Spacing.md))
                }
            }
        }
        if (batch.items.isEmpty()) {
            Text(
                "Add files, or a folder with everything in it and its subfolders. Each file is converted with the format below.",
                style = ui(Size.sm), color = DesignTokens.Palette.Text.tertiary,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.xs)) {
                batch.items.forEach { Text(it.relative, style = mono(Size.xs), color = DesignTokens.Palette.Text.secondary, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }

        SilkLabel("FORMAT")
        PresetKeys(model)

        if (batch.finished && batch.skipped.isNotEmpty()) {
            SilkLabel("SKIPPED")
            Column(verticalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm)) {
                batch.skipped.forEach { (path, reason) ->
                    Column {
                        Text(path, style = mono(Size.xs), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(reason, style = ui(Size.xs), color = DesignTokens.Palette.Text.tertiary)
                    }
                }
            }
        }

        Text(
            "Convert asks for a folder to save into. A new folder, \"${Edit.batchFolderName(batch.sourceName)}\", is made there with the same subfolders.",
            style = ui(Size.sm), color = DesignTokens.Palette.Text.tertiary,
        )
    }
}

// ---- Your own preset (Pro)

/**
 * Pro: the user's own preset. Any of [Presets.customRates], 16 or 24 bit, mono (L+R), left only,
 * right only or stereo, WAV or AIFF. Named by its format like the built-in ones, saved on this phone
 * and selected. Reached from "Make your own preset" in the preset list (only in debug builds until
 * purchases exist). The same screen and words as CustomPresetView on iOS.
 */
@Composable
private fun CustomPresetScreen(model: AppModel) {
    var rate by remember { mutableStateOf(48000) }
    var bits by remember { mutableStateOf(16) }
    var channels by remember { mutableStateOf(Preset.Channels.MONO) }
    var format by remember { mutableStateOf(OutputFormat.WAV) }
    val preset = Presets.custom(rate, bits, channels, format)
    val exists = model.allPresets.any { it.id == preset.id }

    PanelScreen(bottom = {
        Pad(Modifier.share(1f).heightIn(min = 64.dp), onClick = { model.addUserPreset(preset); model.back() }) {
            BarLabel(if (exists) "Use this preset" else "Save preset")
        }
    }) {
        PanelHeader("FORMAT", "Your own preset") { model.back() }

        DisplayPanel {
            Text(if (exists) "ALREADY SAVED" else "NEW PRESET", style = mono(Size.xs), color = Panel.displayText)
            Text(preset.name, style = mono(Size.lg, 0.02f), color = Panel.displayText)
            Text(
                "OUT ${Describe.shortRate(rate)} · ${bits}B · ${Describe.shortChannels(channels)} · ${if (format == OutputFormat.AIFF) "AIFF" else "WAV"}",
                style = mono(Size.sm), color = Panel.displayText2,
            )
            Text(Describe.channelsLine(channels), style = mono(Size.sm), color = Panel.displayText3)
        }

        SilkLabel("SAMPLE RATE")
        val rates = Presets.customRates
        val i = rates.indexOf(rate).coerceAtLeast(0)
        Row(
            Modifier.adjustable(
                "Sample rate", Describe.rate(rate),
                up = if (i < rates.lastIndex) ({ rate = rates[i + 1] }) else null,
                down = if (i > 0) ({ rate = rates[i - 1] }) else null,
            ),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm),
        ) {
            Key(Modifier.size(56.dp).semantics { contentDescription = "Lower sample rate" }, enabled = i > 0, onClick = { rate = rates[i - 1] }) {
                Text("−", style = ui(Size.lg), modifier = Modifier.align(Alignment.Center))
            }
            Text(Describe.rate(rate), style = mono(Size.lg), textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Key(Modifier.size(56.dp).semantics { contentDescription = "Higher sample rate" }, enabled = i < rates.lastIndex, onClick = { rate = rates[i + 1] }) {
                Text("+", style = ui(Size.lg), modifier = Modifier.align(Alignment.Center))
            }
        }

        SilkLabel("BITS")
        Row(horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm)) {
            Choice("16", bits == 16, Modifier.weight(1f), spoken = "16-bit") { bits = 16 }
            Choice("24", bits == 24, Modifier.weight(1f), spoken = "24-bit") { bits = 24 }
        }

        SilkLabel("CHANNELS")
        val choices = listOf(
            Triple("MONO", "Mono, left and right added", Preset.Channels.MONO),
            Triple("LEFT", "Left only", Preset.Channels.LEFT),
            Triple("RIGHT", "Right only", Preset.Channels.RIGHT),
            Triple("ST", "Stereo", Preset.Channels.STEREO),
        )
        KeyRows(choices, if (largeText()) 2 else 4) { (title, spoken, c) ->
            Choice(title, channels == c, Modifier.weight(1f), spoken = spoken) { channels = c }
        }
        Text(
            "Mono adds left and right together. Left or right keeps one channel. Stereo keeps the file's channels as they are.",
            style = ui(Size.sm), color = DesignTokens.Palette.Text.tertiary,
        )

        SilkLabel("FILE")
        Row(horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm)) {
            Choice("WAV", format == OutputFormat.WAV, Modifier.weight(1f)) { format = OutputFormat.WAV }
            Choice("AIFF", format == OutputFormat.AIFF, Modifier.weight(1f)) { format = OutputFormat.AIFF }
        }
    }
}

/** One choice among a few: an LED and a short label on a key. */
@Composable
private fun Choice(title: String, on: Boolean, modifier: Modifier, spoken: String = title, onClick: () -> Unit) {
    Key(modifier.heightIn(min = 52.dp).semantics { contentDescription = spoken }, selected = on, onClick = onClick) {
        Row(
            Modifier.padding(horizontal = DesignTokens.Spacing.md).heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DesignTokens.Spacing.sm),
        ) {
            Led(on, 8.dp)
            BasicText(
                title, maxLines = 1, style = mono(Size.sm, 0.06f).copy(color = DesignTokens.Palette.Text.primary),
                autoSize = TextAutoSize.StepBased(minFontSize = Size.sm * 0.75f, maxFontSize = Size.sm),
            )
        }
    }
}

// ---- Record (Pro)

/**
 * The record screen. Reached from the REC key on the start screen (only in debug builds until
 * purchases exist). Microphone access is asked for the first time Record is tapped. The same screen
 * and words as RecordView on iOS.
 */
@Composable
private fun RecordScreen(model: AppModel) {
    val context = LocalContext.current
    val rec = model.recorder
    var denied by remember { mutableStateOf(false) }
    val start = { rec.start { file -> model.openRecording(file) } }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) start()
    }
    fun clock(s: Int) = "${s / 60}:${if (s % 60 < 10) "0" else ""}${s % 60}"

    PanelScreen(bottom = {
        Pad(Modifier.share(1f).heightIn(min = 64.dp), onClick = {
            when {
                rec.recording -> rec.stop()
                context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED -> start()
                else -> ask.launch(android.Manifest.permission.RECORD_AUDIO)
            }
        }) {
            BarLabel(if (rec.recording) "■  Stop" else "●  Record")
        }
    }) {
        PanelHeader("RECORD", "Record") { rec.stop(); model.back() }

        DisplayPanel {
            DisplayLine {
                Text(if (rec.recording) "● REC" else "READY", style = mono(Size.xs), color = Panel.displayText)
                rec.inputName?.let { Text("IN ${it.uppercase()}", style = mono(Size.xs), color = Panel.displayText3, maxLines = 1) }
            }
            Spacer(Modifier.height(DesignTokens.Spacing.md))
            Text(
                "${clock(rec.elapsedSeconds.toInt())} / ${clock(Edit.maxRecordingSeconds)}",
                style = mono(Size.xl), color = Panel.displayText,
            )
            Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Panel.displayDim)) {
                Box(Modifier.fillMaxWidth(rec.level).height(8.dp).background(Panel.displayText))
            }
            Text("LEVEL", style = mono(Size.xs), color = Panel.displayText2)
        }

        if (denied) {
            Text("Microphone access is off for this app. Turn it on in Settings to record.", style = ui(Size.sm), color = DesignTokens.Palette.State.error)
            Key(Modifier.fillMaxWidth().heightIn(min = 52.dp), onClick = {
                context.startActivity(
                    android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                        .setData(android.net.Uri.fromParts("package", context.packageName, null)),
                )
            }) {
                Text("Open Settings", style = ui(Size.base, FontWeight.SemiBold), modifier = Modifier.align(Alignment.Center))
            }
        }
        rec.error?.let { Text(it, style = ui(Size.sm), color = DesignTokens.Palette.State.error) }

        Text(
            "Records sound from the microphone so you can turn it into a sample. The recording stays on this phone. When you stop, it opens like any other file.",
            style = ui(Size.sm), color = DesignTokens.Palette.Text.tertiary,
        )
    }
}
