package com.example.core.intent

/**
 * Smart bilingual (English + Hindi/Hinglish) auto-router used when the user sends
 * a natural command in General mode so they do not have to manually switch chips
 * to generate images, search nearby places on Maps, or run live web-grounded queries.
 */
sealed interface SmartAutoRoute {
    data class OpenImageStudio(val prompt: String) : SmartAutoRoute
    data class MapsGrounding(val query: String) : SmartAutoRoute
    data class SearchGrounding(val query: String) : SmartAutoRoute
    data object DeviceOrWorkspacePlanner : SmartAutoRoute
    data object StandardChat : SmartAutoRoute
}

object SmartAutoRouter {

    private val IMAGE_EN_REGEX = Regex(
        """^(?:please\s+)?(?:generate|create|draw|paint|sketch|render|make|design)\s+(?:me\s+)?(?:an?\s+)?(?:image|picture|photo|illustration|artwork|wallpaper|poster|logo|drawing|painting)(?:\s+(?:of|showing|about|depicting|with))?\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )

    private val IMAGE_DRAW_DIRECT_REGEX = Regex(
        """^(?:please\s+)?(?:draw|paint|sketch)\s+(?:me\s+)?(.+)$""",
        RegexOption.IGNORE_CASE
    )

    private val IMAGE_HI_PREFIX_REGEX = Regex(
        """^(?:एक\s+)?(?:इमेज|तस्वीर|फोटो|चित्र|पेंटिंग|पोस्टर)\s+(?:बनाओ|बनाइए|जनरेट\s+करो)\s*[:\-]?\s*(.+)$""",
        RegexOption.IGNORE_CASE
    )

    private val IMAGE_HI_SUFFIX_REGEX = Regex(
        """^(.+?)\s+(?:की\s+|का\s+)?(?:इमेज|तस्वीर|फोटो|चित्र|पेंटिंग|image|picture|photo)\s+(?:बनाओ|बनाइए|banao|bana\s+do|generate\s+karo)$""",
        RegexOption.IGNORE_CASE
    )

    private val MAPS_PATTERNS = listOf(
        Regex("""\b(?:near\s+me|nearby|around\s+here|closest|nearest|close\s+to\s+me)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:restaurants?|cafes?|coffee\s+shops?|hospitals?|pharmacies?|pharmacy|atms?|hotels?|parks?|petrol\s+pumps?|gas\s+stations?|ev\s+chargers?|charging\s+stations?|bookstores?|gyms?)\s+(?:in|near|around)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:directions\s+to|how\s+far\s+is|open\s+now\s+near)\b""", RegexOption.IGNORE_CASE),
        Regex("""(?:मेरे\s+पास|पास\s+में|नजदीकी|नज़दीकी|आसपास|mere\s+paas|paas\s+mein|aaspaas|nazdeeki)""", RegexOption.IGNORE_CASE)
    )

    private val SEARCH_PATTERNS = listOf(
        Regex("""\b(?:latest\s+news|today'?s\s+(?:news|weather|headlines|score)|current\s+(?:weather|price|news|score|exchange\s+rate)|live\s+score|breaking\s+news|weather\s+(?:in|for|today)|stock\s+price\s+of|who\s+won\s+(?:today|yesterday|last\s+night))\b""", RegexOption.IGNORE_CASE),
        Regex("""(?:आज\s+की\s+(?:ताज़ा\s+)?खबर|ताज़ा\s+समाचार|आज\s+का\s+मौसम|लाइव\s+स्कोर|aaj\s+ka\s+mausam|aaj\s+ki\s+khabar|taaza\s+samachar)""", RegexOption.IGNORE_CASE)
    )

    private val WORKSPACE_OR_DEVICE_HINTS = listOf(
        "schedule", "calendar", "meeting", "email", "gmail",
        "whatsapp", "call ", "dial", "open ", "launch ",
        "play store", "youtube", "keep note", "save note",
        "search vault", "workspace briefing", "remind me", "reminder", "task",
        "remember ", "yaad ", "forget ", "brief me", "flashlight", "torch",
        "volume", "battery", "clipboard", "snooze",
        "कैलेंडर", "ईमेल", "मीटिंग", "रिमाइंडर", "याद", "टॉर्च", "बैटरी"
    )

    fun classify(rawInput: String): SmartAutoRoute {
        val text = rawInput.trim()
        if (text.isBlank()) return SmartAutoRoute.StandardChat

        // 1. Image Generation / Artwork auto-routing
        IMAGE_EN_REGEX.find(text)?.let { match ->
            val prompt = match.groupValues[1].trim()
            if (prompt.length >= 2) return SmartAutoRoute.OpenImageStudio(prompt)
        }
        IMAGE_HI_PREFIX_REGEX.find(text)?.let { match ->
            val prompt = match.groupValues[1].trim()
            if (prompt.length >= 2) return SmartAutoRoute.OpenImageStudio(prompt)
        }
        IMAGE_HI_SUFFIX_REGEX.find(text)?.let { match ->
            val prompt = match.groupValues[1].trim()
            if (prompt.length >= 2) return SmartAutoRoute.OpenImageStudio(prompt)
        }
        IMAGE_DRAW_DIRECT_REGEX.find(text)?.let { match ->
            val prompt = match.groupValues[1].trim()
            val lowerPrompt = prompt.lowercase()
            val nonVisualPhrase = lowerPrompt.startsWith("a conclusion") ||
                lowerPrompt.startsWith("conclusions") ||
                lowerPrompt.startsWith("attention") ||
                lowerPrompt.startsWith("a comparison")
            if (prompt.length >= 3 && !nonVisualPhrase) {
                return SmartAutoRoute.OpenImageStudio(prompt)
            }
        }

        // 2. Device / Workspace planner takes priority over generic web/maps
        val lower = text.lowercase()
        if (WORKSPACE_OR_DEVICE_HINTS.any { lower.contains(it) }) {
            return SmartAutoRoute.DeviceOrWorkspacePlanner
        }

        // 3. Google Maps Grounding auto-routing for nearby / local place intents
        if (MAPS_PATTERNS.any { it.containsMatchIn(text) }) {
            return SmartAutoRoute.MapsGrounding(text)
        }

        // 4. Google Search Grounding auto-routing for real-time news / weather / live info
        if (SEARCH_PATTERNS.any { it.containsMatchIn(text) }) {
            return SmartAutoRoute.SearchGrounding(text)
        }

        return SmartAutoRoute.StandardChat
    }
}
