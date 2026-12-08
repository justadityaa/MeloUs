package echo.music.iad1tya.social

import android.content.Context
import androidx.work.*
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import echo.music.iad1tya.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

class MeloUsPreviewWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
  override suspend fun doWork(): Result {
    val uid = inputData.getString("uid") ?: return Result.failure()
    val thread = inputData.getString("thread") ?: return Result.failure()
    val id = inputData.getString("id") ?: return Result.failure()
    val invitation = inputData.getBoolean("invitation", false)
    if (!BuildConfig.MELOUS_SOCIAL_BETA || FirebaseAuth.getInstance().currentUser?.uid != uid) return Result.success()
    try {
      val db = FirebaseFirestore.getInstance()
      val ref = db.collection("threads").document(thread)
      val data = withTimeoutOrNull(10000L) {
        val members = (ref.get().await().get("members") as? List<*>)?.filterIsInstance<String>().orEmpty()
        if (members.size != 2 || uid !in members) return@withTimeoutOrNull null
        val msg = ref.collection("messages").document(id).get().await()
        val sender = msg.getString("sender") ?: return@withTimeoutOrNull null
        if (sender == uid || sender !in members) return@withTimeoutOrNull null
        val name = runCatching { db.collection("profiles").document(sender).get().await().getString("displayName") }.getOrNull()
        val nickname = runCatching { db.collection("privateUsers").document(uid).collection("nicknames").document(sender).get().await().getString("nickname") }.getOrNull()
        Pair(nickname?.takeIf { it.isNotBlank() } ?: name, msg.getString("text"))
      }
      if (data != null) MeloUsPush.post(applicationContext, uid, thread, id, invitation, data.first, data.second)
      else MeloUsPush.post(applicationContext, uid, thread, id, invitation)
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { MeloUsPush.post(applicationContext, uid, thread, id, invitation) }
    return Result.success()
  }

  companion object {
    fun enqueue(context: Context, uid: String, thread: String, id: String, invitation: Boolean) {
      if (FirebaseAuth.getInstance().currentUser?.uid != uid || thread.length !in 1..257 ||
        id.length !in 1..128 || '/' in thread || '/' in id) return
      runCatching {
        val job = OneTimeWorkRequestBuilder<MeloUsPreviewWorker>()
          .setInputData(workDataOf("uid" to uid, "thread" to thread, "id" to id, "invitation" to invitation))
          .build()
        WorkManager.getInstance(context).enqueueUniqueWork("melous-preview-$uid-$thread-$id", ExistingWorkPolicy.KEEP, job)
      }
    }
  }
}
