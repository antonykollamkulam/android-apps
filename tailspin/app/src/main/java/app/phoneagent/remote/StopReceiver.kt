package app.phoneagent.remote

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.phoneagent.agent.AgentRuntime

class StopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        AgentRuntime.from(context).requestStop()
    }
}
