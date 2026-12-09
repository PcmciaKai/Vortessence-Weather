package com.vortessence.weather.ui.adaptive

import android.content.res.Resources
import android.view.KeyEvent as AndroidKeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import android.view.PointerIcon as AndroidPointerIcon
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.tooling.preview.Devices
import androidx.compose.ui.tooling.preview.Preview
import com.vortessence.weather.R

@Preview(name = "Phone", device = Devices.PHONE, showBackground = true)
@Preview(name = "Foldable", device = Devices.FOLDABLE, showBackground = true)
@Preview(name = "Tablet", device = Devices.TABLET, showBackground = true)
@Preview(name = "Desktop", device = Devices.DESKTOP, showBackground = true)
annotation class FormFactorPreviews

val GrabPointerIcon: PointerIcon = PointerIcon(AndroidPointerIcon.TYPE_GRAB)
val GrabbingPointerIcon: PointerIcon = PointerIcon(AndroidPointerIcon.TYPE_GRABBING)
val WaitPointerIcon: PointerIcon = PointerIcon(AndroidPointerIcon.TYPE_WAIT)

fun Modifier.handPointer(enabled: Boolean = true): Modifier =
    pointerHoverIcon(if (enabled) PointerIcon.Hand else PointerIcon.Default)

fun isFreshKeyDown(event: KeyEvent): Boolean =
    (event.type == KeyEventType.KeyDown) && (event.nativeKeyEvent.repeatCount == 0)

/**
 * Wraps a single control with a Material 3 plain tooltip triggered on hover, long-press,
 * and keyboard focus. Keep `contentDescription` on the wrapped control itself so accessibility
 * and hover tooltips share the same localized wording.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdaptivePlainTooltip(
    text: String,
    modifier: Modifier = Modifier,
    shortcutHint: String? = null,
    positioning: TooltipAnchorPosition = TooltipAnchorPosition.Above,
    content: @Composable () -> Unit,
) {
    val label = if (shortcutHint.isNullOrBlank()) text else "$text ($shortcutHint)"
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(positioning = positioning),
        tooltip = {
            PlainTooltip {
                Text(text = label)
            }
        },
        state = rememberTooltipState(),
        modifier = modifier,
        content = content,
    )
}

/**
 * Publishes all active desktop keyboard shortcuts to Android's system Keyboard Shortcut Helper.
 * Kept alongside input handling helpers so descriptions stay synchronized with actual handlers.
 */
fun buildWeatherKeyboardShortcutGroups(resources: Resources): List<KeyboardShortcutGroup> = listOf(
    KeyboardShortcutGroup(
        resources.getString(R.string.shortcut_group_navigation),
        listOf(
            KeyboardShortcutInfo(
                resources.getString(R.string.nav_weather),
                AndroidKeyEvent.KEYCODE_1,
                AndroidKeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                resources.getString(R.string.nav_locations),
                AndroidKeyEvent.KEYCODE_2,
                AndroidKeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                resources.getString(R.string.nav_radar),
                AndroidKeyEvent.KEYCODE_3,
                AndroidKeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                resources.getString(R.string.nav_settings),
                AndroidKeyEvent.KEYCODE_4,
                AndroidKeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                resources.getString(R.string.action_search_locations),
                AndroidKeyEvent.KEYCODE_F,
                AndroidKeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                resources.getString(R.string.shortcut_next_place),
                AndroidKeyEvent.KEYCODE_TAB,
                AndroidKeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                resources.getString(R.string.shortcut_previous_place),
                AndroidKeyEvent.KEYCODE_TAB,
                AndroidKeyEvent.META_CTRL_ON or AndroidKeyEvent.META_SHIFT_ON,
            ),
        ),
    ),
    KeyboardShortcutGroup(
        resources.getString(R.string.shortcut_group_weather),
        listOf(
            KeyboardShortcutInfo(
                resources.getString(R.string.action_refresh),
                AndroidKeyEvent.KEYCODE_R,
                AndroidKeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                resources.getString(R.string.action_save_place),
                AndroidKeyEvent.KEYCODE_S,
                AndroidKeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                resources.getString(R.string.action_close_preview),
                AndroidKeyEvent.KEYCODE_ESCAPE,
                0,
            ),
        ),
    ),
    KeyboardShortcutGroup(
        resources.getString(R.string.shortcut_group_radar),
        listOf(
            KeyboardShortcutInfo(
                resources.getString(R.string.shortcut_toggle_radar_playback),
                AndroidKeyEvent.KEYCODE_SPACE,
                0,
            ),
            KeyboardShortcutInfo(
                resources.getString(R.string.shortcut_prev_radar_frame),
                AndroidKeyEvent.KEYCODE_DPAD_LEFT,
                0,
            ),
            KeyboardShortcutInfo(
                resources.getString(R.string.shortcut_next_radar_frame),
                AndroidKeyEvent.KEYCODE_DPAD_RIGHT,
                0,
            ),
            KeyboardShortcutInfo(
                resources.getString(R.string.action_zoom_in),
                AndroidKeyEvent.KEYCODE_EQUALS,
                AndroidKeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                resources.getString(R.string.action_zoom_out),
                AndroidKeyEvent.KEYCODE_MINUS,
                AndroidKeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                resources.getString(R.string.action_recenter),
                AndroidKeyEvent.KEYCODE_0,
                AndroidKeyEvent.META_CTRL_ON,
            ),
            KeyboardShortcutInfo(
                resources.getString(R.string.action_refresh_radar),
                AndroidKeyEvent.KEYCODE_R,
                AndroidKeyEvent.META_CTRL_ON,
            ),
        ),
    ),
)
