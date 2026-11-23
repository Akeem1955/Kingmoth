package com.kingmoth.core.modes

import com.kingmoth.core.account.UsernameProblem
import com.kingmoth.core.account.UsernameValidator
import com.kingmoth.core.config.BundledConfig
import com.kingmoth.core.config.ConfigLoadResult
import com.kingmoth.core.config.GameConfig
import com.kingmoth.core.display.HudLayout
import com.kingmoth.core.display.PixelScaler
import com.kingmoth.core.display.StartOnce
import com.kingmoth.core.stats.Derived
import com.kingmoth.core.stats.FighterStats
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.orNull
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll
import kotlin.math.abs

private val game: GameConfig by lazy { (BundledConfig.load() as ConfigLoadResult.Loaded).config }
private val config = PropTestConfig(iterations = 200)

private fun derived(energy: Int) = Derived(FighterStats(50, 2, 5, 0), energy, 600)

class ModesPropertyTest :
    FunSpec({
        // Feature: kingmoth, Property 24: Pixel scaling
        test("Property 24: the scale is the largest whole fit and the image is centered") {
            checkAll(config, Arb.int(240..4000), Arb.int(180..4000)) { w, h ->
                val layout = PixelScaler.layout(w, h, 240, 180)
                layout.scale shouldBe minOf(w / 240, h / 180)
                layout.image.width shouldBe 240 * layout.scale
                layout.image.height shouldBe 180 * layout.scale
                (layout.image.left + layout.image.width <= w && layout.image.top + layout.image.height <= h) shouldBe
                    true
                (abs((w - layout.image.width - layout.image.left) - layout.image.left) <= 1) shouldBe true
                (abs((h - layout.image.height - layout.image.top) - layout.image.top) <= 1) shouldBe true
            }
        }

        // Feature: kingmoth, Property 25: Versus_Style HUD layout and health bar fill
        test("Property 25: bars fill to health / max within 1 px and the HUD sits in the top fifth") {
            checkAll(config, Arb.int(0..500), Arb.int(1..500), Arb.int(1..200)) { health, max, barWidth ->
                val filled = HudLayout.fill(health, max, barWidth)
                val exact = health.coerceIn(0, max).toDouble() / max * barWidth
                (abs(filled - exact) <= 1.0) shouldBe true
            }
            val hud = HudLayout.versus(240, 180)
            listOf(hud.portraitA, hud.portraitB, hud.healthBarA, hud.healthBarB, hud.roundCounter, hud.timer).forEach {
                (it.top + it.height <= 36) shouldBe true
            }
            (hud.portraitA.left + hud.portraitA.width <= 120) shouldBe true
            (hud.healthBarA.left + hud.healthBarA.width <= 120) shouldBe true
            (hud.portraitB.left >= 120 && hud.healthBarB.left >= 120) shouldBe true
            (hud.roundCounter.left + hud.roundCounter.width / 2) shouldBe 120
            (hud.healthBarA.left + hud.healthBarA.width <= hud.roundCounter.left) shouldBe true
            (hud.roundCounter.left + hud.roundCounter.width <= hud.healthBarB.left) shouldBe true
        }

        // Feature: kingmoth, Property 26: Hatching starts the Match once
        test("Property 26: any number of skips and animation ends start the Match exactly once") {
            checkAll(config, Arb.int(1..50)) { calls ->
                val guard = StartOnce()
                (1..calls).count { guard.tryStart() } shouldBe 1
            }
        }

        // Feature: kingmoth, Property 27: Tournament window validation
        test("Property 27: a window is created exactly when end is later than start") {
            checkAll(config, Arb.long(), Arb.long()) { start, end ->
                val result = LoggingWindow.create(start, end)
                if (end >
                    start
                ) {
                    result.shouldBeInstanceOf<WindowResult.Valid>()
                } else {
                    result shouldBe WindowResult.Invalid
                }
            }
        }

        // Feature: kingmoth, Property 28: Bracket construction
        test("Property 28: the bracket holds exactly the players with energy, or is cancelled below two") {
            checkAll(config, Arb.list(Arb.int(0..50), 0..12)) { energies ->
                val pools = energies.mapIndexed { i, e -> "p$i" to derived(e) }.toMap()
                val eligible = pools.filterValues { it.energy > 0 }.keys
                when (val build = Bracket.build(pools)) {
                    is BracketBuild.Built -> build.entries.map { it.accountId }.toSet() shouldBe eligible
                    BracketBuild.Cancelled -> (eligible.size < 2) shouldBe true
                }
            }
        }

        // Feature: kingmoth, Property 29: Bracket progression
        test("Property 29: losers are eliminated, winners carry values, and one winner remains") {
            checkAll(
                config,
                Arb.int(2..16),
                Arb.list(Arb.boolean(), 64..64),
                Arb.list(Arb.int(1..50), 64..64),
            ) { n, coin, left ->
                var entries =
                    (
                        Bracket.build(
                            (0 until n).associate { "p$it" to derived(10 + it) },
                        ) as BracketBuild.Built
                    ).entries
                var draw = 0
                while (Bracket.winner(entries) == null) {
                    Bracket.pairings(entries).filter { it.second != null }.forEach { (a, b) ->
                        val second = checkNotNull(b)
                        val winner = if (coin[draw % 64]) a else second
                        val health = left[draw % 64]
                        draw++
                        entries = Bracket.resolve(entries, a, second, MatchResolution.Played(winner, health, health))
                        entries.single { it.accountId == winner }.health shouldBe health
                        entries.single { it.accountId == (if (winner == a) second else a) }.eliminated shouldBe true
                    }
                }
                entries.count { !it.eliminated } shouldBe 1
            }
        }

        // Feature: kingmoth, Property 30: No-show resolution
        test("Property 30: a lone joiner wins, and two no-shows eliminate both") {
            val limit = game.timeouts.bracketJoinSeconds * 1000
            checkAll(config, Arb.long(0L..300_000L).orNull(), Arb.long(0L..300_000L).orNull()) { a, b ->
                val inA = a != null && a <= limit
                val inB = b != null && b <= limit
                val result = Bracket.noShow("a", a, "b", b, limit)
                when {
                    inA && inB -> result shouldBe null
                    inA -> result shouldBe MatchResolution.NoShow("a")
                    inB -> result shouldBe MatchResolution.NoShow("b")
                    else -> result shouldBe MatchResolution.BothNoShow
                }
            }
        }

        // Feature: kingmoth, Property 31: Ranked pairing
        test("Property 31: the opponent has the smallest rating gap, then the longest wait") {
            checkAll(
                config,
                Arb.int(0..3000),
                Arb.list(Arb.int(0..3000), 1..20),
                Arb.list(Arb.long(0L..1000L), 20..20),
            ) { r, ratings, waits ->
                val queue = ratings.mapIndexed { i, rating -> QueuedPlayer("q$i", rating, waits[i]) }
                val picked = checkNotNull(Pairing.pick(QueuedPlayer("me", r, 0), queue))
                val best = queue.minOf { abs(it.rating - r) }
                abs(picked.rating - r) shouldBe best
                picked.enqueuedAtMs shouldBe queue.filter { abs(it.rating - r) == best }.minOf { it.enqueuedAtMs }
            }
        }

        // Feature: kingmoth, Property 32: Rating update
        test("Property 32: new ratings are whole, never negative, follow Elo, and move the right way") {
            checkAll(config, Arb.int(0..4000), Arb.int(0..4000)) { w, l ->
                val (nw, nl) = RatingFormula.update(w, l, game.rating)
                (nw >= w && nl in 0..l) shouldBe true
                val expected = RatingFormula.expected(w, l, game.rating.scale)
                (abs(nw - (w + game.rating.kFactor * (1 - expected))) <= 0.5 + 1e-9) shouldBe true
            }
        }

        // Feature: kingmoth, Property 33: Leaderboard ordering
        test("Property 33: descending rating, ties by earlier time reached") {
            checkAll(config, Arb.list(Arb.int(0..50), 0..30), Arb.list(Arb.long(0L..100L), 30..30)) { ratings, times ->
                val entries = ratings.mapIndexed { i, rating -> LeaderboardEntry("a$i", "u$i", rating, times[i]) }
                Leaderboard.order(entries).zipWithNext().forEach { (x, y) ->
                    (x.rating > y.rating || (x.rating == y.rating && x.reachedAtMs <= y.reachedAtMs)) shouldBe true
                }
            }
        }

        // Feature: kingmoth, Property 35: Queue cancellation
        test("Property 35: cancelling removes only that player and keeps everyone else in order") {
            checkAll(config, Arb.list(Arb.int(0..3000), 1..20), Arb.int(0..19)) { ratings, index ->
                val queue = ratings.mapIndexed { i, r -> QueuedPlayer("q$i", r, i.toLong()) }
                val target = queue[index % queue.size]
                Pairing.cancel(queue, target.accountId) shouldBe queue.filter { it != target }
            }
        }

        // Feature: kingmoth, Property 36: Sprint timer validation
        test("Property 36: accepted exactly when 60..86400 seconds and a whole number of minutes") {
            checkAll(config, Arb.long(-1000L..100_000L)) { seconds ->
                val ok = seconds in 60..86_400 && seconds % 60 == 0L
                (DuelRules.validateSprint(seconds, game.timeouts) == null) shouldBe ok
            }
        }

        // Feature: kingmoth, Property 37: Duel invitation expiry
        test("Property 37: an invitation is valid only within 10 minutes of delivery") {
            checkAll(config, Arb.long(0L..1_000_000L), Arb.long(0L..2_000_000L)) { delivered, now ->
                DuelRules.invitationValid(delivered, now, game.timeouts) shouldBe
                    (now >= delivered && now - delivered <= 600_000)
            }
        }

        // Feature: kingmoth, Property 38: Duel outcome resolution
        test("Property 38: zero Reps is a draw, and a player missing past 300 s forfeits") {
            checkAll(
                config,
                Arb.int(0..50),
                Arb.int(0..50),
                Arb.long(0L..600_000L).orNull(),
                Arb.long(0L..600_000L).orNull(),
            ) { ra, rb, ca, cb ->
                val outcome = DuelRules.outcome(DuelPlayer("a", ra, ca), DuelPlayer("b", rb, cb), 0, game.timeouts)
                val inA = ca != null && ca <= 300_000
                val inB = cb != null && cb <= 300_000
                when {
                    ra == 0 && rb == 0 -> outcome shouldBe DuelOutcome.Draw
                    inA && !inB -> outcome shouldBe DuelOutcome.Forfeit("a")
                    inB && !inA -> outcome shouldBe DuelOutcome.Forfeit("b")
                }
            }
        }

        // Feature: kingmoth, Property 39: Username validation and uniqueness
        test("Property 39: accepted exactly when 3 to 20 letters, digits or underscores and not taken ignoring case") {
            val taken = setOf("kingmoth", "player_1")
            checkAll(config, Arb.string(0..25)) { name ->
                val problem = UsernameValidator.problem(name) { it in taken }
                val valid =
                    name.length in 3..20 && name.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '_' }
                val free = name.lowercase() !in taken
                (problem == null) shouldBe (valid && free)
            }
            UsernameValidator.problem("KingMoth") { it in taken } shouldBe UsernameProblem.Taken
            UsernameValidator.problem("ab") { false } shouldBe UsernameProblem.TooShort(3)
        }

        // Feature: kingmoth, Property 40: Disconnect window
        test("Property 40: a reconnect is allowed only within 30 s of the drop") {
            checkAll(config, Arb.long(0L..1_000_000L), Arb.long(0L..1_100_000L)) { dropped, now ->
                Reconnect.allowed(dropped, now, game.timeouts) shouldBe (now >= dropped && now - dropped <= 30_000)
            }
        }
    })
