package com.example.core

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.provider.MediaStore
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.core.intent.AssistantAction
import com.example.core.intent.LocalIntentRouter
import com.example.core.media.MayaAudioFocusManager
import com.example.core.media.MayaMediaSessionBridge
import com.example.core.media.MayaMediaTools
import com.example.core.media.MediaOutcomeKind
import com.example.core.media.MediaPackages
import com.example.core.media.NowPlayingState
import com.example.core.media.YouTubeApiResult
import com.example.core.media.YouTubeDataApiClient
import com.example.core.media.YouTubeSearchCardAttachment
import com.example.core.media.YouTubeVideoItem
import com.example.core.voice.GeminiLiveVoiceManager
import com.example.data.local.AssistantLanguage
import com.example.ui.assistant.ChatMiniPlayerCard
import com.example.ui.assistant.YouTubeResultChatCard
import com.example.ui.capabilities.CapabilitiesScreen
import com.example.ui.theme.AetherTheme
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MediaPlaybackToolsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    private val router = LocalIntentRouter()

    // =========================================================================
    // 1. All 7 User-Requested Prompts: Full End-to-End Verification & Report
    // =========================================================================

    @Test
    fun allSevenRequiredPrompts_routeAndExecuteHonestly() = runBlocking {
        val launchedIntents = mutableListOf<Intent>()
        val sampleYouTubeJson = """
            {
              "items": [
                {
                  "id": { "videoId": "LIVE_999" },
                  "snippet": {
                    "title": "lofi hip hop radio - beats to relax/study to",
                    "channelTitle": "Lofi Girl",
                    "liveBroadcastContent": "live",
                    "thumbnails": { "high": { "url": "https://i.ytimg.com/vi/LIVE_999/hqdefault.jpg" } }
                  }
                },
                {
                  "id": { "videoId": "SHORT_111" },
                  "snippet": {
                    "title": "Best lofi beat #shorts",
                    "channelTitle": "Random Clips",
                    "liveBroadcastContent": "none",
                    "thumbnails": { "high": { "url": "https://i.ytimg.com/vi/SHORT_111/hqdefault.jpg" } }
                  }
                },
                {
                  "id": { "videoId": "OFFICIAL_LOFI_1" },
                  "snippet": {
                    "title": "1 A.M Study Session - Lofi Chill Mix (Official Audio)",
                    "channelTitle": "Lofi Girl Official",
                    "liveBroadcastContent": "none",
                    "thumbnails": { "high": { "url": "https://i.ytimg.com/vi/OFFICIAL_LOFI_1/hqdefault.jpg" } }
                  }
                },
                {
                  "id": { "videoId": "LOFI_ALT_2" },
                  "snippet": {
                    "title": "Rainy Night Lofi Beats",
                    "channelTitle": "Chillhop Music",
                    "liveBroadcastContent": "none",
                    "thumbnails": { "high": { "url": "https://i.ytimg.com/vi/LOFI_ALT_2/hqdefault.jpg" } }
                  }
                }
              ]
            }
        """.trimIndent()

        val fakeYtClient = YouTubeDataApiClient(
            apiKeyProvider = { "AIzaFakeTestKeyForUnitTest12345" },
            httpClient = mockHttpClient(200, sampleYouTubeJson)
        )
        val bridge = MayaMediaSessionBridge(
            context = context,
            listenerAccessOverride = { true },
            activeNowPlayingOverride = {
                NowPlayingState(
                    isActive = true,
                    isPlaying = true,
                    title = "Kesariya",
                    artist = "Arijit Singh",
                    appName = "YouTube Music",
                    packageName = MediaPackages.YOUTUBE_MUSIC,
                    hasSessionAccess = true,
                    canControl = true
                )
            }
        )
        val tools = MayaMediaTools(
            context = context,
            sessionBridge = bridge,
            youtubeApiClient = fakeYtClient,
            packageInstalledChecker = { true },
            intentLauncher = { intent ->
                launchedIntents += intent
                true
            },
            intentResolver = { true },
            playbackStartVerifier = { true }
        )

        // Prompt 1: "play Kesariya on YT Music"
        val r1 = router.route("play Kesariya on YT Music", AssistantLanguage.BILINGUAL)
        assertNotNull(r1)
        val a1 = r1!!.action as AssistantAction.PlayMusic
        assertEquals("Kesariya", a1.query)
        assertEquals("ytmusic", a1.app)
        val res1 = tools.playMusic(a1.query, a1.app, a1.focus)
        assertTrue(res1.success)
        assertEquals(MediaOutcomeKind.PLAYED_DIRECTLY.name, res1.resolvedDetail)
        val ytMusicIntent = launchedIntents.last()
        assertEquals(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH, ytMusicIntent.action)
        assertEquals(MediaPackages.YOUTUBE_MUSIC, ytMusicIntent.`package`)
        assertEquals(MediaStore.Audio.Media.ENTRY_CONTENT_TYPE, ytMusicIntent.getStringExtra(MediaStore.EXTRA_MEDIA_FOCUS))
        assertEquals("Kesariya", ytMusicIntent.getStringExtra(SearchManager.QUERY))

        // Prompt 2: "play lofi on YouTube"
        val r2 = router.route("play lofi on YouTube", AssistantLanguage.BILINGUAL)
        assertNotNull(r2)
        val a2 = r2!!.action as AssistantAction.PlayYouTube
        assertEquals("lofi", a2.query)
        assertFalse(a2.searchOnly)
        val res2 = tools.playYouTube(a2.query)
        assertTrue(res2.success)
        assertEquals(MediaOutcomeKind.PLAYED_DIRECTLY.name, res2.resolvedDetail)
        assertNotNull(res2.youtubeCard)
        // Must skip LIVE_999 and SHORT_111 and pick OFFICIAL_LOFI_1
        assertEquals("OFFICIAL_LOFI_1", res2.youtubeCard!!.activeVideo?.videoId)
        assertEquals(2, res2.youtubeCard!!.results.size)
        val ytVideoIntent = launchedIntents.last()
        assertEquals("vnd.youtube:OFFICIAL_LOFI_1", ytVideoIntent.data?.toString())
        assertEquals(MediaPackages.YOUTUBE, ytVideoIntent.`package`)

        // Prompt 3: "next song"
        val r3 = router.route("next song", AssistantLanguage.BILINGUAL)
        assertNotNull(r3)
        assertEquals(AssistantAction.MediaControl("next"), r3!!.action)
        val res3 = tools.mediaControl("next")
        assertTrue(res3.success)
        assertEquals(MediaOutcomeKind.PLAYED_DIRECTLY.name, res3.resolvedDetail)

        // Prompt 4: "pause"
        val r4 = router.route("pause", AssistantLanguage.BILINGUAL)
        assertNotNull(r4)
        assertEquals(AssistantAction.MediaControl("pause"), r4!!.action)
        val res4 = tools.mediaControl("pause")
        assertTrue(res4.success)
        assertEquals(MediaOutcomeKind.PLAYED_DIRECTLY.name, res4.resolvedDetail)

        // Prompt 5: "what's playing"
        val r5 = router.route("what's playing", AssistantLanguage.BILINGUAL)
        assertNotNull(r5)
        assertEquals(AssistantAction.WhatsPlaying, r5!!.action)
        val res5 = tools.whatsPlaying(alreadyAskedListenerPermission = false)
        assertTrue(res5.success)
        assertTrue(res5.message.contains("Kesariya"))
        assertTrue(res5.message.contains("Arijit Singh"))

        // Prompt 6: "gaana chalao"
        val r6 = router.route("gaana chalao", AssistantLanguage.BILINGUAL)
        assertNotNull(r6)
        assertEquals(AssistantAction.MediaControl("play"), r6!!.action)
        val res6 = tools.mediaControl("play")
        assertTrue(res6.success)

        // Prompt 7: "Arijit Singh ke gaane"
        val r7 = router.route("Arijit Singh ke gaane", AssistantLanguage.BILINGUAL)
        assertNotNull(r7)
        val a7 = r7!!.action as AssistantAction.PlayMusic
        assertEquals("Arijit Singh", a7.query)
        assertEquals("artist", a7.focus)
        val res7 = tools.playMusic(a7.query, a7.app, a7.focus)
        assertTrue(res7.success)
        val artistIntent = launchedIntents.last()
        assertEquals(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH, artistIntent.action)
        assertEquals(MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE, artistIntent.getStringExtra(MediaStore.EXTRA_MEDIA_FOCUS))
        assertEquals("Arijit Singh", artistIntent.getStringExtra(MediaStore.EXTRA_MEDIA_ARTIST))
    }

    // =========================================================================
    // 2. Honest Fallbacks: Missing YT Music, No-Play Fallback, Missing Key, Quota
    // =========================================================================

    @Test
    fun ytMusicFallbacks_handleMissingAppAndSilentOpenHonestly() = runBlocking {
        // Case A: YT Music not installed -> offers Play Store AND YouTube
        val toolsNoYtMusic = MayaMediaTools(
            context = context,
            packageInstalledChecker = { pkg -> pkg == MediaPackages.YOUTUBE },
            intentLauncher = { true },
            intentResolver = { false }
        )
        val missingRes = toolsNoYtMusic.playMusic("Kesariya", app = "ytmusic")
        assertFalse(missingRes.success)
        assertEquals(MediaOutcomeKind.MISSING_APP.name, missingRes.resolvedDetail)
        assertEquals("Install YT Music", missingRes.toolCard?.actionButtonLabel)
        assertTrue(missingRes.toolCard?.followUpAction is AssistantAction.OpenPlayStoreApp)
        assertEquals("Use YouTube", missingRes.toolCard?.secondaryButtonLabel)
        assertTrue(missingRes.toolCard?.secondaryAction is AssistantAction.PlayYouTube)

        // Case B: YT Music installed, play intent launches, but playback verifier returns false ->
        // falls back to YT Music search URL and tells user honestly.
        val launched = mutableListOf<Intent>()
        val toolsSilentOpen = MayaMediaTools(
            context = context,
            packageInstalledChecker = { true },
            intentLauncher = { intent ->
                launched += intent
                true
            },
            intentResolver = { true },
            playbackStartVerifier = { false }
        )
        val silentRes = toolsSilentOpen.playMusic("Kesariya", app = "ytmusic", verifyPlaybackStarted = true)
        assertTrue(silentRes.success)
        assertEquals(MediaOutcomeKind.OPENED_APP_OR_SEARCH.name, silentRes.resolvedDetail)
        assertEquals("I opened the search, tap the first song.", silentRes.message)
        assertTrue(launched.any { it.data?.toString()?.contains("music.youtube.com/search?q=Kesariya") == true })
    }

    @Test
    fun youtubeFallbacks_handleMissingApiKeyAndQuotaExceededHonestly() = runBlocking {
        val launched = mutableListOf<Intent>()

        // Missing API key (placeholder value from .env.example)
        val missingKeyClient = YouTubeDataApiClient(
            apiKeyProvider = { YouTubeDataApiClient.PLACEHOLDER_KEY }
        )
        val toolsMissingKey = MayaMediaTools(
            context = context,
            youtubeApiClient = missingKeyClient,
            packageInstalledChecker = { true },
            intentLauncher = { intent ->
                launched += intent
                true
            }
        )
        val missingKeyRes = toolsMissingKey.playYouTube("lofi")
        assertTrue(missingKeyRes.success)
        assertEquals(MediaOutcomeKind.OPENED_APP_OR_SEARCH.name, missingKeyRes.resolvedDetail)
        assertTrue(missingKeyRes.message.contains("YOUTUBE_API_KEY"))
        assertTrue(missingKeyRes.message.contains("Secrets"))

        // Daily quota exceeded (HTTP 403 quotaExceeded)
        val quotaBody = """
            {
              "error": {
                "code": 403,
                "message": "The request cannot be completed because you have exceeded your quota.",
                "errors": [{ "reason": "quotaExceeded" }]
              }
            }
        """.trimIndent()
        val quotaClient = YouTubeDataApiClient(
            apiKeyProvider = { "AIzaRealLookingKeyForQuotaTest" },
            httpClient = mockHttpClient(403, quotaBody)
        )
        val toolsQuota = MayaMediaTools(
            context = context,
            youtubeApiClient = quotaClient,
            packageInstalledChecker = { true },
            intentLauncher = { intent ->
                launched += intent
                true
            }
        )
        val quotaRes = toolsQuota.playYouTube("lofi")
        assertTrue(quotaRes.success)
        assertEquals(MediaOutcomeKind.OPENED_APP_OR_SEARCH.name, quotaRes.resolvedDetail)
        assertTrue(quotaRes.message.contains("quota", ignoreCase = true))
        assertTrue(quotaRes.message.contains("YOUTUBE_API_KEY"))
    }

    @Test
    fun whatsPlaying_asksNotificationAccessOnceThenRespondsHonestly() {
        val noAccessBridge = MayaMediaSessionBridge(
            context = context,
            listenerAccessOverride = { false }
        )
        val tools = MayaMediaTools(context = context, sessionBridge = noAccessBridge)

        val firstAsk = tools.whatsPlaying(alreadyAskedListenerPermission = false)
        assertFalse(firstAsk.success)
        assertTrue(firstAsk.needsNotificationListenerPermission)
        assertTrue(firstAsk.message.contains("Notification Access"))
        assertEquals(AssistantAction.OpenNotificationListenerSettings, firstAsk.toolCard?.followUpAction)

        val secondAsk = tools.whatsPlaying(alreadyAskedListenerPermission = true)
        assertFalse(secondAsk.success)
        assertFalse(secondAsk.needsNotificationListenerPermission)
        assertTrue(secondAsk.message.contains("can't see the song name"))
    }

    // =========================================================================
    // 3. Extended Natural Language Routing (EN + Hindi + Hinglish)
    // =========================================================================

    @Test
    fun localIntentRouter_understandsAllMusicVideoAndControlPhrases() {
        val playlist = router.route("play a lofi playlist", AssistantLanguage.ENGLISH)
        assertTrue(playlist?.action is AssistantAction.PlayMusic)
        assertEquals("playlist", (playlist!!.action as AssistantAction.PlayMusic).focus)

        val liked = router.route("play my liked songs", AssistantLanguage.ENGLISH)
        assertTrue(liked?.action is AssistantAction.PlayMusic)
        assertEquals("liked songs", (liked!!.action as AssistantAction.PlayMusic).query)

        val openYtMusic = router.route("YT Music kholo", AssistantLanguage.BILINGUAL)
        assertTrue(openYtMusic?.action is AssistantAction.PlayMusic)
        assertEquals("", (openYtMusic!!.action as AssistantAction.PlayMusic).query)
        assertEquals("ytmusic", (openYtMusic.action as AssistantAction.PlayMusic).app)

        val ytHinglish = router.route("YouTube pe coding music chalao", AssistantLanguage.BILINGUAL)
        assertTrue(ytHinglish?.action is AssistantAction.PlayYouTube)
        assertEquals("coding music", (ytHinglish!!.action as AssistantAction.PlayYouTube).query)

        val subs = router.route("open my YouTube subscriptions", AssistantLanguage.ENGLISH)
        assertTrue(subs?.action is AssistantAction.PlayYouTube)
        assertTrue((subs!!.action as AssistantAction.PlayYouTube).openSubscriptions)

        val ytSearch = router.route("search YouTube for Jetpack Compose tutorial", AssistantLanguage.ENGLISH)
        assertTrue(ytSearch?.action is AssistantAction.PlayYouTube)
        assertTrue((ytSearch!!.action as AssistantAction.PlayYouTube).searchOnly)
        assertEquals("Jetpack Compose tutorial", (ytSearch.action as AssistantAction.PlayYouTube).query)

        assertEquals(
            AssistantAction.MediaControl("stop"),
            router.route("stop the music", AssistantLanguage.ENGLISH)?.action
        )
        assertEquals(
            AssistantAction.MediaControl("pause"),
            router.route("gaana roko", AssistantLanguage.BILINGUAL)?.action
        )
        assertEquals(
            AssistantAction.MediaControl("next"),
            router.route("agla gaana", AssistantLanguage.BILINGUAL)?.action
        )
        assertEquals(
            AssistantAction.MediaControl("previous"),
            router.route("pichla gaana", AssistantLanguage.BILINGUAL)?.action
        )
        assertEquals(
            AssistantAction.MediaControl("seek_forward"),
            router.route("skip forward 10 seconds", AssistantLanguage.ENGLISH)?.action
        )
        assertEquals(
            AssistantAction.MediaControl("seek_backward"),
            router.route("rewind 10 seconds", AssistantLanguage.ENGLISH)?.action
        )
        assertEquals(
            AssistantAction.AdjustVolume(direction = "down"),
            router.route("volume down a bit", AssistantLanguage.ENGLISH)?.action
        )
        assertEquals(
            AssistantAction.WhatsPlaying,
            router.route("kaunsa gaana chal raha hai", AssistantLanguage.BILINGUAL)?.action
        )
    }

    // =========================================================================
    // 4. Audio Focus Ducking + Gemini Live Tool Mapping
    // =========================================================================

    @Test
    fun audioFocusManager_ducksAndRestoresCleanly() {
        val focusManager = MayaAudioFocusManager(context)
        val granted = focusManager.requestDuckForMayaSpeech()
        assertTrue(granted)
        assertTrue(focusManager.isDuckingActive())
        focusManager.abandonFocusAfterMayaSpeech()
        assertFalse(focusManager.isDuckingActive())
    }

    @Test
    fun geminiLiveVoiceManager_mapsMediaPlaybackLiveTools() {
        val playMusic = GeminiLiveVoiceManager.mapFunctionCallToAction(
            name = "play_music",
            args = mapOf(
                "query" to JsonPrimitive("Kesariya"),
                "app" to JsonPrimitive("ytmusic"),
                "focus" to JsonPrimitive("song")
            )
        )
        assertTrue(playMusic is AssistantAction.PlayMusic)
        assertEquals("Kesariya", (playMusic as AssistantAction.PlayMusic).query)
        assertEquals("ytmusic", playMusic.app)

        val playYt = GeminiLiveVoiceManager.mapFunctionCallToAction(
            name = "play_youtube",
            args = mapOf("query" to JsonPrimitive("lofi beats"))
        )
        assertTrue(playYt is AssistantAction.PlayYouTube)
        assertEquals("lofi beats", (playYt as AssistantAction.PlayYouTube).query)

        val seekFwd = GeminiLiveVoiceManager.mapFunctionCallToAction(
            name = "media_control",
            args = mapOf("command" to JsonPrimitive("seek_forward"))
        )
        assertEquals(AssistantAction.MediaControl("seek_forward"), seekFwd)

        val whatsPlaying = GeminiLiveVoiceManager.mapFunctionCallToAction(
            name = "whats_playing",
            args = emptyMap()
        )
        assertEquals(AssistantAction.WhatsPlaying, whatsPlaying)
    }

    // =========================================================================
    // 5. Compose UI Tests: Mini-Player, YouTube Result Card, Capabilities
    // =========================================================================

    @Test
    fun chatMiniPlayerCard_displaysTrackAndTriggersControls() {
        var toggled = false
        var skipped = false

        composeRule.setContent {
            AetherTheme {
                ChatMiniPlayerCard(
                    nowPlaying = NowPlayingState(
                        isActive = true,
                        isPlaying = true,
                        title = "Kesariya",
                        artist = "Arijit Singh",
                        appName = "YouTube Music"
                    ),
                    onTogglePlayPause = { toggled = true },
                    onNext = { skipped = true }
                )
            }
        }

        composeRule.onNodeWithTag("chat_mini_player_card").assertIsDisplayed()
        composeRule.onNodeWithText("Kesariya").assertIsDisplayed()
        composeRule.onNodeWithTag("mini_player_play_pause_button").performClick()
        composeRule.onNodeWithTag("mini_player_next_button").performClick()
        assertTrue(toggled)
        assertTrue(skipped)
    }

    @Test
    fun youTubeResultChatCard_showsDetailsAndTriggersAllThreeButtons() {
        var playAgainId: String? = null
        var nextClicked = false
        var openInYtId: String? = null

        val card = YouTubeSearchCardAttachment(
            query = "lofi",
            results = listOf(
                YouTubeVideoItem(
                    videoId = "VID_1",
                    title = "Midnight Lofi Study Mix",
                    channelTitle = "Lofi Girl Official",
                    thumbnailUrl = ""
                ),
                YouTubeVideoItem(
                    videoId = "VID_2",
                    title = "Rainy Day Jazz Lofi",
                    channelTitle = "Chillhop Music",
                    thumbnailUrl = ""
                )
            ),
            currentIndex = 0
        )

        composeRule.setContent {
            AetherTheme {
                YouTubeResultChatCard(
                    card = card,
                    onPlayAgain = { playAgainId = it.videoId },
                    onNextResult = { nextClicked = true },
                    onOpenInYouTube = { openInYtId = it.videoId }
                )
            }
        }

        composeRule.onNodeWithTag("youtube_result_card").assertIsDisplayed()
        composeRule.onNodeWithText("Midnight Lofi Study Mix").assertIsDisplayed()
        composeRule.onNodeWithText("Lofi Girl Official").assertIsDisplayed()
        composeRule.onNodeWithText("1 / 2").assertIsDisplayed()

        composeRule.onNodeWithTag("youtube_card_play_again").performClick()
        composeRule.onNodeWithTag("youtube_card_next_result").performClick()
        composeRule.onNodeWithTag("youtube_card_open_youtube").performClick()

        assertEquals("VID_1", playAgainId)
        assertTrue(nextClicked)
        assertEquals("VID_1", openInYtId)
    }

    @Test
    fun capabilitiesScreen_includesMusicAndVideoTryItSection() {
        var triedPrompt: String? = null

        composeRule.setContent {
            AetherTheme {
                CapabilitiesScreen(
                    onNavigateBack = {},
                    onTryCommand = { triedPrompt = it }
                )
            }
        }

        composeRule.onNodeWithTag("capability_cat_music_video").performClick()
        composeRule.onNodeWithText("YouTube Music Playback").assertIsDisplayed()
        composeRule.onNodeWithTag("try_capability_yt_music_play").performClick()
        assertEquals("Play Kesariya on YT Music", triedPrompt)
    }

    private fun mockHttpClient(code: Int, jsonBody: String): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor { chain ->
                Response.Builder()
                    .request(chain.request())
                    .protocol(Protocol.HTTP_1_1)
                    .code(code)
                    .message(if (code == 200) "OK" else "Error")
                    .body(jsonBody.toResponseBody("application/json".toMediaType()))
                    .build()
            }
            .build()
    }
}
