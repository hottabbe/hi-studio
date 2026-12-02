package com.hyperos.islandstudio

import org.junit.Assert.*
import org.junit.Test

class IslandLogRedesignTest {
    private val event = TriggerEventContext(
        sourceType = TriggerSourceType.NOTIFICATION,
        packageName = "example.mail",
        channelId = "messages",
        appName = "Mail",
        title = "Private title",
        text = "Private body"
    )

    @Test fun protectedEventDoesNotExposeContentOrOfferRuleCreation() {
        val details = event.toIslandLogDetails(contentProtected = true)
        assertEquals(IslandEventDetails(TriggerSourceType.NOTIFICATION, contentProtected = true), details)
        assertFalse(details.hasContent)
        assertNull(IslandLogRuleFactory.fromLog(log(details = details)))
    }

    @Test fun ruleFromEventUsesSourceFiltersWithoutCopyingMessageText() {
        val rule = requireNotNull(IslandLogRuleFactory.fromLog(log(details = event.toIslandLogDetails(false))))
        assertEquals(TriggerSourceType.NOTIFICATION, rule.trigger.sourceType)
        assertEquals("example.mail", rule.trigger.packageFilter)
        assertEquals("messages", rule.trigger.channelIdFilter)
        assertTrue(rule.trigger.keywordContains.isEmpty())
        assertFalse(rule.name.contains(event.title))
    }

    @Test fun skippedTrafficDoesNotEvictExistingReports() {
        IslandRuleRepository.clearLogs()
        try {
            val matched = log()
            IslandRuleRepository.appendLog(matched)
            repeat(60) { IslandRuleRepository.appendLog(log(status = IslandEventStatus.SKIPPED)) }
            val history = IslandRuleRepository.logs.value
            assertEquals(51, history.size)
            assertEquals(matched, history.last())
        } finally {
            IslandRuleRepository.clearLogs()
        }
    }

    @Test fun skippedNotificationKeepsAppIdentityWithoutMessageContent() {
        val details = event.toSkippedIslandLogDetails("No media session", contentProtected = false)
        assertEquals(
            IslandEventDetails(TriggerSourceType.NOTIFICATION, "Mail", "example.mail", reason = "No media session"),
            details
        )
        assertNull(IslandLogRuleFactory.fromLog(log(details, IslandEventStatus.SKIPPED)))
    }

    @Test fun protectedSkipKeepsOnlySourceTypeAndReason() {
        val details = event.toSkippedIslandLogDetails("No media session", contentProtected = true)
        assertEquals(
            IslandEventDetails(TriggerSourceType.NOTIFICATION, reason = "No media session", contentProtected = true),
            details
        )
    }

    private fun log(
        details: IslandEventDetails = IslandEventDetails(),
        status: IslandEventStatus = IslandEventStatus.MATCHED
    ) = IslandEventLog("12:00:00", "Mail", "Notification", "", "", status, details)
}
