package com.mirrordiscipline.tracker.monitor

import android.content.Context
import com.mirrordiscipline.tracker.data.ConfigRepository
import com.mirrordiscipline.tracker.data.PickResult

enum class SendResult { SENT, NO_MESSAGES, BLOCKED, UNKNOWN_APP }

object ReminderSender {
    /**
     * Reads the saved settings and messages at the moment of sending, so a message that was just added is
     * usable at once and a deleted one can never be chosen.
     */
    suspend fun send(context: Context, repo: ConfigRepository, pkg: String, test: Boolean = false): SendResult =
        when (val pick = repo.pickMessage(pkg)) {
            PickResult.NoApp -> SendResult.UNKNOWN_APP
            is PickResult.NoMessages -> SendResult.NO_MESSAGES
            is PickResult.Ok -> {
                val title = "MIRROR · ${pick.label}" + if (test) " (test)" else ""
                if (Notifier.postReminder(context, pkg, title, pick.text)) {
                    repo.markPicked(pick.collectionId, pick.messageId)
                    SendResult.SENT
                } else SendResult.BLOCKED
            }
        }
}
