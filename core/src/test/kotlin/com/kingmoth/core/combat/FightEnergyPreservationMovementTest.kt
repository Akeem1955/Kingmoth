package com.kingmoth.core.combat

import com.kingmoth.core.config.ControlAction
import com.kingmoth.core.config.SpecialEffect
import com.kingmoth.core.stats.FighterStats
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainAll
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.ints.shouldBeInRange
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.choice
import io.kotest.property.arbitrary.constant
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.map
import io.kotest.property.arbitrary.of
import io.kotest.property.checkAll

/** Pools where zero energy is common: movement must not depend on energy. */
private val movementPoolArb: Arb<Int> = Arb.choice(Arb.constant(0), Arb.int(0..30), Arb.int(0..600))

/** One action pressed once or held for up to 12 ticks. */
private val segmentArb: Arb<List<List<Action>>> =
    arbitrary {
        val input =
            Arb
                .choice(
                    Arb.enum<Dir>().map { listOf(Action.Move(it)) },
                    Arb.enum<Dir>().map { listOf(Action.Move(it)) },
                    Arb.of(
                        listOf(Action.Jump),
                        listOf(Action.CrouchStart),
                        listOf(Action.CrouchEnd),
                        listOf(Action.BlockStart),
                        listOf(Action.BlockEnd),
                        emptyList(),
                    ),
                    Arb.enum<AttackKind>().map { listOf(Action.Attack(it)) },
                ).bind()
        List(Arb.int(1..12).bind()) { input }
    }

/** A's inputs built from pressed and held segments, B's random. */
private val movementLogArb: Arb<List<Map<Side, List<Action>>>> =
    arbitrary {
        Arb.list(segmentArb, 1..60).bind().flatten().map { inputA ->
            mapOf(Side.A to inputA, Side.B to Arb.list(matchActionArb, 0..2).bind())
        }
    }

private class MovementCounts {
    var walks = 0
    var walksAtZero = 0
    var jumpsAtZero = 0
    var crouchesAtZero = 0
}

// No attack in progress and no buffered attack that could start in the same tick.
private fun FighterState.idle() = action == null && bufferedAttack == null

private fun FighterState.canWalk() = idle() && !blocking && !crouching

private fun FighterState.canJump() = idle() && airTick == null && !blocking

private fun FighterState.canCrouch() = idle() && airTick == null

/** Checks A's single movement input in the tick from [before] to [after] and counts the cases seen. */
private fun assertMovement(
    before: MatchState,
    after: MatchState,
    input: Action,
    counts: MovementCounts,
) {
    val f = before.a
    val atZero = if (f.energy == 0) 1 else 0
    when {
        input is Action.Move && f.canWalk() ->
            if (assertWalk(before, after, input.dir)) {
                counts.walks++
                counts.walksAtZero += atZero
            }
        input == Action.Jump && f.canJump() -> {
            after.a.airTick shouldBe 1.takeIf { it < preservedTable.jump.airTicks }
            counts.jumpsAtZero += atZero
        }
        input == Action.CrouchStart && f.canCrouch() -> {
            after.a.crouching shouldBe true
            counts.crouchesAtZero += atZero
        }
        else -> Unit
    }
}

/**
 * A walk never leaves the Arena or moves more than the move speed, and moves exactly the move speed when neither the
 * Arena edge nor the opponent is in the way. Returns true for such a clear walk.
 */
private fun assertWalk(
    before: MatchState,
    after: MatchState,
    dir: Dir,
): Boolean {
    val speed = preservedTable.moveSpeedPerTick
    val target = before.a.x + dir.sign * speed
    val toward = (before.b.x - before.a.x) * dir.sign > 0
    val blocked = toward && kotlin.math.abs(before.b.x - target) < preservedTable.fighterWidth
    val clear = target in 0..preservedTable.arenaWidth && !blocked
    val delta = after.a.x - before.a.x
    withClue({ "tick ${after.tick}: walk $dir from ${before.a.x} with energy ${before.a.energy}" }) {
        after.a.x shouldBeInRange 0..preservedTable.arenaWidth
        kotlin.math.abs(delta) shouldBeLessThanOrEqual speed
        if (clear) delta shouldBe dir.sign * speed
    }
    return clear
}

/**
 * Preservation properties for the fight-energy-actions-fix spec (Property 2) on movement, the keyboard jump and
 * crouch keys, Lunara's Lunar Drift and attack buffering. Written before the fix and kept valid after it: nothing
 * here depends on the pool, only on the energy a Fighter holds when it acts.
 *
 * Observed on the unfixed engine with the bundled tables: a free walk moves exactly 2 px per tick whether the
 * Fighter holds 0 energy or more; a jump started on the floor is at air tick 1 after its tick; Lunar Drift moves
 * 4 px per tick toward the opponent on the press tick and the 7 ticks after it (8 startup ticks), then stops; a
 * buffered attack is kept for the press tick and the next `inputBufferTicks - 1` ticks, so it starts on the first
 * of those ticks at which the Fighter begins free.
 */
class FightEnergyPreservationMovementTest :
    FunSpec({
        val engine = preservedEngine
        val table = preservedTable

        test("Property 2 (movement): walk, jump and crouch work at any energy, one move speed per free tick") {
            val counts = MovementCounts()
            checkAll(
                preservedConfig,
                preservedFighterArb(movementPoolArb, Arb.int(1..200)),
                preservedFighterArb(movementPoolArb, Arb.int(1..200)),
                movementLogArb,
            ) { a, b, log ->
                val states = engine.playMatch(engine.newMatch(a, b), log)
                log.forEachIndexed { i, input ->
                    val before = states[i]
                    val after = states[i + 1]
                    val single = input[Side.A].orEmpty().singleOrNull()
                    if (single != null && before.phase in fightingPhases && after.phase == before.phase) {
                        assertMovement(before, after, single, counts)
                    }
                }
            }
            counts.walks shouldBeGreaterThan 0
            counts.walksAtZero shouldBeGreaterThan 0
            counts.jumpsAtZero shouldBeGreaterThan 0
            counts.crouchesAtZero shouldBeGreaterThan 0
        }

        test("Property 2 (keyboard): the jump keys give Jump and the crouch keys CrouchStart, at any energy") {
            val controls = preservedGame.controls
            val mapping = InputMapping(controls, preservedTable.dash)
            val jumpKeys = controls.keyboard.filterValues { it == ControlAction.JUMP }.keys
            val crouchKeys = controls.keyboard.filterValues { it == ControlAction.CROUCH }.keys
            jumpKeys shouldContainAll listOf("DPAD_UP", "W")
            crouchKeys shouldContainAll listOf("DPAD_DOWN", "X")
            checkAll(
                preservedConfig,
                Arb.of((jumpKeys + crouchKeys).toList()),
                Arb.enum<Press>(),
                preservedFighterArb(movementPoolArb, Arb.int(1..200)),
            ) { key, press, fighter ->
                val action = mapping.fromKeyboard(key, press)
                val jump = key in jumpKeys
                val expected =
                    when (press) {
                        Press.DOWN -> if (jump) Action.Jump else Action.CrouchStart
                        Press.UP -> if (jump) null else Action.CrouchEnd
                    }
                action shouldBe expected
                val start = engine.newMatch(fighter, fighter)
                val after = engine.step(start, mapOf(Side.A to listOfNotNull(action)))
                after.a.energy shouldBe start.a.energy
                if (press == Press.DOWN) {
                    if (jump) after.a.airTick shouldNotBe null else after.a.crouching shouldBe true
                }
            }
        }

        test("Property 2 (Lunar Drift): the dash special moves toward the opponent in its startup at its cost") {
            val drifter = preservedGame.fighters.fighters.single { it.special.effect is SpecialEffect.Dash }
            val speed = checkNotNull(drifter.special.effect as? SpecialEffect.Dash).pxPerTick
            val special = drifter.special.action
            var drifts = 0
            checkAll(
                preservedConfig,
                Arb.enum<Side>(),
                Arb.int(0..600),
                Arb.int(0..20),
                Arb.choice(Arb.constant(null), Arb.of(preservedGame.fighters.fighters.map { it.id })),
            ) { side, pool, retreat, opponentId ->
                val stats = FighterStats(100, 0, 0, 0)
                val lunara = FighterInit.fresh(stats, pool, drifter.id)
                val other = FighterInit.fresh(stats, 0, opponentId)
                val start = if (side == Side.A) engine.newMatch(lunara, other) else engine.newMatch(other, lunara)
                val away = if (side == Side.A) Dir.LEFT else Dir.RIGHT
                // Walk away first so the drift starts from different places.
                val walkAway = mapOf(side to listOf<Action>(Action.Move(away)))
                val placed = (1..retreat).fold(start) { s, _ -> engine.step(s, walkAway) }
                val held = placed.fighter(side).energy
                val pressSpecial = mapOf(side to listOf<Action>(Action.Attack(AttackKind.COMBO)))
                val states =
                    (1..special.startupTicks + 1).runningFold(placed) { s, i ->
                        engine.step(s, if (i == 1) pressSpecial else emptyMap())
                    }
                val moves = states.zipWithNext().map { (b, a) -> a.fighter(side).x - b.fighter(side).x }
                if (held >= special.energyCost && held > 0) {
                    states[1].events shouldContain CombatEvent.AttackStarted(side, AttackKind.COMBO)
                    states.drop(1).forEach { it.fighter(side).energy shouldBe held - special.energyCost }
                    val toward = if (side == Side.A) Dir.RIGHT else Dir.LEFT
                    moves shouldBe List(special.startupTicks) { toward.sign * speed } + 0
                    drifts++
                } else {
                    states[1].events shouldContain CombatEvent.InsufficientEnergy(side)
                    states.forEach { it.fighter(side).energy shouldBe held }
                    moves.all { it == 0 } shouldBe true
                }
            }
            drifts shouldBeGreaterThan 0
        }

        test("Property 2 (buffering): an attack pressed while busy or airborne starts when free, if energy allows") {
            var started = 0
            var expired = 0
            checkAll(
                preservedConfig,
                preservedFighterArb(Arb.choice(Arb.int(0..12), Arb.int(0..600)), Arb.int(1..200)),
                Arb.choice<Action>(Arb.constant(Action.Jump), Arb.enum<AttackKind>().map { Action.Attack(it) }),
                Arb.enum<AttackKind>(),
                Arb.int(0..25),
            ) { fighter, busyAction, kind, delay ->
                val target = FighterInit.fresh(FighterStats(200, 0, 0, 0), 0, null)
                val opened = engine.step(engine.newMatch(fighter, target), mapOf(Side.A to listOf(busyAction)))
                val pre = (1..delay).fold(opened) { s, _ -> engine.step(s, emptyMap()) }
                val f = pre.a
                val busy = f.action != null || f.airTick != null
                if (busy && !f.blocking && f.bufferedAttack == null) {
                    val pressed = engine.step(pre, mapOf(Side.A to listOf(Action.Attack(kind))))
                    pressed.a.bufferedAttack shouldBe kind
                    pressed.a.energy shouldBe f.energy
                    val window = table.inputBufferTicks
                    val after = (1..window).runningFold(pressed) { s, _ -> engine.step(s, emptyMap()) }
                    val freeAt =
                        after.indexOfFirst { it.a.action == null && it.a.airTick == null && !it.a.blocking }
                    if (freeAt in 0 until window - 1) {
                        assertBufferedStart(after, freeAt, kind)
                        started++
                    } else {
                        after.flatMap { it.events }.none { it.isAttackOrRefusalOf(Side.A) } shouldBe true
                        after.last().a.energy shouldBe f.energy
                        after.last().a.bufferedAttack shouldBe null
                        expired++
                    }
                }
            }
            started shouldBeGreaterThan 0
            expired shouldBeGreaterThan 0
        }
    })

private fun CombatEvent.isAttackOrRefusalOf(side: Side) =
    this == CombatEvent.InsufficientEnergy(side) || (this is CombatEvent.AttackStarted && this.side == side)

/** The buffered [kind] starts on the tick after the Fighter is first free at [freeAt], or is refused for energy. */
private fun assertBufferedStart(
    after: List<MatchState>,
    freeAt: Int,
    kind: AttackKind,
) {
    val free = after[freeAt].a
    val next = after[freeAt + 1]
    after.subList(1, freeAt + 1).flatMap { it.events }.none { it.isAttackOrRefusalOf(Side.A) } shouldBe true
    val cost = preservedEngine.attackDef(free, kind).energyCost
    withClue({ "buffered $kind, free after ${freeAt + 1} ticks with energy ${free.energy}, cost $cost" }) {
        if (free.energy >= cost && free.energy > 0) {
            next.events shouldContain CombatEvent.AttackStarted(Side.A, kind)
            next.a.energy shouldBe free.energy - cost
        } else {
            next.events shouldContain CombatEvent.InsufficientEnergy(Side.A)
            next.a.energy shouldBe free.energy
            next.a.indicatorTicks shouldBe preservedTable.insufficientEnergyIndicatorTicks
        }
    }
}
