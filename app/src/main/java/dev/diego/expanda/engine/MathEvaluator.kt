package dev.diego.expanda.engine

import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.abs
import kotlin.math.pow

object MathEvaluator {
    private const val MAX_DEPTH = 64

    fun evaluate(expression: String): Result<Double> =
        evaluateDecimal(expression).map { decimal ->
            val asDouble = decimal.toDouble()
            require(asDouble.isFinite()) { "Result is not finite" }
            asDouble
        }

    fun evaluateDecimal(expression: String): Result<BigDecimal> = runCatching {
        Parser(expression).parse()
    }

    private class Parser(private val source: String) {
        private var index = 0
        private var depth = 0

        fun parse(): BigDecimal {
            require(source.isNotBlank()) { "Expression is empty" }
            val result = expression()
            skipWhitespace()
            require(index == source.length) { "Unexpected '${source[index]}' at position $index" }
            return result.stripTrailingZeros()
        }

        private inline fun <T> withDepth(block: () -> T): T {
            require(depth < MAX_DEPTH) { "Expression nesting exceeds max depth ($MAX_DEPTH)" }
            depth++
            return try {
                block()
            } finally {
                depth--
            }
        }

        private fun expression(): BigDecimal = withDepth {
            var value = term()
            while (true) {
                skipWhitespace()
                value = when {
                    consume('+') -> value.add(term(), MathContext.DECIMAL128)
                    consume('-') -> value.subtract(term(), MathContext.DECIMAL128)
                    else -> return@withDepth value
                }
            }
            @Suppress("UNREACHABLE_CODE")
            value
        }

        private fun term(): BigDecimal {
            var value = unary()
            while (true) {
                skipWhitespace()
                value = when {
                    consume('*') -> value.multiply(unary(), MathContext.DECIMAL128)
                    consume('/') -> {
                        val divisor = unary()
                        require(divisor.compareTo(BigDecimal.ZERO) != 0) { "Division by zero" }
                        value.divide(divisor, MathContext.DECIMAL128)
                    }
                    consume('%') -> {
                        val divisor = unary()
                        require(divisor.compareTo(BigDecimal.ZERO) != 0) { "Modulo by zero" }
                        value.remainder(divisor, MathContext.DECIMAL128)
                    }
                    else -> return value
                }
            }
        }

        private fun power(): BigDecimal {
            val base = primary()
            skipWhitespace()
            if (!consume('^')) return base
            val exponent = unary()
            val asInt = runCatching { exponent.intValueExact() }.getOrNull()
            if (asInt != null && abs(asInt) <= 1_000) {
                return if (asInt >= 0) {
                    base.pow(asInt, MathContext.DECIMAL128)
                } else {
                    BigDecimal.ONE.divide(base.pow(-asInt, MathContext.DECIMAL128), MathContext.DECIMAL128)
                }
            }
            val result = base.toDouble().pow(exponent.toDouble())
            require(result.isFinite()) { "Power result is not finite" }
            return BigDecimal.valueOf(result)
        }

        private fun unary(): BigDecimal = withDepth {
            skipWhitespace()
            when {
                consume('+') -> unary()
                consume('-') -> unary().negate()
                else -> power()
            }
        }

        private fun primary(): BigDecimal = withDepth {
            skipWhitespace()
            when {
                consume('(') -> expression().also {
                    skipWhitespace()
                    require(consume(')')) { "Missing ')'" }
                }
                else -> number()
            }
        }

        private fun number(): BigDecimal {
            skipWhitespace()
            val start = index
            var seenDot = false
            while (index < source.length) {
                val c = source[index]
                if (c.isDigit()) {
                    index++
                } else if (c == '.' && !seenDot) {
                    seenDot = true
                    index++
                } else {
                    break
                }
            }
            require(start != index) { "Expected a number at position $index" }
            val token = source.substring(start, index)
            require(token != ".") { "Invalid number '.' at position $start" }
            return BigDecimal(token)
        }

        private fun consume(expected: Char): Boolean {
            if (index < source.length && source[index] == expected) {
                index++
                return true
            }
            return false
        }

        private fun skipWhitespace() {
            while (index < source.length && source[index].isWhitespace()) index++
        }
    }
}
