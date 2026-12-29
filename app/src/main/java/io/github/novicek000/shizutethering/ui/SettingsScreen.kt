package io.github.novicek000.shizutethering.ui

import android.text.format.DateUtils
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import io.github.novicek000.shizutethering.AccessMode
import io.github.novicek000.shizutethering.AppSettings
import io.github.novicek000.shizutethering.R
import io.github.novicek000.shizutethering.access.AccessState
import io.github.novicek000.shizutethering.access.Backend
import io.github.novicek000.shizutethering.access.RootStatus
import io.github.novicek000.shizutethering.access.ShizukuStatus
import io.github.novicek000.shizutethering.update.UpdateResult
import io.github.novicek000.shizutethering.update.UpdateStatus
import kotlin.math.roundToInt

/** Everything the settings screen can ask for. */
interface SettingsActions {
    fun requestAccess()
    fun openShizuku()
    fun setMode(mode: AccessMode)
    fun setWaitMinutes(minutes: Int)
    fun setNoTimeLimit(enabled: Boolean)
    fun setAutoUpdate(enabled: Boolean)
    fun setUpdateIntervalDays(days: Int)
    fun setToken(token: String)
    fun checkForUpdate()
}

@Composable
fun SettingsScreen(
    settings: AppSettings,
    access: AccessState,
    update: UpdateStatus,
    version: String,
    actions: SettingsActions,
) {
    val scroll = rememberScrollState()
    // The outcome of a check appears below the button, which may be under the edge of the screen.
    // Scheduled checks also change the status; those must not move the screen.
    var checkRequested by remember { mutableStateOf(false) }
    LaunchedEffect(update) {
        if (checkRequested) scroll.animateScrollTo(scroll.maxValue)
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(scroll)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            Modifier.widthIn(max = 560.dp).padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Hero(access, actions)
            ModePicker(settings.mode, actions::setMode)
            CableCard(settings, actions)
            UpdateCard(settings, actions)
            TokenCard(settings.hasToken, actions::setToken)
            CheckButton(update) {
                checkRequested = true
                actions.checkForUpdate()
            }
            Footer(settings, update, version)
        }
    }
}

@Composable
private fun Hero(access: AccessState, actions: SettingsActions) {
    val colors = MaterialTheme.colorScheme
    val works = access.active != null
    // The badge turns a little whenever the access changes.
    val rotation by animateFloatAsState(
        if (works) 0f else -30f, spring(dampingRatio = 0.5f, stiffness = 80f), label = "badge",
    )
    val wave = remember { PathParser().parsePathString(WAVE_PATH).toPath() }
    val badge = if (works) colors.primary else colors.secondaryContainer
    Column(
        Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 10.dp).animateContentSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(168.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize().rotate(rotation)) {
                scale(size.width / 100f, pivot = Offset.Zero) {
                    drawPath(wave, badge)
                }
            }
            Icon(
                painterResource(if (works) R.drawable.ic_shield_check else R.drawable.ic_shield_alert),
                contentDescription = null,
                modifier = Modifier.size(76.dp),
                tint = if (works) colors.onPrimary else colors.onSecondaryContainer,
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                stringResource(
                    when (access.active) {
                        Backend.ROOT -> R.string.hero_root
                        Backend.SHIZUKU -> R.string.hero_shizuku
                        null -> R.string.hero_none
                    },
                ),
                style = MaterialTheme.typography.headlineMedium,
                color = colors.onBackground,
            )
            Text(
                stringResource(access.explanation()),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        when (access.fix()) {
            Fix.ASK -> HeroButton(R.string.action_allow, actions::requestAccess)
            Fix.OPEN_SHIZUKU -> HeroButton(R.string.action_open_shizuku, actions::openShizuku)
            Fix.GET_SHIZUKU -> HeroButton(R.string.action_get_shizuku, actions::openShizuku)
            null -> Unit
        }
    }
}

@Composable
private fun HeroButton(@StringRes label: Int, onClick: () -> Unit) {
    Button(onClick, Modifier.heightIn(min = 48.dp)) {
        Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
    }
}

private enum class Fix { ASK, OPEN_SHIZUKU, GET_SHIZUKU }

/** The one step that gets the user closest to working access. */
private fun AccessState.fix(): Fix? = when {
    active != null -> null
    mode != AccessMode.SHIZUKU && root == RootStatus.NOT_GRANTED -> Fix.ASK
    mode == AccessMode.ROOT -> Fix.ASK
    shizuku == ShizukuStatus.NOT_GRANTED -> Fix.ASK
    shizuku == ShizukuStatus.NOT_RUNNING -> Fix.OPEN_SHIZUKU
    else -> Fix.GET_SHIZUKU
}

@StringRes
private fun AccessState.explanation(): Int = when {
    active == Backend.ROOT && mode == AccessMode.AUTO && shizuku == ShizukuStatus.GRANTED ->
        R.string.hero_shizuku_spare
    active != null -> R.string.hero_ready
    mode != AccessMode.SHIZUKU && root == RootStatus.NOT_GRANTED -> R.string.hero_root_ask
    mode == AccessMode.ROOT -> R.string.hero_root_missing
    shizuku == ShizukuStatus.NOT_GRANTED -> R.string.hero_shizuku_ask
    shizuku == ShizukuStatus.NOT_RUNNING -> R.string.hero_shizuku_stopped
    mode == AccessMode.SHIZUKU -> R.string.hero_shizuku_missing
    else -> R.string.hero_nothing_found
}

@Composable
private fun ModePicker(selected: AccessMode, onSelect: (AccessMode) -> Unit) {
    val modes = listOf(
        AccessMode.AUTO to R.string.mode_auto,
        AccessMode.ROOT to R.string.mode_root,
        AccessMode.SHIZUKU to R.string.mode_shizuku,
    )
    Row(Modifier.fillMaxWidth().selectableGroup(), Arrangement.spacedBy(3.dp)) {
        modes.forEachIndexed { index, (mode, label) ->
            val isSelected = mode == selected
            val start by animateDpAsState(if (isSelected || index == 0) 28.dp else 8.dp, label = "start")
            val end by animateDpAsState(
                if (isSelected || index == modes.lastIndex) 28.dp else 8.dp, label = "end",
            )
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(start, end, end, start))
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.secondaryContainer,
                    )
                    .selectable(isSelected, role = Role.RadioButton) { onSelect(mode) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    stringResource(label),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

@Composable
private fun CableCard(settings: AppSettings, actions: SettingsActions) = Card {
    Text(stringResource(R.string.wait_title), style = MaterialTheme.typography.titleLarge)
    SliderBlock(
        value = settings.waitMinutes,
        range = AppSettings.WAIT_MINUTES,
        enabled = !settings.noTimeLimit,
        unit = { pluralStringResource(R.plurals.wait_unit, it) },
        disabledLabel = "∞" to stringResource(R.string.wait_unlimited),
        minLabel = R.string.wait_min,
        maxLabel = R.string.wait_max,
        description = stringResource(R.string.wait_title),
        onChange = actions::setWaitMinutes,
    )
    SwitchRow(
        title = R.string.no_limit_title,
        text = R.string.no_limit_text,
        large = false,
        checked = settings.noTimeLimit,
        onChange = actions::setNoTimeLimit,
    )
}

@Composable
private fun UpdateCard(settings: AppSettings, actions: SettingsActions) = Card {
    SwitchRow(
        title = R.string.auto_update_title,
        text = R.string.auto_update_text,
        large = true,
        checked = settings.autoUpdate,
        onChange = actions::setAutoUpdate,
    )
    SliderBlock(
        value = settings.updateIntervalDays,
        range = AppSettings.INTERVAL_DAYS,
        enabled = settings.autoUpdate,
        unit = { pluralStringResource(R.plurals.interval_unit, it) },
        disabledLabel = null,
        minLabel = R.string.interval_min,
        maxLabel = R.string.interval_max,
        description = stringResource(R.string.auto_update_title),
        onChange = actions::setUpdateIntervalDays,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SliderBlock(
    value: Int,
    range: IntRange,
    enabled: Boolean,
    unit: @Composable (Int) -> String,
    disabledLabel: Pair<String, String>?,
    @StringRes minLabel: Int,
    @StringRes maxLabel: Int,
    description: String,
    onChange: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    // Saved only when the finger lifts, so that dragging does not reschedule work constantly.
    val state = remember(value) {
        SliderState(value.toFloat(), 0, range.first.toFloat()..range.last.toFloat())
    }
    val shown = state.value.roundToInt()
    val (number, label) =
        disabledLabel.takeIf { !enabled } ?: (shown.toString() to unit(shown))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            number,
            style = MaterialTheme.typography.displayMedium,
            color = if (enabled || disabledLabel != null) colors.primary else colors.onSurfaceVariant,
        )
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
    val sliderColors = SliderDefaults.colors(
        activeTrackColor = colors.primary,
        inactiveTrackColor = colors.secondaryContainer,
        thumbColor = colors.primary,
        activeTickColor = colors.primary,
        inactiveTickColor = colors.primary,
    )
    val interactions = remember { MutableInteractionSource() }
    val spoken = "$number ${label.replace('\n', ' ')}"
    Column {
        Slider(
            state = state,
            onValueChange = { state.value = it },
            onValueChangeFinished = { onChange(shown) },
            enabled = enabled,
            interactionSource = interactions,
            modifier = Modifier.semantics {
                contentDescription = description
                stateDescription = spoken
            },
            thumb = {
                SliderDefaults.Thumb(
                    interactions,
                    colors = sliderColors,
                    enabled = enabled,
                    thumbSize = DpSize(4.dp, 52.dp),
                )
            },
            track = {
                SliderDefaults.Track(
                    it,
                    modifier = Modifier.height(28.dp),
                    enabled = enabled,
                    colors = sliderColors,
                    thumbTrackGapSize = 6.dp,
                    trackInsideCornerSize = 3.dp,
                )
            },
        )
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), Arrangement.SpaceBetween) {
            listOf(minLabel, maxLabel).forEach {
                Text(
                    stringResource(it),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(
    @StringRes title: Int,
    @StringRes text: Int,
    large: Boolean,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(checked, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(title),
                style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(text),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedIconColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = MaterialTheme.colorScheme.outline,
                uncheckedTrackColor = MaterialTheme.colorScheme.surface,
            ),
            thumbContent = if (checked) {
                { TintedIcon(R.drawable.ic_check, 16) }
            } else {
                null
            },
        )
    }
}

@Composable
private fun TokenCard(hasToken: Boolean, onSave: (String) -> Unit) = Card(spacing = 8) {
    // The saved token is never shown again; typing replaces it.
    var input by remember(hasToken) { mutableStateOf("") }
    var edited by remember(hasToken) { mutableStateOf(false) }
    var visible by rememberSaveable { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val colors = MaterialTheme.colorScheme
    val save = {
        onSave(input)
        input = ""
        edited = false
        visible = false
        focus.clearFocus()
    }
    val title = stringResource(R.string.token_title)
    Text(title, style = MaterialTheme.typography.titleSmall)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(CircleShape)
            .background(colors.background)
            .border(2.dp, colors.secondaryContainer, CircleShape)
            .padding(start = 16.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TintedIcon(R.drawable.ic_key, 20, colors.onSurfaceVariant)
        BasicTextField(
            value = input,
            onValueChange = {
                input = it
                edited = true
            },
            modifier = Modifier.weight(1f).testTag("token").semantics { contentDescription = title },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            visualTransformation =
                if (visible) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { if (edited) save() else focus.clearFocus() }),
            decorationBox = { field ->
                if (input.isEmpty()) {
                    Text(
                        stringResource(if (hasToken) R.string.token_saved else R.string.token_hint),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurfaceVariant,
                    )
                }
                field()
            },
        )
        if (input.isNotEmpty()) {
            IconButton({ visible = !visible }) {
                Icon(
                    painterResource(if (visible) R.drawable.ic_eye_off else R.drawable.ic_eye),
                    stringResource(if (visible) R.string.token_hide else R.string.token_show),
                    Modifier.size(22.dp),
                    colors.onSurfaceVariant,
                )
            }
        }
        if (edited || (hasToken && input.isEmpty())) {
            TextButton(save) {
                Text(
                    stringResource(if (input.isBlank()) R.string.token_remove else R.string.token_save),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
    Text(
        stringResource(R.string.token_text),
        style = MaterialTheme.typography.labelSmall,
        color = colors.onSurfaceVariant,
    )
}

@Composable
private fun CheckButton(update: UpdateStatus, onClick: () -> Unit) {
    Button(
        onClick,
        Modifier.fillMaxWidth().heightIn(min = 64.dp),
        enabled = !update.busy,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            disabledContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            disabledContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
    ) {
        TintedIcon(R.drawable.ic_refresh, 20)
        Spacer(Modifier.size(8.dp))
        Text(
            when (update) {
                UpdateStatus.Checking -> stringResource(R.string.checking)
                is UpdateStatus.Installing -> stringResource(R.string.installing, update.version)
                else -> stringResource(R.string.check_now)
            },
            style = MaterialTheme.typography.titleLarge,
        )
    }
}

@Composable
private fun Footer(settings: AppSettings, update: UpdateStatus, version: String) {
    val message = (update as? UpdateStatus.Finished)?.result?.message()
    val versionLine = if (settings.lastCheckAt == 0L) {
        stringResource(R.string.version, version)
    } else {
        val day = DateUtils.getRelativeTimeSpanString(
            settings.lastCheckAt, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS,
        ).toString().lowercase()
        stringResource(R.string.version_checked, version, day)
    }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        if (message != null) {
            Text(message, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onBackground)
        }
        Text(
            versionLine,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun UpdateResult.message(): String = when (this) {
    UpdateResult.UpToDate -> stringResource(R.string.result_up_to_date)
    UpdateResult.RateLimited -> stringResource(R.string.result_rate_limited)
    UpdateResult.BadToken -> stringResource(R.string.result_bad_token)
    UpdateResult.NoRelease -> stringResource(R.string.result_no_release)
    UpdateResult.NetworkError -> stringResource(R.string.result_network)
    is UpdateResult.Installed -> stringResource(R.string.updated_text, version)
    is UpdateResult.NoAccess ->
        stringResource(R.string.update_available, version) + ". " +
            stringResource(R.string.update_needs_access)
    is UpdateResult.InstallFailed -> stringResource(R.string.update_failed, version) + ": " + reason
}

@Composable
private fun Card(spacing: Int = 12, content: @Composable ColumnScope.() -> Unit) = Surface(
    Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(32.dp),
    color = MaterialTheme.colorScheme.surface,
) {
    Column(Modifier.padding(20.dp), Arrangement.spacedBy(spacing.dp), content = content)
}

@Composable
private fun TintedIcon(
    @DrawableRes icon: Int,
    size: Int,
    tint: Color = LocalContentColor.current,
) = Icon(painterResource(icon), null, Modifier.size(size.dp), tint)
