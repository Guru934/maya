package com.example.core.intent

import com.example.core.security.ChatMessageCodec
import com.example.core.security.CryptoVault
import com.example.ui.state.GroundingAttachment
import com.example.ui.state.MapsPlaceLink
import com.example.ui.state.WebSourceLink
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ChatPolishAndAutoRouterTest {

    @Test
    fun chatMessageCodec_roundTripsRichModelAndGroundingThroughCryptoVault() {
        val vault = CryptoVault("uid_codec_test", "sync_secret_123")
        val originalGrounding = GroundingAttachment(
            webSources = listOf(
                WebSourceLink("Android Developers", "https://developer.android.com", "developer.android.com")
            ),
            searchSuggestionsHtml = "<div>Search Suggestions</div>",
            mapsPlaces = listOf(
                MapsPlaceLink("Third Wave Coffee", "https://maps.google.com/?cid=789", "places/ChIJ789")
            )
        )

        val encoded = ChatMessageCodec.encode(
            text = "Here are the top results.",
            modelTag = "gemini-4-carbon",
            grounding = originalGrounding
        )
        val encrypted = vault.encrypt(encoded)
        val decrypted = vault.decrypt(encrypted.ciphertextBase64, encrypted.ivBase64)
        val decoded = ChatMessageCodec.decode(decrypted)

        assertEquals("Here are the top results.", decoded.text)
        assertEquals("gemini-4-carbon", decoded.modelTag)
        assertEquals(1, decoded.grounding?.webSources?.size)
        assertEquals("Android Developers", decoded.grounding?.webSources?.first()?.title)
        assertEquals("<div>Search Suggestions</div>", decoded.grounding?.searchSuggestionsHtml)
        assertEquals(1, decoded.grounding?.mapsPlaces?.size)
        assertEquals("Third Wave Coffee", decoded.grounding?.mapsPlaces?.first()?.title)
    }

    @Test
    fun chatMessageCodec_decodesLegacyPlainTextWithoutMigration() {
        val decoded = ChatMessageCodec.decode("Plain message from earlier app version")
        assertEquals("Plain message from earlier app version", decoded.text)
        assertEquals("", decoded.modelTag)
        assertNull(decoded.grounding)
    }

    @Test
    fun smartAutoRouter_routesImageMapsSearchAndWorkspaceInEnglishAndHindi() {
        val imgEn = SmartAutoRouter.classify("Draw a sunset over Mumbai marine drive")
        assertTrue(imgEn is SmartAutoRoute.OpenImageStudio)
        assertEquals("a sunset over Mumbai marine drive", (imgEn as SmartAutoRoute.OpenImageStudio).prompt)

        val imgHi = SmartAutoRouter.classify("हिमालय की तस्वीर बनाओ")
        assertTrue(imgHi is SmartAutoRoute.OpenImageStudio)
        assertEquals("हिमालय", (imgHi as SmartAutoRoute.OpenImageStudio).prompt)

        val imgNonVisual = SmartAutoRouter.classify("Draw a conclusion from this report")
        assertEquals(SmartAutoRoute.StandardChat, imgNonVisual)

        val mapsEn = SmartAutoRouter.classify("Find pharmacies near me")
        assertTrue(mapsEn is SmartAutoRoute.MapsGrounding)

        val mapsHi = SmartAutoRouter.classify("मेरे पास कॉफी शॉप बताओ")
        assertTrue(mapsHi is SmartAutoRoute.MapsGrounding)

        val searchEn = SmartAutoRouter.classify("What is the latest news about Android today?")
        assertTrue(searchEn is SmartAutoRoute.SearchGrounding)

        val searchHi = SmartAutoRouter.classify("आज का मौसम कैसा है?")
        assertTrue(searchHi is SmartAutoRoute.SearchGrounding)

        val calendar = SmartAutoRouter.classify("Schedule a meeting with Priya tomorrow at 10 AM")
        assertEquals(SmartAutoRoute.DeviceOrWorkspacePlanner, calendar)

        val standard = SmartAutoRouter.classify("Explain how AES-256-GCM authentication tags work")
        assertEquals(SmartAutoRoute.StandardChat, standard)
    }
}
