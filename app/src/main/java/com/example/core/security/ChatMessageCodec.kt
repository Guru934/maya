package com.example.core.security

import com.example.ui.state.GroundingAttachment
import com.example.ui.state.MapsPlaceLink
import com.example.ui.state.WebSourceLink
import org.json.JSONArray
import org.json.JSONObject

data class DecodedChatPayload(
    val text: String,
    val modelTag: String = "",
    val grounding: GroundingAttachment? = null
)

/**
 * Encodes and decodes rich assistant chat payloads (text, Gemini model badge,
 * Google Search & Maps grounding links) inside the AES-256-GCM encrypted message
 * body so metadata survives app restarts and E2EE cross-device sync without
 * requiring Room or Firestore schema migrations.
 *
 * Fully backward-compatible with legacy plain-text encrypted messages.
 */
object ChatMessageCodec {

    private const val FORMAT_KEY = "_aetherFmt"
    private const val FORMAT_V1 = "aether_msg_v1"

    fun encode(
        text: String,
        modelTag: String = "",
        grounding: GroundingAttachment? = null
    ): String {
        if (modelTag.isBlank() && grounding == null) {
            return text
        }
        val root = JSONObject().apply {
            put(FORMAT_KEY, FORMAT_V1)
            put("text", text)
            if (modelTag.isNotBlank()) {
                put("modelTag", modelTag)
            }
            if (grounding != null) {
                val gObj = JSONObject()
                if (grounding.webSources.isNotEmpty()) {
                    val webArr = JSONArray()
                    grounding.webSources.forEach { src ->
                        webArr.put(
                            JSONObject().apply {
                                put("title", src.title)
                                put("uri", src.uri)
                                put("domain", src.domain)
                            }
                        )
                    }
                    gObj.put("webSources", webArr)
                }
                if (!grounding.searchSuggestionsHtml.isNullOrBlank()) {
                    gObj.put("searchSuggestionsHtml", grounding.searchSuggestionsHtml)
                }
                if (grounding.mapsPlaces.isNotEmpty()) {
                    val mapsArr = JSONArray()
                    grounding.mapsPlaces.forEach { place ->
                        mapsArr.put(
                            JSONObject().apply {
                                put("title", place.title)
                                put("uri", place.uri)
                                put("placeId", place.placeId)
                            }
                        )
                    }
                    gObj.put("mapsPlaces", mapsArr)
                }
                put("grounding", gObj)
            }
        }
        return root.toString()
    }

    fun decode(decryptedRaw: String): DecodedChatPayload {
        if (!decryptedRaw.startsWith("{") || !decryptedRaw.contains(FORMAT_V1)) {
            return DecodedChatPayload(text = decryptedRaw)
        }
        return try {
            val root = JSONObject(decryptedRaw)
            if (root.optString(FORMAT_KEY) != FORMAT_V1) {
                return DecodedChatPayload(text = decryptedRaw)
            }
            val text = root.optString("text", "")
            val modelTag = root.optString("modelTag", "")
            val grounding = root.optJSONObject("grounding")?.let { gObj ->
                val webList = buildList {
                    val arr = gObj.optJSONArray("webSources")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val item = arr.optJSONObject(i) ?: continue
                            val uri = item.optString("uri", "")
                            if (uri.isNotBlank()) {
                                add(
                                    WebSourceLink(
                                        title = item.optString("title", uri),
                                        uri = uri,
                                        domain = item.optString("domain", "")
                                    )
                                )
                            }
                        }
                    }
                }
                val mapsList = buildList {
                    val arr = gObj.optJSONArray("mapsPlaces")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val item = arr.optJSONObject(i) ?: continue
                            val uri = item.optString("uri", "")
                            if (uri.isNotBlank()) {
                                add(
                                    MapsPlaceLink(
                                        title = item.optString("title", "Place on Google Maps"),
                                        uri = uri,
                                        placeId = item.optString("placeId", "")
                                    )
                                )
                            }
                        }
                    }
                }
                val searchHtml = gObj.optString("searchSuggestionsHtml", "").takeIf { it.isNotBlank() }
                if (webList.isEmpty() && mapsList.isEmpty() && searchHtml == null) {
                    null
                } else {
                    GroundingAttachment(
                        webSources = webList,
                        searchSuggestionsHtml = searchHtml,
                        mapsPlaces = mapsList
                    )
                }
            }
            DecodedChatPayload(
                text = text,
                modelTag = modelTag,
                grounding = grounding
            )
        } catch (_: Exception) {
            DecodedChatPayload(text = decryptedRaw)
        }
    }
}
