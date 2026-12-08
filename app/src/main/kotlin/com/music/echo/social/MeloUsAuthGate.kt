package echo.music.iad1tya.social

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import echo.music.iad1tya.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Locale

private fun Context.activityContext(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.activityContext()
  else -> null
}

@Composable
fun MeloUsAuthGate(content: @Composable () -> Unit) {
  if (!BuildConfig.MELOUS_SOCIAL_BETA) {
    content()
    return
  }
  val context = LocalContext.current
  val auth = remember { runCatching { FirebaseAuth.getInstance() }.getOrNull() }
  val db = remember { runCatching { FirebaseFirestore.getInstance() }.getOrNull() }
  var user by remember(auth) { mutableStateOf(auth?.currentUser) }
  var ready by remember { mutableStateOf(false) }
  DisposableEffect(auth) {
    val listener = FirebaseAuth.AuthStateListener { user = it.currentUser; ready = true }
    if (auth != null) auth.addAuthStateListener(listener) else ready = true
    onDispose { auth?.removeAuthStateListener(listener) }
  }
  val uid = user?.uid
  var profileReady by remember(uid) { mutableStateOf<Boolean?>(null) }
  var profileError by remember(uid) { mutableStateOf(false) }
  var retry by remember { mutableIntStateOf(0) }
  LaunchedEffect(uid, retry) {
    if (uid != null && db != null) {
      profileReady = null
      profileError = false
      try {
        val deletion = db.collection("deletionRequests").document(uid).get().await().getString("status")
        if (deletion == "processing" || deletion == "completed") {
          auth?.signOut()
        } else {
          profileReady = db.collection("profiles").document(uid).get().await().exists()
        }
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) { profileError = true }
    }
  }
  if (ready && uid != null && profileReady == true) {
    MeloUsPresence(uid)
    if (db != null) MeloUsIncomingNotifications(db, uid)
    content()
    return
  }

  MaterialTheme(colorScheme = darkColorScheme(
    primary = Color(0xFFE43A50), onPrimary = Color(0xFF120307),
    background = Color(0xFF050505), surface = Color(0xFF151515),
    onBackground = Color(0xFFE5E5E5), onSurface = Color(0xFFE5E5E5),
  )) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
      Column(
        modifier = Modifier.fillMaxSize().systemBarsPadding().imePadding()
          .verticalScroll(rememberScrollState()).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        Text("MeloUs", style = MaterialTheme.typography.displayMedium,
          fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.primary)
        Text("Miles apart, melodies together.", textAlign = TextAlign.Center)
        Spacer(Modifier.height(30.dp))
        if (!ready || (uid != null && profileReady == null && !profileError)) {
          CircularProgressIndicator()
        } else if (auth == null || db == null) {
          Text("Account service is not configured in this build.")
        } else if (uid == null) {
          var busy by remember { mutableStateOf(false) }
          var error by remember { mutableStateOf<String?>(null) }
          val scope = rememberCoroutineScope()
          Text("Sign in to continue", style = MaterialTheme.typography.headlineSmall)
          Spacer(Modifier.height(16.dp))
          Button(
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
            onClick = {
              scope.launch {
                busy = true; error = null
                try {
                  val activity = context.activityContext() ?: error("No activity")
                  val resId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
                  check(resId != 0)
                  val option = GetSignInWithGoogleOption.Builder(context.getString(resId)).build()
                  val credential = CredentialManager.create(context).getCredential(
                    context = activity,
                    request = GetCredentialRequest.Builder().addCredentialOption(option).build(),
                  ).credential
                  check(credential is CustomCredential && credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
                  val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                  auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { error = "Google sign-in could not complete. Check connection and try again." }
                finally { busy = false }
              }
            },
          ) { Text(if (busy) "Connecting..." else "Continue with Google") }
          error?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }
          Spacer(Modifier.height(12.dp))
          Text("Your Google password is never shared with MeloUs.", style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        } else if (profileError) {
          Text("Could not load your profile. Check your connection.")
          Button(onClick = { retry++ }) { Text("Retry") }
          TextButton(onClick = { auth.signOut() }) { Text("Sign out") }
        } else {
          var name by remember(uid) { mutableStateOf(user?.displayName.orEmpty().take(60)) }
          var username by remember(uid) { mutableStateOf("") }
          var busy by remember { mutableStateOf(false) }
          var message by remember { mutableStateOf<String?>(null) }
          val scope = rememberCoroutineScope()
          Text("Create your MeloUs profile", style = MaterialTheme.typography.headlineSmall)
          Spacer(Modifier.height(16.dp))
          OutlinedTextField(name, { name = it.take(60) }, label = { Text("Display name") },
            singleLine = true, modifier = Modifier.fillMaxWidth(), enabled = !busy)
          OutlinedTextField(username, { username = it.lowercase(Locale.ROOT).take(24) },
            label = { Text("Unique username") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(), enabled = !busy)
          Text("3–24 letters, digits or underscores.", style = MaterialTheme.typography.bodySmall)
          Spacer(Modifier.height(16.dp))
          Button(
            enabled = !busy && name.isNotBlank() && username.matches(Regex("^[a-z0-9_]{3,24}$")),
            modifier = Modifier.fillMaxWidth(),
            onClick = {
              scope.launch {
                busy = true; message = null
                try {
                  val profile = db.collection("profiles").document(uid)
                  val reservation = db.collection("usernames").document(username)
                  db.runBatch { batch ->
                    batch.set(profile, mapOf("username" to username, "displayName" to name.trim(),
                      "bio" to "", "createdAt" to FieldValue.serverTimestamp()))
                    batch.set(reservation, mapOf("uid" to uid))
                  }.await()
                  profileReady = true
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { message = "Could not save profile. Try another username or retry." }
                finally { busy = false }
              }
            },
          ) { Text(if (busy) "Saving..." else "Create profile") }
          message?.let { Text(it, color = MaterialTheme.colorScheme.error) }
          TextButton(onClick = { auth.signOut() }, enabled = !busy) { Text("Sign out") }
        }
      }
    }
  }
}


/**
 * Local incoming alerts while the authenticated activity composition is alive.
 * A trusted FCM sender is still required for reliable delivery after process death.
 * Notification text is deliberately generic to protect private conversations.
 */
@Composable
private fun MeloUsIncomingNotifications(db: FirebaseFirestore, uid: String) {
  val context = LocalContext.current.applicationContext
  DisposableEffect(db, uid) {
    val channel = "melous_private_messages_v1"
    val manager = context.getSystemService(android.app.NotificationManager::class.java)
    if (android.os.Build.VERSION.SDK_INT >= 26) {
      manager.createNotificationChannel(android.app.NotificationChannel(
        channel, "MeloUs messages", android.app.NotificationManager.IMPORTANCE_HIGH
      ).apply { description = "Private messages and listening invitations" })
    }
    val startedAt = System.currentTimeMillis()
    val listeners = mutableMapOf<String, com.google.firebase.firestore.ListenerRegistration>()
    val seen = mutableMapOf<String, MutableSet<String>>()
    var disposed = false
    fun notifyMessage(threadId: String, invitation: Boolean) {
      if (disposed || FirebaseAuth.getInstance().currentUser?.uid != uid) return
      if (android.os.Build.VERSION.SDK_INT >= 33 &&
        androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) !=
          android.content.pm.PackageManager.PERMISSION_GRANTED) return
      val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
      launch.addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP)
      launch.putExtra(MeloUsChatRoute.EXTRA_ACCOUNT, uid)
      launch.putExtra(MeloUsChatRoute.EXTRA_THREAD, threadId)
      val intent = android.app.PendingIntent.getActivity(context, threadId.hashCode(), launch,
        android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE)
      val notification = androidx.core.app.NotificationCompat.Builder(context, channel)
        .setSmallIcon(echo.music.iad1tya.R.drawable.notification)
        .setContentTitle(if (invitation) "MeloUs listening invitation" else "New MeloUs message")
        .setContentText(if (invitation) "Open MeloUs to view your invitation." else "Open MeloUs to read your private message.")
        .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
        .setVisibility(androidx.core.app.NotificationCompat.VISIBILITY_PRIVATE)
        .setContentIntent(intent)
        .setAutoCancel(true)
        .build()
      try { manager.notify("melous-social-" + uid, threadId.hashCode(), notification) }
      catch (_: SecurityException) { /* Permission may have changed. */ }
    }
    val threads = db.collection("threads").whereArrayContains("members", uid)
      .addSnapshotListener { snapshot, error ->
        if (disposed || error != null || snapshot == null) return@addSnapshotListener
        val docs = snapshot.documents
        val ids = docs.map { it.id }.toSet()
        (listeners.keys - ids).forEach { id -> listeners.remove(id)?.remove() }
        docs.forEach { doc ->
          if (listeners.containsKey(doc.id)) return@forEach
          val known = seen.getOrPut(doc.id) { mutableSetOf() }
          listeners[doc.id] = doc.reference.collection("messages")
            .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .limit(50)
            .addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) messageListener@{ messages, failure ->
              if (disposed || failure != null || messages == null || messages.metadata.isFromCache) return@messageListener
              var incoming = false
              var invitation = false
              messages.documents.asReversed().forEach { message ->
                if (message.metadata.hasPendingWrites()) return@forEach
                val createdAt = message.getTimestamp("createdAt")?.toDate()?.time ?: return@forEach
                if (known.add(message.id) && createdAt >= startedAt && message.getString("sender") != uid) {
                  incoming = true
                  invitation = invitation || message.getString("roomCode") != null
                }
              }
              if (incoming) notifyMessage(doc.id, invitation)
            }
        }
      }
    onDispose {
      disposed = true
      threads.remove()
      listeners.values.forEach { it.remove() }
      if (FirebaseAuth.getInstance().currentUser?.uid != uid) {
        seen.keys.forEach { manager.cancel("melous-social-" + uid, it.hashCode()) }
      }
    }
  }
}
