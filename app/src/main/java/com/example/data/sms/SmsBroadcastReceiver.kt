package com.example.data.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SmsBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        if (!SmsImportManager.isAutoImportEnabled(context)) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        // Reassemble multi-part SMS by sender address
        val groupedBySender = linkedMapOf<String, StringBuilder>()
        var latestTimestamp = System.currentTimeMillis()
        for (sms in messages) {
            val sender = sms.originatingAddress ?: "unknown"
            val bodyPart = sms.messageBody ?: ""
            if (sms.timestampMillis > 0L) {
                latestTimestamp = sms.timestampMillis
            }
            groupedBySender.getOrPut(sender) { StringBuilder() }.append(bodyPart)
        }

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                for ((sender, bodyBuilder) in groupedBySender) {
                    SmsImportManager.processIncomingSms(
                        context = appContext,
                        senderAddress = sender,
                        body = bodyBuilder.toString(),
                        receivedAtMillis = latestTimestamp
                    )
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
