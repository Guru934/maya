package com.example.core.tools

import java.text.DecimalFormat
import java.util.Locale
import kotlin.math.pow

data class CalculationResult(
    val success: Boolean,
    val formattedAnswer: String,
    val numericValue: Double? = null
)

/**
 * Safe on-device calculator and unit converter (no dynamic code loading).
 * Supports arithmetic (+, -, *, /, ^, (), %), percentages ("15% of 2400"),
 * and common length, weight, temperature, volume, time, and data conversions.
 */
object CalculatorUnitConverter {

    private val NUMBER_FORMAT = DecimalFormat("#,##0.####")

    fun evaluate(rawInput: String): CalculationResult {
        val text = rawInput.trim()
        if (text.isBlank()) return CalculationResult(false, "Please provide a math expression or unit conversion.")

        // 1. Try Unit Conversion first (e.g., "convert 10 km to miles", "98.6 F to C", "5 kg in pounds")
        tryUnitConversion(text)?.let { return it }

        // 2. Try "X% of Y"
        Regex("""(\d+(?:\.\d+)?)\s*(?:%|percent)\s+of\s+(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)
            .find(text)?.let { match ->
                val pct = match.groupValues[1].toDoubleOrNull()
                val base = match.groupValues[2].toDoubleOrNull()
                if (pct != null && base != null) {
                    val ans = (pct / 100.0) * base
                    return CalculationResult(
                        success = true,
                        formattedAnswer = "${formatNum(pct)}% of ${formatNum(base)} = ${formatNum(ans)}",
                        numericValue = ans
                    )
                }
            }

        // 3. Arithmetic expression parsing (safe recursive descent)
        val normalized = text
            .replace(Regex("""^(?:calculate|compute|what\s+is|what's|how\s+much\s+is|solve)\s+""", RegexOption.IGNORE_CASE), "")
            .replace("×", "*")
            .replace("÷", "/")
            .replace("−", "-")
            .replace(Regex("""\bplus\b""", RegexOption.IGNORE_CASE), "+")
            .replace(Regex("""\bminus\b""", RegexOption.IGNORE_CASE), "-")
            .replace(Regex("""\b(?:times|multiplied\s+by|into)\b""", RegexOption.IGNORE_CASE), "*")
            .replace(Regex("""\b(?:divided\s+by|over)\b""", RegexOption.IGNORE_CASE), "/")
            .replace(Regex("""\bto\s+the\s+power\s+of\b""", RegexOption.IGNORE_CASE), "^")
            .replace(",", "")
            .trim(' ', '?', '=', '.')

        if (!Regex("""^[0-9+\-*/^().%\s]+$""").matches(normalized) || !normalized.any { it.isDigit() }) {
            return CalculationResult(false, "Couldn't evaluate \"$text\". Try something like \"25 * 48\" or \"10 km to miles\".")
        }

        return try {
            val value = ExpressionParser(normalized).parse()
            if (value.isNaN() || value.isInfinite()) {
                CalculationResult(false, "Cannot divide by zero.")
            } else {
                CalculationResult(
                    success = true,
                    formattedAnswer = "$normalized = ${formatNum(value)}",
                    numericValue = value
                )
            }
        } catch (_: Exception) {
            CalculationResult(false, "Couldn't evaluate \"$text\".")
        }
    }

    private fun tryUnitConversion(text: String): CalculationResult? {
        val pattern = Regex(
            """(?:convert\s+)?(-?\d+(?:\.\d+)?)\s*°?\s*([a-zA-Z]+(?:\s+[a-zA-Z]+)?)\s+(?:to|in|into)\s+°?\s*([a-zA-Z]+(?:\s+[a-zA-Z]+)?)""",
            RegexOption.IGNORE_CASE
        )
        val match = pattern.find(text) ?: return null
        val value = match.groupValues[1].toDoubleOrNull() ?: return null
        val fromRaw = match.groupValues[2].trim().lowercase(Locale.US)
        val toRaw = match.groupValues[3].trim().lowercase(Locale.US)

        val fromUnit = canonicalUnit(fromRaw) ?: return null
        val toUnit = canonicalUnit(toRaw) ?: return null

        // Temperature conversions
        if (fromUnit in setOf("c", "f", "k") && toUnit in setOf("c", "f", "k")) {
            val celsius = when (fromUnit) {
                "c" -> value
                "f" -> (value - 32.0) * 5.0 / 9.0
                else -> value - 273.15
            }
            val result = when (toUnit) {
                "c" -> celsius
                "f" -> (celsius * 9.0 / 5.0) + 32.0
                else -> celsius + 273.15
            }
            return CalculationResult(
                success = true,
                formattedAnswer = "${formatNum(value)} ${unitDisplay(fromUnit)} = ${formatNum(result)} ${unitDisplay(toUnit)}",
                numericValue = result
            )
        }

        val factorTables = listOf(LENGTH_METERS, WEIGHT_GRAMS, VOLUME_ML, TIME_SECONDS, DATA_KB)
        for (table in factorTables) {
            val fromFactor = table[fromUnit]
            val toFactor = table[toUnit]
            if (fromFactor != null && toFactor != null) {
                val result = value * fromFactor / toFactor
                return CalculationResult(
                    success = true,
                    formattedAnswer = "${formatNum(value)} ${unitDisplay(fromUnit)} = ${formatNum(result)} ${unitDisplay(toUnit)}",
                    numericValue = result
                )
            }
        }
        return null
    }

    private fun canonicalUnit(raw: String): String? = when (raw) {
        "km", "kilometer", "kilometers", "kilometre", "kilometres" -> "km"
        "m", "meter", "meters", "metre", "metres" -> "m"
        "cm", "centimeter", "centimeters", "centimetre", "centimetres" -> "cm"
        "mm", "millimeter", "millimeters" -> "mm"
        "mi", "mile", "miles" -> "mi"
        "ft", "foot", "feet" -> "ft"
        "in", "inch", "inches" -> "in"
        "yd", "yard", "yards" -> "yd"

        "kg", "kilogram", "kilograms", "kilo", "kilos" -> "kg"
        "g", "gram", "grams" -> "g"
        "mg", "milligram", "milligrams" -> "mg"
        "lb", "lbs", "pound", "pounds" -> "lb"
        "oz", "ounce", "ounces" -> "oz"

        "c", "celsius", "centigrade", "deg c" -> "c"
        "f", "fahrenheit", "deg f" -> "f"
        "k", "kelvin" -> "k"

        "l", "liter", "liters", "litre", "litres" -> "l"
        "ml", "milliliter", "milliliters", "millilitre", "millilitres" -> "ml"
        "gal", "gallon", "gallons" -> "gal"
        "cup", "cups" -> "cup"

        "s", "sec", "secs", "second", "seconds" -> "s"
        "min", "mins", "minute", "minutes" -> "min"
        "h", "hr", "hrs", "hour", "hours" -> "hr"
        "day", "days" -> "day"

        "kb", "kilobyte", "kilobytes" -> "kb"
        "mb", "megabyte", "megabytes" -> "mb"
        "gb", "gigabyte", "gigabytes" -> "gb"
        "tb", "terabyte", "terabytes" -> "tb"
        else -> null
    }

    private fun unitDisplay(u: String): String = when (u) {
        "c" -> "°C"
        "f" -> "°F"
        "k" -> "K"
        "mi" -> "miles"
        "lb" -> "lbs"
        "l" -> "L"
        "ml" -> "mL"
        "kb" -> "KB"
        "mb" -> "MB"
        "gb" -> "GB"
        "tb" -> "TB"
        else -> u
    }

    private val LENGTH_METERS = mapOf(
        "km" to 1000.0,
        "m" to 1.0,
        "cm" to 0.01,
        "mm" to 0.001,
        "mi" to 1609.344,
        "ft" to 0.3048,
        "in" to 0.0254,
        "yd" to 0.9144
    )

    private val WEIGHT_GRAMS = mapOf(
        "kg" to 1000.0,
        "g" to 1.0,
        "mg" to 0.001,
        "lb" to 453.59237,
        "oz" to 28.349523125
    )

    private val VOLUME_ML = mapOf(
        "l" to 1000.0,
        "ml" to 1.0,
        "gal" to 3785.411784,
        "cup" to 236.5882365
    )

    private val TIME_SECONDS = mapOf(
        "s" to 1.0,
        "min" to 60.0,
        "hr" to 3600.0,
        "day" to 86400.0
    )

    private val DATA_KB = mapOf(
        "kb" to 1.0,
        "mb" to 1024.0,
        "gb" to 1024.0 * 1024.0,
        "tb" to 1024.0 * 1024.0 * 1024.0
    )

    private fun formatNum(value: Double): String = NUMBER_FORMAT.format(value)

    private class ExpressionParser(private val expr: String) {
        private var pos = 0

        fun parse(): Double {
            val result = parseExpression()
            skipSpaces()
            if (pos < expr.length) throw IllegalArgumentException("Unexpected character at $pos")
            return result
        }

        private fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                skipSpaces()
                x = when {
                    eat('+') -> x + parseTerm()
                    eat('-') -> x - parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parsePower()
            while (true) {
                skipSpaces()
                x = when {
                    eat('*') -> x * parsePower()
                    eat('/') -> {
                        val denom = parsePower()
                        if (denom == 0.0) Double.NaN else x / denom
                    }
                    eat('%') -> {
                        val mod = parsePower()
                        if (mod == 0.0) Double.NaN else x % mod
                    }
                    else -> return x
                }
            }
        }

        private fun parsePower(): Double {
            val base = parseFactor()
            skipSpaces()
            return if (eat('^')) base.pow(parsePower()) else base
        }

        private fun parseFactor(): Double {
            skipSpaces()
            if (eat('+')) return parseFactor()
            if (eat('-')) return -parseFactor()
            val start = pos
            val x = if (eat('(')) {
                val inner = parseExpression()
                skipSpaces()
                if (!eat(')')) throw IllegalArgumentException("Missing closing parenthesis")
                inner
            } else {
                while (pos < expr.length && (expr[pos].isDigit() || expr[pos] == '.')) pos++
                if (start == pos) throw IllegalArgumentException("Expected number at $pos")
                expr.substring(start, pos).toDouble()
            }
            return x
        }

        private fun skipSpaces() {
            while (pos < expr.length && expr[pos].isWhitespace()) pos++
        }

        private fun eat(ch: Char): Boolean {
            if (pos < expr.length && expr[pos] == ch) {
                pos++
                return true
            }
            return false
        }
    }
}
