package com.example.core.tools

import com.example.ui.state.DecryptedMemory
import java.util.Locale

data class SensitiveDataCheckResult(
    val isSensitive: Boolean,
    val reason: String = ""
)

/**
 * Protects user privacy by blocking passwords, OTPs, PINs, CVVs, and payment card numbers
 * from ever being saved into Maya's Memory store, AND ranks relevant memories for recall
 * and system-prompt context injection.
 */
object SensitiveDataFilter {

    private val PASSWORD_KEYWORD_REGEX = Regex(
        """\b(password|passwd|pwd|passcode|secret\s*key|api\s*key|private\s*key|master\s*key|login\s*pin|atm\s*pin|upi\s*pin|mpin|tpin|cvv|cvc|security\s*code|पासवर्ड|पिन)\b""",
        RegexOption.IGNORE_CASE
    )

    private val OTP_REGEX = Regex(
        """\b(otp|one[\s-]*time[\s-]*(?:password|code|pin)|verification\s*code|ओटीपी)\b""",
        RegexOption.IGNORE_CASE
    )

    private val CARD_KEYWORD_REGEX = Regex(
        """\b(credit\s*card|debit\s*card|card\s*number|card\s*no|visa|mastercard|rupay|amex|bank\s*account\s*(?:no|number)|ifsc|routing\s*number|ssn|social\s*security|aadhaar|aadhar|pan\s*card|कार्ड\s*नंबर)\b""",
        RegexOption.IGNORE_CASE
    )

    // Matches 13 to 19 digits possibly separated by spaces or hyphens (credit/debit cards)
    private val LONG_CARD_NUMBER_REGEX = Regex("""(?<!\d)(?:\d[\s\-]?){13,19}(?!\d)""")

    // Matches explicit "pin is 1234" or "code is 482910"
    private val PIN_ASSIGNMENT_REGEX = Regex(
        """\b(?:pin|passcode|code|cvv|otp)\s*(?:is|=|:|hai|है)?\s*\d{3,8}\b""",
        RegexOption.IGNORE_CASE
    )

    fun inspect(text: String): SensitiveDataCheckResult {
        val cleaned = text.trim()
        if (cleaned.isBlank()) return SensitiveDataCheckResult(false)

        if (OTP_REGEX.containsMatchIn(cleaned)) {
            return SensitiveDataCheckResult(
                isSensitive = true,
                reason = "OTPs and verification codes cannot be saved to memory for your security."
            )
        }
        if (PASSWORD_KEYWORD_REGEX.containsMatchIn(cleaned) || PIN_ASSIGNMENT_REGEX.containsMatchIn(cleaned)) {
            return SensitiveDataCheckResult(
                isSensitive = true,
                reason = "Passwords, PINs, and CVVs cannot be saved to memory for your security."
            )
        }
        if (CARD_KEYWORD_REGEX.containsMatchIn(cleaned) && cleaned.count { it.isDigit() } >= 4) {
            return SensitiveDataCheckResult(
                isSensitive = true,
                reason = "Card or financial account numbers cannot be saved to memory for your security."
            )
        }

        // Check for standalone 13-19 digit payment card sequence (Luhn check or 16-digit card pattern)
        LONG_CARD_NUMBER_REGEX.findAll(cleaned).forEach { match ->
            val digits = match.value.filter { it.isDigit() }
            if (digits.length in 13..19 && (passesLuhn(digits) || digits.length == 16)) {
                return SensitiveDataCheckResult(
                    isSensitive = true,
                    reason = "Card numbers cannot be saved to memory for your security."
                )
            }
        }

        return SensitiveDataCheckResult(false)
    }

    private fun passesLuhn(digits: String): Boolean {
        var sum = 0
        var alternate = false
        for (i in digits.length - 1 downTo 0) {
            var n = digits[i] - '0'
            if (alternate) {
                n *= 2
                if (n > 9) n -= 9
            }
            sum += n
            alternate = !alternate
        }
        return sum % 10 == 0
    }

    /**
     * Ranks memories by relevance to a query (token overlap + importance + recency)
     * so Maya loads the most pertinent facts into every prompt and answers recall queries cleanly.
     */
    fun rankRelevantMemories(
        query: String,
        memories: List<DecryptedMemory>,
        limit: Int = 10
    ): List<DecryptedMemory> {
        if (memories.isEmpty()) return emptyList()
        val cleanQuery = query.trim().lowercase(Locale.US)
        if (cleanQuery.isBlank()) {
            return memories
                .sortedWith(compareByDescending<DecryptedMemory> { it.importance }.thenByDescending { it.updatedAtMillis })
                .take(limit)
        }

        val stopWords = setOf(
            "what", "do", "you", "know", "about", "me", "my", "did", "i", "tell",
            "the", "is", "are", "a", "an", "to", "of", "for", "in", "on", "with",
            "mere", "baare", "mein", "kya", "pata", "hai", "tumhe", "aapko", "maine", "bataya"
        )
        val tokens = cleanQuery.split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 2 && it !in stopWords }
            .distinct()

        if (tokens.isEmpty()) {
            return memories
                .sortedWith(compareByDescending<DecryptedMemory> { it.importance }.thenByDescending { it.updatedAtMillis })
                .take(limit)
        }

        return memories.map { mem ->
            val hay = "${mem.category} ${mem.text}".lowercase(Locale.US)
            val exactBonus = if (hay.contains(cleanQuery)) 30 else 0
            val tokenHits = tokens.count { hay.contains(it) } * 12
            val score = exactBonus + tokenHits + mem.importance
            score to mem
        }.sortedWith(
            compareByDescending<Pair<Int, DecryptedMemory>> { it.first }
                .thenByDescending { it.second.updatedAtMillis }
        ).take(limit).map { it.second }
    }

    fun findMatchingMemories(query: String, memories: List<DecryptedMemory>): List<DecryptedMemory> {
        val cleanQuery = query.trim().lowercase(Locale.US)
        if (cleanQuery.isBlank() ||
            cleanQuery.contains("about me") ||
            cleanQuery.contains("everything") ||
            cleanQuery.contains("all") ||
            cleanQuery.contains("mere baare") ||
            cleanQuery.contains("मेरे बारे")
        ) {
            return memories.sortedByDescending { it.updatedAtMillis }
        }

        val stopWords = setOf(
            "what", "did", "i", "tell", "you", "about", "my", "the", "a", "an",
            "forget", "delete", "remove", "bhool", "jao", "hatao", "memory", "that"
        )
        val tokens = cleanQuery.split(Regex("[^\\p{L}\\p{N}]+"))
            .filter { it.length >= 2 && it !in stopWords }
            .distinct()

        if (tokens.isEmpty()) {
            return memories.filter { it.text.contains(cleanQuery, ignoreCase = true) }
        }

        return memories.mapNotNull { mem ->
            val hay = "${mem.category} ${mem.text}".lowercase(Locale.US)
            val hits = tokens.count { hay.contains(it) }
            if (hits > 0) hits to mem else null
        }.sortedWith(
            compareByDescending<Pair<Int, DecryptedMemory>> { it.first }
                .thenByDescending { it.second.updatedAtMillis }
        ).map { it.second }
    }
}
