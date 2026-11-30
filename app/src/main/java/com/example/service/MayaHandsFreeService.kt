package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

enum class HandsFreeCommand {
    STOP_LIVE,
    TOGGLE_MUTE,
    START_LIVE,
    START_CAR_MODE
}

/**
 * In-process event bus linking MayaHandsFreeService notification actions and
 * Bluetooth headset media button presses to the active ViewModel / Live session.
 */
object HandsFreeControlBus {
    private val _commands = MutableSharedFlow<HandsFreeCommand>(extraBufferCapacity = 8)
    val commands: SharedFlow<HandsFreeCommand> = _commands.asSharedFlow()

    fun emit(command: HandsFreeCommand) {
        _commands.tryEmit(command)
    }
}

/**
 * Play-Policy-compliant microphone foreground service that keeps Maya's Car / Hands-free
 * Live voice session running reliably even when the screen turns off, with a visible
 * ongoing notification and an instant Stop action button.
 */
class MayaHandsFreeService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                HandsFreeControlBus.emit(HandsFreeCommand.STOP_LIVE)
                stopSelfSafe()
                return START_NOT_STICKY
            }

            ACTION_TOGGLE_MUTE -> {
                HandsFreeControlBus.emit(HandsFreeCommand.TOGGLE_MUTE)
                val muted = intent.getBooleanExtra(EXTRA_IS_MUTED, false)
                updateNotification(isMuted = muted)
                return START_STICKY
            }

            ACTION_UPDATE_STATUS -> {
                val muted = intent.getBooleanExtra(EXTRA_IS_MUTED, false)
                val statusLine = intent.getStringExtra(EXTRA_STATUS_LINE)
                updateNotification(isMuted = muted, statusOverride = statusLine)
                return START_STICKY
            }

            else -> {
                val hasMic = ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (!hasMic) {
                    Log.w(TAG, "Cannot start hands-free microphone service without RECORD_AUDIO")
                    stopSelf()
                    return START_NOT_STICKY
                }

                ensureChannels(this)
                val notification = buildForegroundNotification(isMuted = false, statusOverride = null)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        startForeground(
                            NOTIFICATION_ID_HANDS_FREE,
                            notification,
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                        )
                    } else {
                        startForeground(NOTIFICATION_ID_HANDS_FREE, notification)
                    }
                    acquirePartialWakeLock()
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to enter foreground microphone service", e)
                    stopSelf()
                    return START_NOT_STICKY
                }
                return START_STICKY
            }
        }
    }

    override fun onDestroy() {
        releasePartialWakeLock()
        super.onDestroy()
    }

    private fun stopSelfSafe() {
        releasePartialWakeLock()
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
        stopSelf()
    }

    private fun acquirePartialWakeLock() {
        if (wakeLock?.isHeld == true) return
        runCatching {
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            wakeLock = pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "Maya:HandsFreeLiveVoiceLock"
            ).apply {
                setReferenceCounted(false)
                // Auto-expire safety cap of 2 hours so battery is never leaked if process crashes
                acquire(2 * 60 * 60 * 1000L)
            }
        }
    }

    private fun releasePartialWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
        wakeLock = null
    }

    private fun updateNotification(isMuted: Boolean, statusOverride: String? = null) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        manager.notify(
            NOTIFICATION_ID_HANDS_FREE,
            buildForegroundNotification(isMuted = isMuted, statusOverride = statusOverride)
        )
    }

    private fun buildForegroundNotification(
        isMuted: Boolean,
        statusOverride: String?
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            action = ACTION_OPEN_CAR_MODE
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            501,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, MayaHandsFreeService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(
            this,
            502,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val muteIntent = Intent(this, MayaHandsFreeService::class.java).apply {
            action = ACTION_TOGGLE_MUTE
            putExtra(EXTRA_IS_MUTED, !isMuted)
        }
        val mutePending = PendingIntent.getService(
            this,
            503,
            muteIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val bodyText = statusOverride?.takeIf { it.isNotBlank() }
            ?: if (isMuted) getString(R.string.maya_live_muted)
            else getString(R.string.hands_free_notification_body)

        return NotificationCompat.Builder(this, CHANNEL_ID_HANDS_FREE)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.hands_free_notification_title))
            .setContentText(bodyText)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setContentIntent(openPending)
            .addAction(
                0,
                getString(if (isMuted) R.string.maya_live_unmute else R.string.maya_live_mute),
                mutePending
            )
            .addAction(
                0,
                getString(R.string.hands_free_notification_stop),
                stopPending
            )
            .build()
    }

    companion object {
        private const val TAG = "MayaHandsFreeService"
        const val CHANNEL_ID_HANDS_FREE = "maya_hands_free_live"
        const val CHANNEL_ID_QUICK_TALK = "maya_quick_talk_shortcut"
        const val NOTIFICATION_ID_HANDS_FREE = 4401
        const val NOTIFICATION_ID_QUICK_TALK = 4402

        const val ACTION_START = "com.example.maya.HANDS_FREE_START"
        const val ACTION_STOP = "com.example.maya.HANDS_FREE_STOP"
        const val ACTION_TOGGLE_MUTE = "com.example.maya.HANDS_FREE_TOGGLE_MUTE"
        const val ACTION_UPDATE_STATUS = "com.example.maya.HANDS_FREE_UPDATE_STATUS"
        const val ACTION_OPEN_CAR_MODE = "com.example.maya.ACTION_START_CAR_MODE"
        const val ACTION_START_LIVE_FROM_NOTIFICATION = "com.example.maya.ACTION_START_LIVE"
        const val EXTRA_IS_MUTED = "extra_is_muted"
        const val EXTRA_STATUS_LINE = "extra_status_line"

        fun start(context: Context) {
            val intent = Intent(context, MayaHandsFreeService::class.java).apply {
                action = ACTION_START
            }
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.onFailure { err ->
                Log.w(TAG, "Unable to start MayaHandsFreeService: ${err.message}", err)
            }
        }

        fun updateStatus(context: Context, isMuted: Boolean, statusLine: String? = null) {
            val intent = Intent(context, MayaHandsFreeService::class.java).apply {
                action = ACTION_UPDATE_STATUS
                putExtra(EXTRA_IS_MUTED, isMuted)
                if (statusLine != null) putExtra(EXTRA_STATUS_LINE, statusLine)
            }
            runCatching {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, MayaHandsFreeService::class.java)
            runCatching { context.stopService(intent) }
        }

        fun ensureChannels(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return

            val handsFreeChannel = NotificationChannel(
                CHANNEL_ID_HANDS_FREE,
                "Maya Hands-Free & Car Mode",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps Maya Live voice active with the screen off and provides a Stop button."
                setShowBadge(false)
            }
            val quickTalkChannel = NotificationChannel(
                CHANNEL_ID_QUICK_TALK,
                "Quick Talk to Maya",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "Quiet notification shade shortcut to start talking to Maya."
                setShowBadge(false)
            }
            manager.createNotificationChannel(handsFreeChannel)
            manager.createNotificationChannel(quickTalkChannel)
        }

        /**
         * Shows or hides a quiet persistent "Talk to Maya" shortcut notification in the
         * notification shade so users can launch Live voice or Car Mode from anywhere.
         */
        fun setQuickTalkNotificationVisible(context: Context, visible: Boolean) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            if (!visible) {
                manager.cancel(NOTIFICATION_ID_QUICK_TALK)
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return
            }

            ensureChannels(context)

            val talkIntent = Intent(context, MainActivity::class.java).apply {
                action = ACTION_START_LIVE_FROM_NOTIFICATION
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val talkPending = PendingIntent.getActivity(
                context,
                510,
                talkIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val carIntent = Intent(context, MainActivity::class.java).apply {
                action = ACTION_OPEN_CAR_MODE
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val carPending = PendingIntent.getActivity(
                context,
                511,
                carIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ID_QUICK_TALK)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(context.getString(R.string.app_name))
                .setContentText("Tap to start a live voice conversation anytime.")
                .setOngoing(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setContentIntent(talkPending)
                .addAction(0, context.getString(R.string.hands_free_notification_talk), talkPending)
                .addAction(0, context.getString(R.string.live_car_mode_label), carPending)
                .build()

            manager.notify(NOTIFICATION_ID_QUICK_TALK, notification)
        }
    }
}
