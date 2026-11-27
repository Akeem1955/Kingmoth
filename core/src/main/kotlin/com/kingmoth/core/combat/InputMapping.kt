package com.kingmoth.core.combat

import com.kingmoth.core.config.ControlAction
import com.kingmoth.core.config.ControlsConfig

/** Whether a control was pressed or released. Moves repeat every tick while held, so only presses matter for them. */
public enum class Press {
    DOWN,
    UP,
}

/**
 * Maps touch, keypad and keyboard controls to engine [Action]s. Every input method goes through [toAction], so
 * a punch is the same punch whichever way it was entered.
 */
public class InputMapping(
    private val controls: ControlsConfig,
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
