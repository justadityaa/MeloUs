package echo.music.iad1tya.social

import android.content.Context
import androidx.work.*
import com.google.firebase.auth.FirebaseAuth
import echo.music.iad1tya.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal object MeloUsPushDispatch {
  fun enqueue(context: Context, uid: String, thread: String, message: String) {
    if (!BuildConfig.MELOUS_SOCIAL_BETA) return
    // Dispatch is independent of the successfully stored chat message.
    runCatching {
      val job = OneTimeWorkRequestBuilder<MeloUsPushDispatchWorker>()
        .setInputData(workDataOf("uid" to uid, "thread" to thread, "message" to message))
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
        .build()
      WorkManager.getInstance(context).enqueueUniqueWork("melous-push-" + thread + "-" + message, ExistingWorkPolicy.KEEP, job)
    }
  }
}

class MeloUsPushDispatchWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
  override suspend fun doWork(): Result {
    if (!BuildConfig.MELOUS_SOCIAL_BETA) return Result.success()
    val uid = inputData.getString("uid") ?: return Result.failure()
    val thread = inputData.getString("thread") ?: return Result.failure()
    val message = inputData.getString("message") ?: return Result.failure()
    val user = FirebaseAuth.getInstance().currentUser ?: return Result.success()
    if (user.uid != uid) return Result.success()
    return try {
      val token = user.getIdToken(false).await().token ?: return retryLimited()
      if (FirebaseAuth.getInstance().currentUser?.uid != uid) return Result.success()
      val result = CompletableDeferred<String>()
      val request = Request.Builder().url("wss://melous-relay.onrender.com/push").build()
      val payload = JSONObject().put("token",token).put("thread",thread).put("message",message).toString()
      val ws = client.newWebSocket(request, object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
          webSocket.send(payload)
        }
        override fun onMessage(webSocket: WebSocket, text: String) {
          result.complete(runCatching { JSONObject(text).optString("status","unavailable") }.getOrDefault("unavailable"))
        }
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
          result.complete("retry")
        }
        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
          result.complete("retry")
        }
      })
      try {
        when (withTimeoutOrNull(90000L) { result.await() }) {
          "sent", "denied", "unavailable" -> Result.success()
          else -> retryLimited()
        }
      } finally { ws.cancel() }
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { retryLimited() }
  }

  private fun retryLimited(): Result = if (runAttemptCount < 3) Result.retry() else Result.failure()

  companion object {
    private val client = OkHttpClient.Builder().connectTimeout(75, TimeUnit.SECONDS)
      .readTimeout(0, TimeUnit.SECONDS).build()
  }
}
