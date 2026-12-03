package com.kingmoth.core.combat

import com.kingmoth.core.config.ControlAction
import com.kingmoth.core.config.ControlsConfig
import com.kingmoth.core.config.DashDef

/** Whether a control was pressed or released. Moves repeat every tick while held, so only presses matter for them. */
public enum class Press {
    DOWN,
    UP,
}

/**
 * Maps touch, keypad and keyboard controls to engine [Action]s. Every input method goes through [toAction], so
 * a punch is the same punch whichever way it was entered, and every move press goes through [movePress], so a
 * double press dashes the same way from the stick and from the keyboard.
 */
public class InputMapping(
    private val controls: ControlsConfig,
    private val dash: DashDef,
) {
    /** The action for a Versus_Style touch control or any other already-named control. */
    public fun toAction(
        control: ControlAction,
        press: Press,
    ): Action? =
        when (control) {
            ControlAction.MOVE_LEFT -> Action.Move(Dir.LEFT).takeIf { press == Press.DOWN }
            ControlAction.MOVE_RIGHT -> Action.Move(Dir.RIGHT).takeIf { press == Press.DOWN }
            ControlAction.PUNCH -> Action.Attack(AttackKind.PUNCH).takeIf { press == Press.DOWN }
            ControlAction.KICK -> Action.Attack(AttackKind.KICK).takeIf { press == Press.DOWN }
            ControlAction.COMBO -> Action.Attack(AttackKind.COMBO).takeIf { press == Press.DOWN }
            ControlAction.BLOCK -> if (press == Press.DOWN) Action.BlockStart else Action.BlockEnd
            ControlAction.JUMP -> Action.Jump.takeIf { press == Press.DOWN }
            ControlAction.CROUCH -> if (press == Press.DOWN) Action.CrouchStart else Action.CrouchEnd
        }

    /**
     * Records a DOWN press of [control] at [tick] in [gesture]. A press of [ControlAction.MOVE_LEFT] or
     * [ControlAction.MOVE_RIGHT] returns the next gesture and an [Action.Dash] when it completes a double press
     * within [DashDef.doubleTapWindowTicks]. Any other control returns [gesture] unchanged and no dash.
     */
    public fun movePress(
        gesture: DashGesture,
        control: ControlAction,
        tick: Long,
    ): Pair<DashGesture, Action.Dash?> {
        val dir =
            when (control) {
                ControlAction.MOVE_LEFT -> Dir.LEFT
                ControlAction.MOVE_RIGHT -> Dir.RIGHT
                ControlAction.PUNCH,
                ControlAction.KICK,
                ControlAction.COMBO,
                ControlAction.BLOCK,
                ControlAction.JUMP,
                ControlAction.CROUCH,
                -> null
            }
        return dir?.let { gesture.press(it, tick, dash.doubleTapWindowTicks) } ?: (gesture to null)
    }

    /** The control for an Android key name such as "DPAD_LEFT", or null for an unmapped key. */
    public fun keyboardControl(key: String): ControlAction? = controls.keyboard[key]

    /** The action for a Campaign_Style keypad label such as "4", or null for an unmapped key. */
    public fun fromKeypad(
        label: String,
        press: Press,
    ): Action? = controls.keypad[label]?.let { toAction(it, press) }

    /** The action for an Android key name such as "DPAD_LEFT", or null for an unmapped key. */
    public fun fromKeyboard(
        key: String,
        press: Press,
    ): Action? = controls.keyboard[key]?.let { toAction(it, press) }
}
