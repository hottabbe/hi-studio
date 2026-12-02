package com.hyperos.islandstudio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Bundle
import org.json.JSONObject

/** Reuse the player's session and PendingIntents; Studio doesn't own playback state. */
internal object IslandMediaController {
    const val CHANNEL_ID = "hyper_island_media"
    private const val FOCUS_PARAM_MEDIA = "miui.focus.param.media"

    fun publish(
        context: Context,
        id: Int,
        rule: IslandAutomationRule,
        event: TriggerEventContext
    ): String {
        val token = requireNotNull(event.mediaSessionToken)
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, context.getString(R.string.media_channel_name),
                    NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) }
            )
        }

        val visual = rule.visual.resolveColors(context, event)
        val title = TemplateVariableEngine.render(visual.expandedTitleTemplate, event)
            .ifBlank { event.title.ifBlank { event.appName } }
        val text = TemplateVariableEngine.render(visual.expandedContentTemplate, event)
            .ifBlank { event.text }
        val actions = event.originalActions.filter { it.actionIntent != null }.take(3)
        val style = Notification.MediaStyle().setMediaSession(token)
        if (actions.isNotEmpty()) style.setShowActionsInCompactView(*actions.indices.toList().toIntArray())
        val payload = JSONObject().put("param_v2", JSONObject().put("param_island",
            JSONObject().put("shareData", JSONObject()
                .put("title", title)
                .put("content", text)
                .put("shareContent", "$title: $text")))).toString()

        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_island_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(event.appName)
            .setContentIntent(event.contentIntent)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setIslandVisibility(context, CHANNEL_ID, visual.hideOnLockscreen)
            .setOngoing(event.isOngoing)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setColor(android.graphics.Color.parseColor(validAccentColor(visual.highlightColorHex)))
            .setStyle(style)
            .addExtras(Bundle().apply {
                putString(FOCUS_PARAM_MEDIA, payload)
                putBoolean(EXTRA_PROTECTED_ISLAND, visual.hideOnLockscreen)
            })
        event.largeIcon?.let { builder.setLargeIcon(it) }
        actions.forEach { builder.addAction(it) }
        manager.notify(id, builder.build())
        return payload
    }
}
