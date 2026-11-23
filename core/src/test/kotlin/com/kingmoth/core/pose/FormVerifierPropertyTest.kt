package com.kingmoth.core.pose

import com.kingmoth.core.model.Exercise
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.double
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll

private val config = PropTestConfig(iterations = 150)

/** One full cycle: top, down to [depth], top, with [steps] frames each way. */
private fun cycle(
    depth: Double,
    steps: Int,
): List<Double> {
    val down = (0..steps).map { 170.0 - (170.0 - depth) * it / steps }
    return down + down.reversed().drop(1)
}

private fun repsOf(events: List<TrackerEvent>) = events.filterIsInstance<TrackerEvent.RepCounted>()

class FormVerifierPropertyTest :
    FunSpec({
        // Feature: kingmoth, Property 8: Movement cycle counting
        test("Property 8: a valid slow cycle counts once, a shallow one names the fault, a fast one is too fast") {
            checkAll(
                config,
                Arb.double(40.0, 89.0, includeNaNs = false),
                Arb.double(91.0, 99.0, includeNaNs = false),
                Arb.int(
                    4..20,
                ),
            ) { deep, shallow, steps ->
                val verifier = cycleVerifier()
                val slow = 1_000L / steps + 30
                val (good, goodEvents) =
                    run(
                        verifier,
                        TrackerState.start(Exercise.PUSHUP),
                        framesFor(cycle(deep, steps), 0, slow),
                    )
                good.reps shouldBe 1
                repsOf(goodEvents).size shouldBe 1

                val (bad, badEvents) =
                    run(
                        verifier,
                        TrackerState.start(Exercise.PUSHUP),
                        framesFor(cycle(shallow, steps), 0, slow),
                    )
                bad.reps shouldBe 0
                badEvents.filterIsInstance<TrackerEvent.RepRejected>().map { it.fault } shouldContain "shallow_depth"

                val (fast, fastEvents) =
                    run(
                        verifier,
                        TrackerState.start(Exercise.PUSHUP),
                        framesFor(cycle(deep, steps), 0, 1),
                    )
                fast.reps shouldBe 0
                fastEvents.filterIsInstance<TrackerEvent.RepTooFast>().size shouldBe 1
            }
        }

        test("Property 8: a partial movement that returns to the start is rejected and counts nothing") {
            checkAll(config, Arb.double(110.0, 150.0, includeNaNs = false)) { partial ->
                val angles = listOf(170.0, 165.0, partial, 165.0, 170.0)
                val (state, events) =
                    run(
                        cycleVerifier(),
                        TrackerState.start(Exercise.SQUAT),
                        framesFor(angles, 0, 200),
                    )
                state.reps shouldBe 0
                events.filterIsInstance<TrackerEvent.RepRejected>().map { it.fault } shouldContain "shallow_depth"
            }
        }

        // Feature: kingmoth, Property 7: Hold model
        test("Property 7: Hold_Time equals the in-tolerance time and Reps are floor(hold / interval)") {
            checkAll(config, Arb.list(Arb.boolean(), 10..200), Arb.long(50L..400L)) { valid, stepMs ->
                val angles = valid.map { if (it) 175.0 else 150.0 }
                val (state, events) =
                    run(
                        holdVerifier(),
                        TrackerState.start(Exercise.PLANK),
                        framesFor(angles, 0, stepMs),
                    )
                // Time accrues between consecutive valid frames only.
                val expected = valid.zipWithNext().count { (a, b) -> a && b } * stepMs
                state.holdMs shouldBe expected
                state.reps shouldBe (expected / 10_000).toInt()
                if (valid.zipWithNext().any { (a, b) -> a && !b }) {
                    events.filterIsInstance<TrackerEvent.HoldPaused>().map { it.fault } shouldContain "sagging_hips"
                }
            }
        }

        // Feature: kingmoth, Property 9: Interruptions preserve counters
        test("Property 9: a long no-body gap or a camera stall keeps Reps and Hold_Time unchanged") {
            checkAll(config, Arb.int(40..120), Arb.long(2_001L..20_000L)) { validFrames, gap ->
                val verifier = holdVerifier()
                val before = framesFor(List(validFrames) { 175.0 }, 0, 250)
                val (held, _) = run(verifier, TrackerState.start(Exercise.PLANK), before)
                val lastMs = before.last().timestampMs
                val empty = (1..5).map { PoseFrame(lastMs + it * gap / 5, emptyList()) }
                val (afterGap, events) = run(verifier, held, empty)
                afterGap.reps shouldBe held.reps
                afterGap.holdMs shouldBe held.holdMs
                events shouldContain TrackerEvent.BodyLost
                // A frame after a camera stall with no frames at all adds no time either.
                val (stalled, _) =
                    run(
                        verifier,
                        held,
                        listOf(PoseFrame(lastMs + timeouts.cameraStallMs + gap, listOf(poseWithAngle(175.0)))),
                    )
                stalled.holdMs shouldBe held.holdMs
            }
        }

        // Feature: kingmoth, Property 10: Reposition prompt follows keypoint availability
        test("Property 10: the prompt shows only after required landmarks are missing for over 2 s") {
            checkAll(config, Arb.long(100L..6_000L)) { missingFor ->
                val frames =
                    (0..20).map { i ->
                        PoseFrame(i * missingFor / 20, listOf(poseWithAngle(170.0, visibility = 0.1)))
                    } +
                        PoseFrame(missingFor + 100, listOf(poseWithAngle(170.0)))
                val (_, events) = run(cycleVerifier(), TrackerState.start(Exercise.SQUAT), frames)
                val shown = TrackerEvent.AdjustPosition in events
                shown shouldBe (missingFor > timeouts.repositionPromptMs)
                if (shown) events shouldContain TrackerEvent.PositionOk
            }
        }

        // Feature: kingmoth, Property 11: Invalid camera source discards later Reps only
        test("Property 11: only Reps before the detection time are kept") {
            checkAll(config, Arb.list(Arb.long(0L..100_000L), 0..50), Arb.long(0L..100_000L)) { times, detectedAt ->
                FormVerifier.keepBefore(times, detectedAt) shouldBe times.filter { it < detectedAt }
            }
        }

        // Feature: kingmoth, Property 12: Closest person is tracked
        test("Property 12: the largest torso is tracked and a notice is raised for multiple people") {
            checkAll(config, Arb.list(Arb.double(0.5, 3.0, includeNaNs = false), 2..5)) { scales ->
                val poses = scales.map { poseWithAngle(170.0, scale = it) }
                FormVerifier.closest(poses) shouldBe poses.maxBy { it.torsoArea }
                val (_, events) = run(cycleVerifier(), TrackerState.start(Exercise.SQUAT), listOf(PoseFrame(0, poses)))
                events shouldContain TrackerEvent.MultiplePeople
            }
        }

        // Feature: kingmoth, Property 13: Exercise selection resets counters
        test("Property 13: selecting any exercise starts with 0 Reps and 0 Hold_Time") {
            checkAll(config, Arb.enum<Exercise>()) { exercise ->
                val state = TrackerState.start(exercise)
                state.reps shouldBe 0
                state.holdMs shouldBe 0
                state.exercise shouldBe exercise
            }
        }

        // Feature: kingmoth, Property 43: Camera switch preserves counters
        test("Property 43: a switch only changes the source, so the next frames continue from the same counts") {
            checkAll(config, Arb.int(1..5)) { cycles ->
                val angles = (1..cycles).flatMap { cycle(60.0, 8) }
                val (state, _) = run(cycleVerifier(), TrackerState.start(Exercise.PUSHUP), framesFor(angles, 0, 100))
                // After a switch the tracker keeps its state object; frames from the other lens continue counting.
                val resumeAt = angles.size * 100L + 500
                val (after, _) = run(cycleVerifier(), state, framesFor(cycle(60.0, 8), resumeAt, 100))
                after.reps shouldBe state.reps + 1
            }
        }

        // Feature: kingmoth, Property 42: Caterpillar anchor stays beside the body
        test("Property 42: the anchor is on screen, outside the torso, on the side with more room") {
            checkAll(config, Arb.double(0.3, 2.0, includeNaNs = false)) { scale ->
                val pose = poseWithAngle(170.0, scale = scale)
                val point = CaterpillarAnchor.place(pose, offsetFraction = 0.6, margin = 0.05)
                val box = pose.torsoBox()
                val roomLeft = box.minX
                val roomRight = 1.0 - box.maxX
                if (point != null) {
                    (point.x in 0.0..1.0 && point.y in 0.0..1.0) shouldBe true
                    (point.x > box.maxX || point.x < box.minX) shouldBe true
                    if (roomRight >=
                        roomLeft
                    ) {
                        (point.x > box.maxX) shouldBe true
                    } else {
                        (point.x < box.minX) shouldBe true
                    }
                } else {
                    // No room: the torso reaches the margin on its roomier side.
                    (maxOf(roomLeft, roomRight) <= 0.05 + 1e-9).shouldBe(true)
                }
            }
            CaterpillarAnchor.place(poseWithAngle(170.0), 0.6, 0.05).shouldNotBeNull()
        }

        test("hold events never report a Rep twice") {
            val (_, events) =
                run(
                    holdVerifier(),
                    TrackerState.start(Exercise.WALL_SIT),
                    framesFor(List(130) { 175.0 }, 0, 250),
                )
            val counts = repsOf(events).map { it.totalReps }
            counts shouldBe counts.distinct()
            counts shouldNotContain 0
        }
    })
