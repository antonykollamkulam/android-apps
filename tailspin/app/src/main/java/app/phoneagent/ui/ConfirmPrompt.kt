package app.phoneagent.ui

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

/** The accessibility service never taps this. The person at the phone does. */
object ConfirmPrompt {
    private val gate = Any()

    @Volatile
    private var pending: CompletableDeferred<Boolean>? = null

    fun decline(): Boolean {
        return synchronized(gate) {
            val active = pending
            pending = null
            active?.complete(false) == true
        }
    }

    fun answer(value: Boolean) {
        pending?.complete(value)
    }

    suspend fun ask(context: Context, headline: String, body: String): Boolean {
        val deferred = CompletableDeferred<Boolean>()
        synchronized(gate) {
            pending?.complete(false)
            pending = deferred
        }
        context.startActivity(intent(context, headline, body, finish = false))
        val answer = withTimeoutOrNull(60_000) { deferred.await() }
        synchronized(gate) {
            if (pending === deferred) pending = null
        }
        if (answer == null) {
            context.startActivity(intent(context, headline, body, finish = true))
            return false
        }
        return answer
    }

    private fun intent(context: Context, headline: String, body: String, finish: Boolean) =
        Intent(context, ConfirmActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(ConfirmActivity.EXTRA_HEADLINE, headline)
            putExtra(ConfirmActivity.EXTRA_BODY, body)
            putExtra(ConfirmActivity.EXTRA_FINISH, finish)
        }
}
