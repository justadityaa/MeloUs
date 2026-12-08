package echo.music.iad1tya.social

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import androidx.work.*
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import echo.music.iad1tya.BuildConfig
import echo.music.iad1tya.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.UUID
import java.util.concurrent.TimeUnit

internal object MeloUsReply {
  const val ACTION = "echo.music.iad1tya.MELOUS_REPLY"
  const val INPUT = "melous_reply_text"

  fun action(context: Context, uid: String, thread: String, messageId: String): NotificationCompat.Action {
    val intent = Intent(context, MeloUsReplyReceiver::class.java).setAction(ACTION)
      .setData(Uri.Builder().scheme("melous-reply").authority("local")
        .appendPath(uid).appendPath(thread).appendPath(messageId).build())
    val flags = PendingIntent.FLAG_CANCEL_CURRENT or
      (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
    val pending = PendingIntent.getBroadcast(context, 0, intent, flags)
    return NotificationCompat.Action.Builder(android.R.drawable.ic_menu_send, "Reply", pending)
      .addRemoteInput(RemoteInput.Builder(INPUT).setLabel("Type a reply").build())
      .setAllowGeneratedReplies(false)
      .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
      .setAuthenticationRequired(true)
      .build()
  }

  fun status(context: Context, uid: String, thread: String, label: String) {
    if (FirebaseAuth.getInstance().currentUser?.uid != uid) return
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
    launch.putExtra(MeloUsChatRoute.EXTRA_ACCOUNT, uid)
    launch.putExtra(MeloUsChatRoute.EXTRA_THREAD, thread)
    val pending = PendingIntent.getActivity(context, (uid + thread).hashCode(), launch,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    val n = NotificationCompat.Builder(context, "melous_private_messages_v1")
      .setSmallIcon(R.drawable.melous_notification)
      .setContentTitle("MeloUs").setContentText(label)
      .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setOnlyAlertOnce(true)
      .setAutoCancel(true).setContentIntent(pending).build()
    runCatching { context.getSystemService(NotificationManager::class.java)
      .notify("melous-social-" + uid, thread.hashCode(), n) }
  }
}

class MeloUsReplyReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (!BuildConfig.MELOUS_SOCIAL_BETA || intent.action != MeloUsReply.ACTION) return
    val uri = intent.data ?: return
    if (uri.scheme != "melous-reply" || uri.authority != "local") return
    val parts = uri.pathSegments
    if (parts.size != 3) return
    val (uid, thread, messageId) = parts
    if (uid.length !in 1..128 || thread.length !in 1..257 || messageId.length !in 1..128 ||
        parts.any { '/' in it } || FirebaseAuth.getInstance().currentUser?.uid != uid) return
    val body = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(MeloUsReply.INPUT)
      ?.toString()?.trim()?.take(1000) ?: return
    if (body.isBlank()) return
    val pending = goAsync()
    try {
      val job = OneTimeWorkRequestBuilder<MeloUsReplyWorker>()
        .setInputData(workDataOf("uid" to uid, "thread" to thread, "body" to body, "id" to UUID.randomUUID().toString()))
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
        .build()
      WorkManager.getInstance(context).enqueue(job)
      MeloUsReply.status(context, uid, thread, "Sending reply…")
    } catch (_: Exception) {
      MeloUsReply.status(context, uid, thread, "Reply could not be sent. Open the chat to retry.")
    } finally { pending.finish() }
  }
}

class MeloUsReplyWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
  override suspend fun doWork(): Result {
    if (!BuildConfig.MELOUS_SOCIAL_BETA) return Result.failure()
    val uid = inputData.getString("uid") ?: return Result.failure()
    val thread = inputData.getString("thread") ?: return Result.failure()
    val body = inputData.getString("body") ?: return Result.failure()
    val id = inputData.getString("id") ?: return Result.failure()
    if (FirebaseAuth.getInstance().currentUser?.uid != uid || body.isBlank() || body.length > 1000 ||
      thread.length !in 1..257 || '/' in thread || '/' in id) return Result.failure()
    return try {
      val db = FirebaseFirestore.getInstance()
      val ref = db.collection("threads").document(thread)
      val message = ref.collection("messages").document(id)
      db.runTransaction { tx ->
        val members = (tx.get(ref).get("members") as? List<*>)?.filterIsInstance<String>().orEmpty()
        check(members.size == 2 && uid in members && members.joinToString("_") == thread)
        if (!tx.get(message).exists()) {
          tx.set(message, mapOf("sender" to uid, "text" to body, "createdAt" to FieldValue.serverTimestamp()))
        }
      }.await()
      MeloUsPushDispatch.enqueue(applicationContext, uid, thread, id)
      MeloUsReply.status(applicationContext, uid, thread, "Reply sent")
      Result.success()
    } catch (e: CancellationException) { throw e }
    catch (e: Exception) {
      val denied = e is FirebaseFirestoreException && (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED ||
        e.code == FirebaseFirestoreException.Code.UNAUTHENTICATED)
      if (!denied && runAttemptCount < 3) Result.retry()
      else {
        MeloUsReply.status(applicationContext, uid, thread, "Reply not sent. Open chat to retry.")
        Result.failure()
      }
    }
  }
}
