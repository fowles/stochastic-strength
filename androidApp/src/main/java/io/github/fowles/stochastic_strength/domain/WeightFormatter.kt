package io.github.fowles.stochastic_strength.domain

import io.github.fowles.stochastic_strength.data.model.WeightUnit
import io.github.fowles.stochastic_strength.util.Decimal
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

object WeightFormatter {
    /** Absorbs float noise at exact grid multiples (unit conversion, rep-max inverse). */
    const val GRID_EPSILON = 1e-4f

    fun formatQuantity(reps: Int, isTimed: Boolean): String =
        if (isTimed) "${reps}s" else "$reps reps"

    fun format(kg: Float, unit: WeightUnit): String {
        return if (unit == WeightUnit.KG) {
            "${Decimal.format(kg, 1)} kg"
        } else {
            "${Decimal.format(unit.fromKg(kg), 0)} lbs"
        }
    }

    /**
     * Whether [aKg] and [bKg] are different weights once displayed in [unit] — the same nominal
     * weight reached by different arithmetic (e.g. [round] vs [roundDown] landing on the same grid
     * point via a different unit-conversion path) compares equal here even when the underlying
     * floats aren't bit-identical. Compares the formatted text rather than a raw epsilon so it can
     * never disagree with what the screen actually shows.
     */
    fun differsOnGrid(aKg: Float, bKg: Float, unit: WeightUnit): Boolean =
        format(aKg, unit) != format(bKg, unit)

    // Snaps to the nearest 10 kg (or 10 lb) when within 12%, otherwise 5 kg / 5 lb.
    // Avoids fractional plates (1.25/2.5 kg, 2.5 lb) in warmup sets where precision doesn't matter.
    fun roundForWarmup(kg: Float, unit: WeightUnit): Float {
        return if (unit == WeightUnit.KG) {
            val nearest10 = (kg / 10f).roundToInt() * 10f
            if (nearest10 > 0f && abs(nearest10 - kg) / kg <= 0.12f) nearest10
            else (kg / 5f).roundToInt() * 5f
        } else {
            val lbs = unit.fromKg(kg)
            // Bar is 45 lb; plate-loaded weights always end in 5 (45, 55, 65 ...).
            val nearest = ((lbs - 5f) / 10f).roundToInt() * 10f + 5f
            unit.toKg(nearest)
        }
    }

    fun round(kg: Float, unit: WeightUnit): Float {
        return if (unit == WeightUnit.KG) {
            (kg / 2.5f).roundToInt() * 2.5f
        } else {
            val lbs = unit.fromKg(kg)
            val roundedLbs = (lbs / 5f).roundToInt() * 5f
            unit.toKg(roundedLbs)
        }
    }

    /**
     * Rounds DOWN to the prescription grid (2.5 kg / 5 lb). Used when a policy cap binds so grid
     * rounding can never push a prescription back above a demonstrated cap (the round-up-at-grid
     * edge bug). Epsilon absorbs unit-conversion float noise at exact grid multiples.
     */
    fun roundDown(kg: Float, unit: WeightUnit): Float {
        return if (unit == WeightUnit.KG) {
            floor(kg / 2.5f + GRID_EPSILON) * 2.5f
        } else {
            val lbs = unit.fromKg(kg)
            unit.toKg(floor(lbs / 5f + GRID_EPSILON) * 5f)
        }
    }

    /** Smallest rounded increment for the user's weight unit, in kg. */
    fun minIncrement(unit: WeightUnit): Float =
        if (unit == WeightUnit.KG) 2.5f else unit.toKg(5f)

    /** A user-entered weight snapped to the grid, never below one increment. */
    fun clampToGrid(kg: Float, unit: WeightUnit): Float =
        round(kg, unit).coerceAtLeast(minIncrement(unit))

    /** Whether [kg] is already at the grid floor, so a "−" tap could only stay put. */
    fun atFloor(kg: Float, unit: WeightUnit): Boolean =
        round(kg, unit) <= minIncrement(unit) + GRID_EPSILON

    /** [kg] moved [steps] grid increments (±1 for a stepper tap), never below one increment. */
    fun step(kg: Float, steps: Int, unit: WeightUnit): Float =
        clampToGrid(round(kg, unit) + steps * minIncrement(unit), unit)

    fun platesPerSide(weightKg: Float, unit: WeightUnit): String? {
        return when (unit) {
            WeightUnit.KG -> {
                val bar = 20f
                if (weightKg <= bar) return null
                val perSide = (weightKg - bar) / 2f
                val result = distributeWeights(perSide, listOf(20f, 15f, 10f, 5f, 2.5f, 1.25f), "kg") ?: return null
                "Bar + $result per side"
            }
            WeightUnit.LBS -> {
                val lbs = unit.fromKg(weightKg)
                val bar = 45f
                if (lbs <= bar) return null
                val perSide = (lbs - bar) / 2f
                val result = distributeWeights(perSide, listOf(45f, 35f, 25f, 10f, 5f, 2.5f), "lb") ?: return null
                "Bar + $result per side"
            }
        }
    }

    private fun distributeWeights(perSide: Float, plates: List<Float>, suffix: String): String? {
        val parts = mutableListOf<String>()
        var remaining = perSide
        for (plate in plates) {
            val count = (remaining / plate + 0.001f).toInt()
            if (count > 0) {
                val w = if (plate % 1f == 0f) plate.toInt().toString() else Decimal.format(plate, 1)
                parts.add(if (count > 1) "${count}× $w $suffix" else "$w $suffix")
                remaining -= plate * count
            }
        }
        if (remaining > 0.2f) return null
        return parts.joinToString(" + ").ifEmpty { null }
    }
}
