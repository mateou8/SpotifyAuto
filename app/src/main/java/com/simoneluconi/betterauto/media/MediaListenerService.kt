package com.simoneluconi.betterauto.media

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.simoneluconi.betterauto.navigation.GoogleMapsNavMonitor
import com.simoneluconi.betterauto.notifications.CarNotifications
import com.simoneluconi.betterauto.phone.CallBannerMonitor

/**
 * Notification access feeds active media sessions (Spotify), passive call status detection
 * (Phone, Messenger, WhatsApp, Telegram, Discord, etc.), and Google Maps turn-by-turn navigation popups.
 */
class MediaListenerService : NotificationListenerService() {
    override fun onListenerConnected() {
        CarNotifications.onConnected(this)
        CallBannerMonitor.onConnected(this)
        GoogleMapsNavMonitor.onConnected(this)
    }

    override fun onListenerDisconnected() {
        CarNotifications.onDisconnected()
        CallBannerMonitor.onDisconnected()
        GoogleMapsNavMonitor.onDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        CarNotifications.onPosted(this, sbn)
        CallBannerMonitor.onPosted(this, sbn)
        GoogleMapsNavMonitor.onPosted(this, sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        CarNotifications.onRemoved(sbn)
        CallBannerMonitor.onRemoved(sbn)
        GoogleMapsNavMonitor.onRemoved(sbn)
    }
}
