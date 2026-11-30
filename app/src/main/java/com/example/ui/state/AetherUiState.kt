package com.example.ui.state

import android.graphics.Bitmap
import com.example.core.errors.FriendlyErrorUi
import com.example.core.intent.AssistantAction
import com.example.core.intent.DeviceContact
import com.example.core.intent.RoutingLayer
import com.example.core.intent.ToolCardAttachment
import com.example.core.media.YouTubeSearchCardAttachment

data class WebSourceLink(
    val title: String,
    val uri: String,
    val domain: String = ""
)

data class MapsPlaceLink(
    val title: String,
    val uri: String,
    val placeId: String = ""
)

data class GroundingAttachment(
    val webSources: List<WebSourceLink> = emptyList(),
    val searchSuggestionsHtml: String? = null,
    val mapsPlaces: List<MapsPlaceLink> = emptyList()
)

data class ChatSessionSummary(
    val id: String,
    val title: String,
    val isPinned: Boolean = false,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

data class ContactPickerPrompt(
    val action: AssistantAction,
    val query: String,
    val matches: List<DeviceContact>
)

data class ContactNotFoundPrompt(
    val action: AssistantAction,
    val query: String
)

data class ReminderFollowUpPrompt(
    val reminderId: String,
    val title: String,
    val snoozeCount: Int
)

data class DecryptedMessage(
    val id: String,
    val role: String,
    val text: String,
    val routingLayer: RoutingLayer,
    val actionType: String,
    val action: AssistantAction = AssistantAction.None,
    val savedMemoryText: String? = null,
    val toolCard: ToolCardAttachment? = null,
    val youtubeCard: YouTubeSearchCardAttachment? = null,
    val modelTag: String = "",
    val grounding: GroundingAttachment? = null,
    val sourceDevice: String,
    val createdAtMillis: Long,
    val syncedToCloud: Boolean
)

data class DecryptedMemory(
    val id: String,
    val category: String,
    val text: String,
    val sourceDevice: String,
    val importance: Int,
    val updatedAtMillis: Long,
    val syncedToCloud: Boolean
)

data class DecryptedVaultItem(
    val id: String,
    val itemType: String,
    val titlePreview: String,
    val body: String,
    val workspaceSynced: Boolean,
    val sourceDevice: String,
    val updatedAtMillis: Long,
    val syncedToCloud: Boolean
)

sealed interface AssistantProcessingState {
    data object Idle : AssistantProcessingState
    data object ProcessingLocal : AssistantProcessingState
    data class ThinkingGemini(val modelLabel: String = "Maya") : AssistantProcessingState
    data class StreamingVision(val partialText: String) : AssistantProcessingState
    data class StreamingChat(val partialText: String, val modelLabel: String) : AssistantProcessingState
    data class Error(
        val message: String,
        val friendlyError: FriendlyErrorUi? = null
    ) : AssistantProcessingState
}

sealed interface ImageStudioUiState {
    data object Idle : ImageStudioUiState
    data object Loading : ImageStudioUiState
    data class Success(
        val bitmap: Bitmap,
        val promptUsed: String,
        val isEdit: Boolean
    ) : ImageStudioUiState
    data class Error(val message: String) : ImageStudioUiState
}

data class MapPinItem(
    val title: String,
    val uri: String,
    val placeId: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null
)

data class MapsExplorerUiState(
    val centerLat: Double = 37.4220,
    val centerLng: Double = -122.0841,
    val hasDeviceLocation: Boolean = false,
    val isLoading: Boolean = false,
    val answerText: String = "",
    val pins: List<MapPinItem> = emptyList(),
    val errorMessage: String? = null
)

sealed interface AssistantNavEvent {
    data class OpenImageStudio(val prompt: String) : AssistantNavEvent
}
