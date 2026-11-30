package com.example.core.media

import android.service.notification.NotificationListenerService

/**
 * Lightweight NotificationListenerService that enables Android's MediaSessionManager
 * to inspect active playback metadata ("What's playing?") and control MediaSessions
 * once the user grants Notification Access in Android Settings.
 *
 * Maya never reads or stores personal notification text — this service is used
 * strictly as the system ComponentName required by MediaSessionManager.getActiveSessions().
 */
class MayaMediaNotificationListenerService : NotificationListenerService()
