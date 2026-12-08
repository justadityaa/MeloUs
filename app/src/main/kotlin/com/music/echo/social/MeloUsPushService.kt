package echo.music.iad1tya.social

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import echo.music.iad1tya.BuildConfig
import echo.music.iad1tya.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.UUID

internal object MeloUsPush {
  private const val CHANNEL = "melous_private_messages_v1"
  private const val PREFS = "melous_push_installation"

  fun lockScreenPreviews(context: Context, uid: String): Boolean =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("lock_preview:" + uid, true)

  fun setLockScreenPreviews(context: Context, uid: String, enabled: Boolean) {
    if (FirebaseAuth.getInstance().currentUser?.uid != uid) return
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
      .putBoolean("lock_preview:" + uid, enabled).apply()
    // Clear existing previews when privacy preference changes, without touching music playback.
    val manager = context.getSystemService(NotificationManager::class.java)
    manager?.activeNotifications?.filter { it.tag == "melous-social-" + uid }
      ?.forEach { manager.cancel(it.tag, it.id) }
  }
  @Synchronized private fun deviceId(context: Context): String {
    val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    return p.getString("device", null) ?: UUID.randomUUID().toString().also {
      p.edit().putString("device", it).apply()
    }
  }

  suspend fun register(context: Context, uid: String) {
    if (!BuildConfig.MELOUS_SOCIAL_BETA) return
    try {
      val messaging = FirebaseMessaging.getInstance()
      messaging.isAutoInitEnabled = true
      val token = messaging.token.await()
      if (FirebaseAuth.getInstance().currentUser?.uid == uid) {
        FirebaseFirestore.getInstance().collection("privateUsers").document(uid)
          .collection("pushDevices").document(deviceId(context))
          .set(mapOf("token" to token, "updatedAt" to FieldValue.serverTimestamp())).await()
      }
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { /* Existing local notifications remain available; retry at next launch. */ }
  }

  fun refresh(context: Context, token: String) {
    if (!BuildConfig.MELOUS_SOCIAL_BETA) return
    val uid = FirebaseAuth.getInstance().currentUser?.uid ?: return
    FirebaseFirestore.getInstance().collection("privateUsers").document(uid)
      .collection("pushDevices").document(deviceId(context))
      .set(mapOf("token" to token, "updatedAt" to FieldValue.serverTimestamp()))
  }

  fun signOut(context: Context, auth: FirebaseAuth) {
    val uid = auth.currentUser?.uid
    // Immediately revoke the local account; data messages for a signed-out account are discarded.
    if (uid != null) {
      FirebaseFirestore.getInstance().collection("privateUsers").document(uid)
        .collection("pushDevices").document(deviceId(context)).delete()
    }
    auth.signOut()
    if (uid != null) {
      val manager = context.getSystemService(NotificationManager::class.java)
      manager?.activeNotifications?.filter { it.tag == "melous-social-" + uid }
        ?.forEach { manager.cancel(it.tag, it.id) }
    }
    if (BuildConfig.MELOUS_SOCIAL_BETA) {
      runCatching {
        val messaging = FirebaseMessaging.getInstance()
        messaging.isAutoInitEnabled = false
        messaging.deleteToken()
      }
    }
  }

  @Synchronized fun post(context: Context, uid: String, threadId: String, messageId: String, invitation: Boolean,
    sender: String? = null, preview: String? = null) {
    if (!BuildConfig.MELOUS_SOCIAL_BETA || FirebaseAuth.getInstance().currentUser?.uid != uid) return
    if (threadId.length !in 1..257 || '/' in threadId || messageId.length !in 1..128 || '/' in messageId) return
    if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context,
      Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
    val manager = context.getSystemService(NotificationManager::class.java) ?: return
    if (!manager.areNotificationsEnabled()) return
    if (Build.VERSION.SDK_INT >= 26) {
      manager.createNotificationChannel(NotificationChannel(CHANNEL, "MeloUs messages",
        NotificationManager.IMPORTANCE_HIGH).apply { description = "Private messages and listening invitations" })
    }
    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    val key = "seen:" + uid
    val event = threadId + "/" + messageId
    val recent = prefs.getString(key, "").orEmpty().split("\n").filter { it.isNotBlank() }
    if (event in recent) return
    val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
    launch.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
    launch.putExtra(MeloUsChatRoute.EXTRA_ACCOUNT, uid)
    launch.putExtra(MeloUsChatRoute.EXTRA_THREAD, threadId)
    val pending = PendingIntent.getActivity(context, (uid + threadId).hashCode(), launch,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    val displayTitle = sender?.take(60)?.takeIf { it.isNotBlank() } ?: "MeloUs"
    val content = preview?.take(400)?.takeIf { it.isNotBlank() } ?:
      if (invitation) "Listening invitation" else "New private message"
    val public = NotificationCompat.Builder(context, CHANNEL)
      .setSmallIcon(R.drawable.melous_notification).setContentTitle("MeloUs")
      .setContentText("New private message").build()
    val builder = NotificationCompat.Builder(context, CHANNEL)
      .setSmallIcon(R.drawable.melous_notification)
      .setColor(0xFFC51C35.toInt())
      .setContentTitle(displayTitle)
      .setContentText(content)
      .setStyle(NotificationCompat.BigTextStyle().bigText(content))
      .setPublicVersion(public)
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setVisibility(if (lockScreenPreviews(context, uid)) NotificationCompat.VISIBILITY_PUBLIC else NotificationCompat.VISIBILITY_PRIVATE)
      .setContentIntent(pending)
      .setAutoCancel(true)
    if (Build.VERSION.SDK_INT >= 24) {
      builder.addAction(MeloUsReply.action(context, uid, threadId, messageId))
    }
    try {
      manager.notify("melous-social-" + uid, threadId.hashCode(), builder.build())
      prefs.edit().putString(key, (recent + event).takeLast(200).joinToString("\n")).apply()
    } catch (_: SecurityException) { }
  }
}

class MeloUsPushService : FirebaseMessagingService() {
  override fun onNewToken(token: String) {
    super.onNewToken(token)
    runCatching { MeloUsPush.refresh(applicationContext, token) }
  }

  override fun onMessageReceived(message: RemoteMessage) {
    val d = message.data
    if (d["kind"] != "melous_private_message") return
    val uid = d["account"] ?: return
    val thread = d["thread"] ?: return
    val id = d["message"] ?: return
    MeloUsPreviewWorker.enqueue(applicationContext, uid, thread, id, d["invitation"] == "true")
  }
}
