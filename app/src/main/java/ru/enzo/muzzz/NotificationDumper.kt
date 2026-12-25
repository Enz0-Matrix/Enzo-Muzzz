package ru.enzo.muzzz

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Stage 2 reconnaissance: records what Yandex Navigator / Maps put into notifications. */
class NotificationDumper : NotificationListenerService() {
    private var last = ""

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!sbn.packageName.startsWith("ru.yandex.")) return
        if (!sbn.packageName.contains("navi") && !sbn.packageName.contains("maps")) return
        val n = sbn.notification
        @Suppress("DEPRECATION")
        val extras = n.extras.keySet().sorted().joinToString("; ") { "$it=${n.extras.get(it)}" }
        @Suppress("DEPRECATION")
        val custom = n.contentView != null || n.bigContentView != null
        val text = "${sbn.packageName} channel=${n.channelId} category=${n.category} " +
            "ongoing=${n.flags and Notification.FLAG_ONGOING_EVENT != 0} customView=$custom $extras"
        if (text != last) Log.add(this, "NOTIF $text")
        last = text
    }
}
