package app.phoneagent

import android.app.Application
import app.phoneagent.agent.AgentRuntime

class PhoneAgentApp : Application() {
    lateinit var runtime: AgentRuntime
        private set

    override fun onCreate() {
        super.onCreate()
        runtime = AgentRuntime(this)
    }
}
