package com.icansoft.island.data.notification

import android.app.Notification
import android.app.RemoteInput
import android.content.Context
import android.os.Bundle
import android.service.notification.StatusBarNotification
import com.icansoft.island.core.domain.IslandPolicy
import com.icansoft.island.core.model.AppSettings
import com.icansoft.island.core.model.NotificationView
import com.icansoft.island.core.model.RawMessage
import com.icansoft.island.core.model.RawNotificationInput

/**
 * Mengubah StatusBarNotification menjadi model domain. Semua teks melewati
 * [IslandPolicy.condenseNotification] (Rust bila tersedia) agar hasilnya
 * deterministik dan aman UTF-8.
 */
class NotificationParser(
    private val context: Context,
    private val policy: IslandPolicy
) {

    @Suppress("DEPRECATION")
    fun parse(sbn: StatusBarNotification, settings: AppSettings): StoredNotification? {
        val notification = sbn.notification ?: return null
        val pkg = sbn.packageName
        val extras: Bundle = notification.extras ?: Bundle.EMPTY
        val isTestNotification = extras.getBoolean(EXTRA_TEST_NOTIFICATION, false)
        if (pkg == context.packageName && !isTestNotification) return null
        if (pkg == "android" || pkg == "com.android.systemui") return null
        if (!isTestNotification && pkg !in settings.monitoredPackages) return null
        if (notification.flags and Notification.FLAG_FOREGROUND_SERVICE != 0) return null

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString().orEmpty().trim()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val body = bigText?.takeIf { it.isNotBlank() } ?: text.orEmpty()
        val messages = extractMessages(extras)
        if (title.isBlank() && conversationTitle.isBlank() && body.isBlank() && messages.isEmpty()) return null

        val appLabel = resolveAppLabel(pkg)
        val isSensitive = notification.visibility == Notification.VISIBILITY_SECRET
        val isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        val groupKey = notification.group ?: sbn.groupKey

        val raw = RawNotificationInput(
            key = sbn.key,
            packageName = pkg,
            appLabel = appLabel,
            title = title.ifBlank { conversationTitle },
            body = body,
            messages = messages,
            groupKey = groupKey,
            isGroupSummary = isGroupSummary,
            isSensitive = isSensitive,
            timestampMs = sbn.postTime
        )
        val condensed = runCatching { policy.condenseNotification(raw) }.getOrElse {
            com.icansoft.island.core.domain.KotlinFallbackPolicy.condenseNotification(raw)
        }

        val target = extractReplyTarget(sbn.key, notification, pkg, appLabel, condensed.displayTitle, condensed.preview)
        val view = NotificationView(
            key = sbn.key,
            packageName = pkg,
            appLabel = appLabel,
            title = condensed.displayTitle.ifBlank { appLabel },
            preview = condensed.preview,
            messages = messages,
            timestampMs = sbn.postTime,
            count = condensed.messageCount.coerceAtLeast(1),
            isSensitive = condensed.isSensitive,
            canReply = target != null,
            groupKey = groupKey,
            isGroupSummary = isGroupSummary
        )
        return StoredNotification(view = view, target = target)
    }

    @Suppress("DEPRECATION")
    private fun extractMessages(extras: Bundle): List<RawMessage> {
        val rawArray = runCatching { extras.getParcelableArray(Notification.EXTRA_MESSAGES) }.getOrNull()
            ?: return emptyList()
        val rawList: List<Notification.MessagingStyle.Message> = runCatching {
            Notification.MessagingStyle.Message.getMessagesFromBundleArray(rawArray)
        }.getOrNull().orEmpty()
        if (rawList.isEmpty()) return emptyList()
        return rawList.takeLast(50).map { message ->
            val sender = runCatching { message.senderPerson?.name?.toString() }.getOrNull()
                ?: runCatching { message.sender?.toString() }.getOrNull()
            RawMessage(
                sender = sender,
                text = runCatching { message.text?.toString().orEmpty() }.getOrDefault(""),
                timestampMs = runCatching { message.timestamp }.getOrDefault(0L)
            )
        }
    }

    private fun extractReplyTarget(
        key: String,
        notification: Notification,
        packageName: String,
        appLabel: String,
        sender: String,
        quote: String
    ): ReplyTarget? {
        val actions = notification.actions ?: return null
        val replyAction = actions.firstOrNull { action ->
            action.actionIntent != null && action.remoteInputs?.any { it.allowFreeFormInput } == true
        } ?: return null
        val remoteInputs: List<RemoteInput> = replyAction.remoteInputs
            ?.filter { it.allowFreeFormInput }
            ?.takeIf { it.isNotEmpty() }
            ?: return null
        val intent = replyAction.actionIntent ?: return null
        return ReplyTarget(
            key = key,
            packageName = packageName,
            appLabel = appLabel,
            sender = sender,
            quote = quote,
            actionIntent = intent,
            remoteInputs = remoteInputs
        )
    }

    private fun resolveAppLabel(pkg: String): String = runCatching {
        val info = context.packageManager.getApplicationInfo(pkg, 0)
        context.packageManager.getApplicationLabel(info).toString()
    }.getOrDefault(pkg)

    companion object {
        const val EXTRA_TEST_NOTIFICATION = "com.icansoft.island.TEST_NOTIFICATION"
    }
}
