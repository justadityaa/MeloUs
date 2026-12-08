package echo.music.iad1tya.social

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.WindowManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.google.firebase.firestore.Blob
import echo.music.iad1tya.LocalListenTogetherManager
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Locale

private data class SocialProfile(val uid: String, val name: String, val username: String, val bio: String)
private fun DocumentSnapshot.profile() = if (exists()) SocialProfile(id,
  getString("displayName").orEmpty(), getString("username").orEmpty(), getString("bio").orEmpty()) else null
private data class Friendship(val id: String, val sender: String, val recipient: String, val accepted: Boolean) {
  fun peer(uid: String) = if (sender == uid) recipient else sender
}
private fun DocumentSnapshot.friendship(): Friendship? {
  val sender = getString("sender") ?: return null
  val recipient = getString("recipient") ?: return null
  return Friendship(id, sender, recipient, getString("status") == "accepted")
}

internal object MeloUsChatRoute {
  const val EXTRA_ACCOUNT = "melous_notification_account"
  const val EXTRA_THREAD = "melous_notification_thread"
  data class Request(val account: String, val thread: String?)
  var request by mutableStateOf<Request?>(null)
    private set
  fun open(account: String, thread: String? = null) { request = Request(account, thread) }
  fun close() { request = null }
  fun fromIntent(intent: android.content.Intent?) {
    val account = intent?.getStringExtra(EXTRA_ACCOUNT) ?: return
    val thread = intent.getStringExtra(EXTRA_THREAD) ?: return
    intent.removeExtra(EXTRA_ACCOUNT)
    intent.removeExtra(EXTRA_THREAD)
    if (account.length in 1..128 && thread.length in 1..257 && '/' !in thread) open(account, thread)
  }
}
@Composable
fun MeloUsSocialEntry() {
  val uid = remember { runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull() } ?: return
  OutlinedButton(onClick = { MeloUsChatRoute.open(uid) },
    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
    Text("♥   MeloUs Social · Friends & messages")
  }
}
@Composable
fun MeloUsSocialDialogHost(onJoinInvitation: (String) -> Unit) {
  if (!echo.music.iad1tya.BuildConfig.MELOUS_SOCIAL_BETA) return
  val auth = remember { runCatching { FirebaseAuth.getInstance() }.getOrNull() }
  val db = remember { runCatching { FirebaseFirestore.getInstance() }.getOrNull() }
  val uid = auth?.currentUser?.uid ?: return
  if (db == null) return
  val request = MeloUsChatRoute.request
  val open = request?.account == uid
  var initialPeer by remember(request) { mutableStateOf<String?>(null) }
  var loading by remember(request) { mutableStateOf(request?.thread != null) }
  LaunchedEffect(request, uid) {
    if (request == null || request.account != uid) {
      if (request != null) MeloUsChatRoute.close()
      return@LaunchedEffect
    }
    val threadId = request.thread
    if (threadId != null) {
      try {
        val doc = db.collection("threads").document(threadId).get().await()
        val members = (doc.get("members") as? List<*>)?.filterIsInstance<String>().orEmpty()
        if (members.size == 2 && uid in members) initialPeer = members.firstOrNull { it != uid }
      } catch (e: CancellationException) { throw e }
      catch (_: Exception) { /* Fall back to the social hub. */ }
      finally { loading = false }
    }
  }
  val context = LocalContext.current
  val themePrefs = remember(context) { context.getSharedPreferences("melous_chat_theme", Context.MODE_PRIVATE) }
  val themeNames = listOf("Royal Black & Red", "Midnight Blue", "AMOLED", "Purple")
  val accents = listOf(Color(0xFFE43A50), Color(0xFF83AEFF), Color(0xFFE6E6E6), Color(0xFFC09AFF))
  var selectedTheme by remember(uid) { mutableIntStateOf(themePrefs.getInt(uid, 0).coerceIn(0, 3)) }
  if (open) {
    Dialog(onDismissRequest = { MeloUsChatRoute.close() }, properties = DialogProperties(
      usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
      val view = LocalView.current
      SideEffect {
        (view.parent as? DialogWindowProvider)?.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
      }
      MaterialTheme(colorScheme = darkColorScheme(
        primary = accents[selectedTheme], background = if (selectedTheme == 2) Color.Black else Color(0xFF080808),
        surface = if (selectedTheme == 2) Color.Black else Color(0xFF151515), onSurface = Color(0xFFE8E8E8))) {
        Surface(Modifier.fillMaxSize()) {
          if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
          } else key(request) {
            SocialHub(db, uid, onClose = { MeloUsChatRoute.close() },
              onSignOut = { MeloUsChatRoute.close(); MeloUsPush.signOut(context, auth) },
              onJoinInvitation = { code -> MeloUsChatRoute.close(); onJoinInvitation(code) },
              initialPeer = initialPeer, themeName = themeNames[selectedTheme], onNextTheme = {
                selectedTheme = (selectedTheme + 1) % themeNames.size
                themePrefs.edit().putInt(uid, selectedTheme).apply()
              })
          }
        }
      }
    }
  }
}

@Composable
private fun SocialHub(db: FirebaseFirestore, uid: String, onClose: () -> Unit, onSignOut: () -> Unit, onJoinInvitation: (String) -> Unit, initialPeer: String?, themeName: String, onNextTheme: () -> Unit) {
  val scope = rememberCoroutineScope()
  val context = LocalContext.current
  var own by remember { mutableStateOf<SocialProfile?>(null) }
  var outgoing by remember { mutableStateOf<List<Friendship>>(emptyList()) }
  var incoming by remember { mutableStateOf<List<Friendship>>(emptyList()) }
  var blocks by remember { mutableStateOf<Set<String>>(emptySet()) }
  var nicknames by remember { mutableStateOf<Map<String,String>>(emptyMap()) }
  var profiles by remember { mutableStateOf<Map<String,SocialProfile>>(emptyMap()) }
  var error by remember { mutableStateOf<String?>(null) }
  var notice by remember { mutableStateOf<String?>(null) }
  var busy by remember { mutableStateOf(false) }
  var query by remember { mutableStateOf("") }
  var lookup by remember { mutableStateOf<SocialProfile?>(null) }
  var tab by remember { mutableIntStateOf(2) }
  var inboxSearch by remember { mutableStateOf("") }
  var previews by remember { mutableStateOf<Map<String, ChatMessage>>(emptyMap()) }
  var chat by remember(initialPeer) { mutableStateOf(initialPeer) }
  var nicknamePeer by remember { mutableStateOf<String?>(null) }
  var confirmBlock by remember { mutableStateOf<String?>(null) }
  var confirmSignOut by remember { mutableStateOf(false) }
  var reportPeer by remember { mutableStateOf<String?>(null) }
  var confirmDeletion by remember { mutableStateOf(false) }
  var deletionStatus by remember { mutableStateOf<String?>(null) }
  var threadPeers by remember { mutableStateOf<List<String>>(emptyList()) }
  val presencePrefs = remember(context,uid) { context.getSharedPreferences("melous_presence", Context.MODE_PRIVATE) }
  var sharePresence by remember(uid) { mutableStateOf(presencePrefs.getBoolean(uid,false)) }
  var lockScreenPreviews by remember(uid) { mutableStateOf(MeloUsPush.lockScreenPreviews(context, uid)) }
  var avatars by remember { mutableStateOf<Map<String,android.graphics.Bitmap>>(emptyMap()) }
  var activityTimes by remember { mutableStateOf<Map<String,Long>>(emptyMap()) }
  var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
  val manager = LocalListenTogetherManager.current
  val activeRoom = manager?.roomState?.collectAsState()?.value?.roomCode
  val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null && !busy) {
      busy = true; error = null; notice = null
      scope.launch {
        try {
          val bytes = encodeSocialAvatar(context, uri)
          db.collection("avatars").document(uid).set(mapOf("image" to Blob.fromBytes(bytes),
            "updatedAt" to FieldValue.serverTimestamp())).await()
          notice = "Profile picture saved"
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = "Could not save picture. Try a different image or check connectivity." }
        finally { busy = false }
      }
    }
  }
  val privateUser = db.collection("privateUsers").document(uid)
  val friends = (outgoing + incoming).distinctBy { it.id }
  fun act(success: String, action: suspend () -> Unit) {
    if (busy) return
    busy = true; error = null; notice = null
    scope.launch {
      try { action(); notice = success }
      catch (e: CancellationException) { throw e }
      catch (_: Exception) { error = "Action could not complete. Check your connection or friendship status and retry." }
      finally { busy = false }
    }
  }
  DisposableEffect(db, uid) {
    val a = db.collection("profiles").document(uid).addSnapshotListener { s, e ->
      if (e != null) error = "Unable to load your profile." else own = s?.profile()
    }
    val b = db.collection("friendships").whereEqualTo("sender", uid).addSnapshotListener { s,e ->
      if (e != null) error = "Unable to load sent requests." else outgoing = s?.documents.orEmpty().mapNotNull { it.friendship() }
    }
    val c = db.collection("friendships").whereEqualTo("recipient", uid).addSnapshotListener { s,e ->
      if (e != null) error = "Unable to load received requests." else incoming = s?.documents.orEmpty().mapNotNull { it.friendship() }
    }
    val d = privateUser.collection("blocks").addSnapshotListener { s,e ->
      if (e != null) error = "Unable to load blocked accounts." else blocks = s?.documents.orEmpty().map { it.id }.toSet()
    }
    val f = privateUser.collection("nicknames").addSnapshotListener { s,e ->
      if (e != null) error = "Unable to load nicknames." else nicknames = s?.documents.orEmpty().associate { it.id to it.getString("nickname").orEmpty() }
    }
    val g = db.collection("threads").whereArrayContains("members", uid).addSnapshotListener { snap,e ->
      // Direct friend lookups keep the inbox usable with older deployed list rules.
      if (e == null) threadPeers = snap?.documents.orEmpty().mapNotNull { doc ->
        (doc.get("members") as? List<*>)?.filterIsInstance<String>()?.firstOrNull { it != uid }
      }.distinct()
    }
    val deletion = db.collection("deletionRequests").document(uid).addSnapshotListener { doc,e ->
      if (e == null) deletionStatus = doc?.getString("status")
    }
    onDispose { a.remove(); b.remove(); c.remove(); d.remove(); f.remove(); g.remove(); deletion.remove() }
  }
  val peerIds = (friends.map { it.peer(uid) } + threadPeers + listOfNotNull(chat)).distinct().sorted()
  val inboxPeers = (threadPeers + friends.filter { it.accepted }.map { it.peer(uid) }).distinct().filterNot { it in blocks }
  DisposableEffect(db, uid, inboxPeers.sorted()) {
    val regs = inboxPeers.map { peer ->
      val thread = db.collection("threads").document(listOf(uid, peer).sorted().joinToString("_"))
      thread.collection("messages").orderBy("createdAt", Query.Direction.DESCENDING).limit(1)
        .addSnapshotListener { snap, e ->
          if (e == null) {
            val msg = snap?.documents?.firstOrNull()?.chatMessage()
            previews = if (msg != null) previews + (peer to msg) else previews - peer
          }
        }
    }
    onDispose { regs.forEach { it.remove() } }
  }
  LaunchedEffect(peerIds, blocks) {
    val result = mutableMapOf<String,SocialProfile>()
    for (id in peerIds.filterNot { it in blocks }) {
      try { db.collection("profiles").document(id).get().await().profile()?.let { result[id] = it } }
      catch (e: CancellationException) { throw e }
      catch (_: Exception) { /* Blocked or unavailable profile: show generic fallback. */ }
    }
    profiles = result
  }
  val visibleAvatarIds = (peerIds.filterNot { it in blocks } + uid).distinct()
  DisposableEffect(db, visibleAvatarIds) {
    avatars = emptyMap()
    val regs = visibleAvatarIds.map { id -> db.collection("avatars").document(id).addSnapshotListener { doc, e ->
      val bitmap = if (e == null) decodeSocialAvatar(doc?.getBlob("image")?.toBytes()) else null
      avatars = if (bitmap != null) avatars + (id to bitmap) else avatars - id
    } }
    onDispose { regs.forEach { it.remove() } }
  }
  val presenceIds = friends.filter { it.accepted && it.peer(uid) !in blocks }.map { it.peer(uid) }.distinct().sorted()
  DisposableEffect(db, presenceIds) {
    activityTimes = emptyMap()
    val regs = presenceIds.map { id -> db.collection("presence").document(id).addSnapshotListener { doc, e ->
      val time = if (e == null) doc?.getTimestamp("lastActive")?.toDate()?.time else null
      activityTimes = if (time != null) activityTimes + (id to time) else activityTimes - id
    } }
    onDispose { regs.forEach { it.remove() } }
  }
  LaunchedEffect(Unit) {
    while (true) { now = System.currentTimeMillis(); delay(30000) }
  }
  fun label(peer: String): String = nicknames[peer]?.takeIf { it.isNotBlank() }
    ?: profiles[peer]?.name?.takeIf { it.isNotBlank() } ?: "MeloUs user"

  fun inviteFriend(peer: String) {
    act("Listening invitation sent") {
      val listening = checkNotNull(manager)
      val profile = checkNotNull(own)
      val code = listening.roomState.value?.roomCode ?: run {
        listening.createRoom(profile.username)
        withTimeoutOrNull(15000L) { listening.roomState.first { it?.roomCode?.length == 8 }?.roomCode } ?: throw IllegalStateException("Room creation timed out")
      }
      val members = listOf(uid, peer).sorted()
      val thread = db.collection("threads").document(members.joinToString("_"))
      try { check(thread.get().await().exists()) }
      catch (e: CancellationException) { throw e }
      catch (_: Exception) {
        try { thread.set(mapOf("members" to members, "createdAt" to FieldValue.serverTimestamp())).await() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { check(thread.get().await().exists()) }
      }
      val message = thread.collection("messages").add(mapOf("sender" to uid, "text" to "Listen together invitation",
        "roomCode" to code, "createdAt" to FieldValue.serverTimestamp())).await()
      MeloUsPushDispatch.enqueue(context, uid, thread.id, message.id)
    }

  }

  if (chat != null) {
    val peer = chat ?: return
    val friendship = friends.firstOrNull { it.accepted && it.peer(uid) == peer }
    val canSend = friendship != null && peer !in blocks
    PrivateChat(db, uid, peer, label(peer), profiles[peer]?.username.orEmpty(), avatars[peer],
      activeRoom, canSend, onBack = { chat = null }, onJoinInvitation = onJoinInvitation,
      themeName = themeName, onNextTheme = onNextTheme,
      onInvite = if (canSend && manager != null && own != null && !busy) ({ inviteFriend(peer) }) else null,
      onNickname = { nicknamePeer = peer }, onBlock = { confirmBlock = peer }, onReport = { reportPeer = peer },
      onRemove = if (friendship != null) ({ act("Friend removed") { db.collection("friendships").document(friendship.id).delete().await() } }) else null,
      notice = notice, hubError = error)
  } else Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(16.dp)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Text("MeloUs", fontWeight = FontWeight.Bold, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
      TextButton(onClick = onClose) { Text("Close") }
    }
    TabRow(selectedTabIndex = tab) {
      listOf("Friends", "Find", "Chats", "Profile").forEachIndexed { i, title ->
        Tab(selected = tab == i, onClick = { tab = i; error = null; notice = null }, text = { Text(title) })
      }
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp)) }
    notice?.let { Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(vertical = 8.dp)) }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    when (tab) {
      0 -> LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val visible = friends.filter { it.peer(uid) !in blocks }
        item { Text("Your people", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp)) }
        if (visible.isEmpty()) item { Text("No friends yet. Find someone using their exact username or MeloUs ID.") }
        items(visible.sortedBy { if (!it.accepted && it.recipient == uid) 0 else if (it.accepted) 1 else 2 }, key = { it.id }) { f ->
          val peer = f.peer(uid)
          var menu by remember(f.id) { mutableStateOf(false) }
          Row(Modifier.fillMaxWidth().clickable(enabled = f.accepted) { chat = peer }.padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SocialAvatar(avatars[peer], label(peer), 54)
            Column(Modifier.weight(1f)) {
              Text(label(peer), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
              Text(profiles[peer]?.let { "@" + it.username } ?: "MeloUs user", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
              if (!f.accepted) Text(if (f.recipient == uid) "Incoming request" else "Request sent", style = MaterialTheme.typography.labelSmall)
            }
            if (f.accepted) {
              IconButton(enabled = !busy && manager != null && own != null, onClick = { inviteFriend(peer) }) {
                Icon(Icons.Default.PlayArrow, contentDescription = "Listen together")
              }
            } else if (f.recipient == uid) {
              TextButton(enabled = !busy, onClick = { act("Request accepted") { db.collection("friendships").document(f.id).update("status", "accepted").await() } }) { Text("Accept") }
            }
            Box {
              IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "Friend options") }
              DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (f.accepted) {
                  DropdownMenuItem(text = { Text("Private nickname") }, onClick = { menu = false; nicknamePeer = peer })
                }
                DropdownMenuItem(text = { Text(if (f.accepted) "Remove friend" else "Cancel request") },
                  onClick = { menu = false; act("Friendship updated") { db.collection("friendships").document(f.id).delete().await() } })
                DropdownMenuItem(text = { Text("Block") }, onClick = { menu = false; confirmBlock = peer })
                DropdownMenuItem(text = { Text("Report") }, onClick = { menu = false; reportPeer = peer })
              }
            }
          }
        }
        if (blocks.isNotEmpty()) {
          item { Text("Blocked accounts", style = MaterialTheme.typography.titleMedium) }
          items(blocks.sorted(), key = { "blocked-" + it }) { peer ->
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text(peer, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
              TextButton(enabled = !busy, onClick = { act("Account unblocked") { privateUser.collection("blocks").document(peer).delete().await() } }) { Text("Unblock") }
            }
          }
        }
      }
      1 -> Column(Modifier.weight(1f).padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(value = query, onValueChange = { query = it.take(128); lookup = null },
          label = { Text("Exact @username or MeloUs ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Button(enabled = !busy && query.isNotBlank(), onClick = {
          val q = query.trim()
          act("Search finished") {
            lookup = null
            val name = q.removePrefix("@").lowercase(Locale.ROOT)
            var target = if (name.matches(Regex("^[a-z0-9_]{3,24}$"))) db.collection("usernames").document(name).get().await().getString("uid") else null
            if (target == null && !q.startsWith("@") && q.matches(Regex("^[A-Za-z0-9_-]{1,128}$"))) target = q
            lookup = target?.takeIf { it != uid && it !in blocks }?.let { db.collection("profiles").document(it).get().await().profile() }
          }
        }) { Text("Search") }
        lookup?.let { person ->
          Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
              Text(person.name, style = MaterialTheme.typography.titleLarge)
              Text("@" + person.username)
              Text(person.bio)
              val existing = friends.firstOrNull { it.peer(uid) == person.uid }
              if (existing != null) Text(if (existing.accepted) "Already friends" else "Request pending")
              else Button(enabled = !busy, onClick = {
                act("Friend request sent") {
                  db.collection("friendships").document(uid + "_" + person.uid).set(mapOf(
                    "sender" to uid, "recipient" to person.uid, "status" to "pending",
                    "createdAt" to FieldValue.serverTimestamp())).await()
                }
              }) { Text("Send friend request") }
            }
          }
        }
        if (lookup == null && notice == "Search finished") Text("No matching available account.")
      }
      2 -> Column(Modifier.weight(1f).padding(top = 10.dp)) {
        OutlinedTextField(inboxSearch, { inboxSearch = it.take(80) }, placeholder = { Text("Search messages") },
          modifier = Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(24.dp))
        Spacer(Modifier.height(14.dp))
        Text("Messages", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        val visible = inboxPeers.filter { inboxSearch.isBlank() || label(it).contains(inboxSearch, true) ||
          profiles[it]?.username?.contains(inboxSearch,true) == true || previews[it]?.text?.contains(inboxSearch,true) == true }
          .sortedWith(compareByDescending<String> { previews[it]?.time ?: 0L }.thenBy { label(it).lowercase(Locale.ROOT) })
        LazyColumn(Modifier.weight(1f)) {
          if (visible.isEmpty()) item { Text("No conversations yet. Find a friend to start chatting.", Modifier.padding(vertical = 20.dp)) }
          items(visible, key = { "conversation-" + it }) { peer ->
            val preview = previews[peer]
            Row(Modifier.fillMaxWidth().clickable { chat = peer }.padding(vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
              SocialAvatar(avatars[peer], label(peer), 58)
              Column(Modifier.weight(1f)) {
                Text(label(peer), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (preview == null) "Start a conversation" else
                  (if (preview.sender == uid) "You: " else "") + preview.text,
                  color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                  maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
              if (preview != null && preview.time > 0) Text(java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(preview.time)),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
          }
        }
      }
      else -> {
        var name by remember(own?.name) { mutableStateOf(own?.name.orEmpty()) }
        var bio by remember(own?.bio) { mutableStateOf(own?.bio.orEmpty()) }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          item {
            SocialAvatar(avatars[uid], own?.name ?: "You")
            Row {
              TextButton(enabled = !busy, onClick = { imagePicker.launch("image/*") }) { Text("Choose profile photo") }
              if (avatars[uid] != null) TextButton(enabled = !busy, onClick = {
                act("Profile picture removed") { db.collection("avatars").document(uid).delete().await() }
              }) { Text("Remove") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
              Text("Share recent activity with friends", Modifier.weight(1f))
              Switch(checked = sharePresence, enabled = !busy, onCheckedChange = { value ->
                act(if (value) "Activity sharing enabled" else "Activity sharing disabled") {
                  if (value) db.collection("presence").document(uid).set(mapOf("lastActive" to FieldValue.serverTimestamp())).await()
                  else db.collection("presence").document(uid).delete().await()
                  presencePrefs.edit().putBoolean(uid,value).apply()
                  sharePresence = value
                }
              })
            }
            Text("Optional. Recent activity is an approximate indicator, not guaranteed live status.", style = MaterialTheme.typography.bodySmall)
            Text("Your permanent MeloUs ID", modifier = Modifier.padding(top = 12.dp))
            SelectionContainer { Text(uid, fontWeight = FontWeight.Bold) }
            TextButton(onClick = {
              (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("MeloUs ID", uid))
              notice = "ID copied"
            }) { Text("Copy ID") }
            own?.let { Text("@" + it.username) }
          }
          item { OutlinedTextField(name, { name = it.take(60) }, label = { Text("Display name") }, modifier = Modifier.fillMaxWidth(), singleLine = true) }
          item { OutlinedTextField(bio, { bio = it.take(200) }, label = { Text("Bio") }, modifier = Modifier.fillMaxWidth()) }
          item {
            Button(enabled = own != null && name.isNotBlank() && !busy, onClick = {
              act("Profile updated") { db.collection("profiles").document(uid).update(mapOf("displayName" to name.trim(), "bio" to bio)).await() }
            }) { Text("Save profile") }
            TextButton(onClick = { confirmSignOut = true }) { Text("Sign out") }
          }
          item {
            Text("Account privacy", style = MaterialTheme.typography.titleMedium)
            Row(verticalAlignment = Alignment.CenterVertically) {
              Column(Modifier.weight(1f)) {
                Text("Show messages on lock screen")
                Text("Anyone who can see your lock screen may read the preview. Android notification privacy settings still apply.",
                  style = MaterialTheme.typography.bodySmall)
              }
              Switch(checked = lockScreenPreviews, onCheckedChange = { enabled ->
                MeloUsPush.setLockScreenPreviews(context, uid, enabled)
                lockScreenPreviews = enabled
              })
            }
            Text("Your messages are stored in Firebase and readable by conversation participants. They are not end-to-end encrypted.", style = MaterialTheme.typography.bodySmall)
            Text("Account removal requires an owner review. Other participants' conversation history may be retained.", style = MaterialTheme.typography.bodySmall)
            if (deletionStatus == "pending") {
              Text("Deletion requested · awaiting owner review")
              TextButton(enabled = !busy, onClick = {
                act("Deletion request cancelled") { db.collection("deletionRequests").document(uid).delete().await() }
              }) { Text("Cancel deletion request") }
            } else if (deletionStatus != null) {
              Text("Deletion request: " + deletionStatus)
            } else {
              TextButton(enabled = !busy, onClick = { confirmDeletion = true }) { Text("Request account deletion", color = MaterialTheme.colorScheme.error) }
            }
          }
        }
      }
    }
  }
  nicknamePeer?.let { peer ->
    var value by remember(peer) { mutableStateOf(nicknames[peer].orEmpty()) }
    AlertDialog(onDismissRequest = { nicknamePeer = null }, title = { Text("Private nickname") },
      text = { OutlinedTextField(value, { value = it.take(60) }, label = { Text("Only you can see this") }) },
      confirmButton = { TextButton(onClick = {
        nicknamePeer = null
        act("Nickname saved") {
          val doc = privateUser.collection("nicknames").document(peer)
          if (value.isBlank()) doc.delete().await() else doc.set(mapOf("nickname" to value.trim())).await()
        }
      }) { Text("Save") } },
      dismissButton = { TextButton(onClick = { nicknamePeer = null }) { Text("Cancel") } })
  }
  confirmBlock?.let { peer ->
    AlertDialog(onDismissRequest = { confirmBlock = null }, title = { Text("Block this account?") },
      text = { Text("New messages and friend requests will be blocked. Existing chat history is retained.") },
      confirmButton = { TextButton(onClick = {
        confirmBlock = null
        act("Account blocked") { privateUser.collection("blocks").document(peer).set(mapOf("createdAt" to FieldValue.serverTimestamp())).await() }
      }) { Text("Block") } }, dismissButton = { TextButton(onClick = { confirmBlock = null }) { Text("Cancel") } })
  }
  reportPeer?.let { peer ->
    var category by remember(peer) { mutableStateOf("harassment") }
    AlertDialog(onDismissRequest = { reportPeer = null }, title = { Text("Report account") },
      text = {
        Column {
          Text("Record a private report. Moderation review is not yet available; block the account to prevent contact.")
          listOf("harassment","spam","impersonation","other").forEach { option ->
            Row(verticalAlignment = Alignment.CenterVertically) {
              RadioButton(selected = category == option, onClick = { category = option })
              Text(option)
            }
          }
        }
      },
      confirmButton = { TextButton(onClick = {
        reportPeer = null
        act("Report recorded") { privateUser.collection("reports").document(peer).set(mapOf("category" to category, "createdAt" to FieldValue.serverTimestamp())).await() }
      }) { Text("Record report") } },
      dismissButton = { TextButton(onClick = { reportPeer = null }) { Text("Cancel") } })
  }
  if (confirmDeletion) AlertDialog(onDismissRequest = { confirmDeletion = false },
    title = { Text("Request account deletion?") },
    text = { Text("This sends a deletion request to the owner. It does not immediately delete your account. You may cancel before review begins. Copies of messages in other participants' conversations may be retained.") },
    confirmButton = { TextButton(onClick = {
      confirmDeletion = false
      act("Deletion request submitted") {
        db.collection("deletionRequests").document(uid).set(mapOf("status" to "pending", "createdAt" to FieldValue.serverTimestamp())).await()
      }
    }) { Text("Submit request") } },
    dismissButton = { TextButton(onClick = { confirmDeletion = false }) { Text("Cancel") } })
  if (confirmSignOut) AlertDialog(onDismissRequest = { confirmSignOut = false }, title = { Text("Sign out of MeloUs?") },
    text = { Text("Your account and private messages are kept online.") },
    confirmButton = { TextButton(onClick = onSignOut) { Text("Sign out") } },
    dismissButton = { TextButton(onClick = { confirmSignOut = false }) { Text("Cancel") } })
}

private data class ChatMessage(val id: String, val sender: String, val text: String, val roomCode: String?, val time: Long)
private fun DocumentSnapshot.chatMessage(): ChatMessage? {
  val sender = getString("sender") ?: return null
  return ChatMessage(id, sender, getString("text").orEmpty(), getString("roomCode"),
    getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)?.toDate()?.time ?: 0L)
}

@Composable
private fun PrivateChat(db: FirebaseFirestore, uid: String, peer: String, title: String,
  username: String, avatar: android.graphics.Bitmap?, activeRoom: String?, canSend: Boolean,
  onBack: () -> Unit, onJoinInvitation: (String) -> Unit, themeName: String, onNextTheme: () -> Unit,
  onInvite: (() -> Unit)?, onNickname: () -> Unit, onBlock: () -> Unit, onReport: () -> Unit,
  onRemove: (() -> Unit)?, notice: String?, hubError: String?) {
  var menu by remember { mutableStateOf(false) }
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val wallpaper = remember(uid, peer) { MeloUsWallpaperState(context.applicationContext, uid, peer) }
  LaunchedEffect(wallpaper) { wallpaper.load() }
  val members = remember(uid, peer) { listOf(uid, peer).sorted() }
  val thread = remember(db, members) { db.collection("threads").document(members.joinToString("_")) }
  var ready by remember(thread) { mutableStateOf(false) }
  var retry by remember { mutableIntStateOf(0) }
  var error by remember { mutableStateOf<String?>(null) }
  var history by remember(thread) { mutableStateOf<Map<String,ChatMessage>>(emptyMap()) }
  var cursor by remember(thread) { mutableStateOf<DocumentSnapshot?>(null) }
  var more by remember(thread) { mutableStateOf(true) }
  var loadingOlder by remember(thread) { mutableStateOf(false) }
  val messages = remember(history) { history.values.sortedWith(compareByDescending<ChatMessage> { it.time }.thenByDescending { it.id }) }
  var draft by remember { mutableStateOf("") }
  var sending by remember { mutableStateOf(false) }
  var inviteToJoin by remember { mutableStateOf<String?>(null) }
  val listState = rememberLazyListState()
  LaunchedEffect(thread, retry) {
    ready = false; error = null
    try {
      // Rules intentionally deny reading nonexistent threads. Try an authorized create, then read.
      try { thread.get().await().takeIf { it.exists() } ?: throw IllegalStateException("Missing thread") }
      catch (e: CancellationException) { throw e }
      catch (_: Exception) {
        try { thread.set(mapOf("members" to members, "createdAt" to FieldValue.serverTimestamp())).await() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { check(thread.get().await().exists()) }
      }
      ready = true
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { error = "Conversation unavailable. Check friendship and internet connection." }
  }
  val messageQuery = remember(thread) { thread.collection("messages").orderBy("createdAt", Query.Direction.DESCENDING) }
  DisposableEffect(thread, ready) {
    val reg = if (ready) messageQuery.limit(100)
      .addSnapshotListener { snapshot, e ->
        if (e != null) error = "Could not load messages."
        else if (snapshot != null) {
          val docs = snapshot.documents
          history = history + docs.mapNotNull { it.chatMessage() }.associateBy { it.id }
          if (cursor == null && !snapshot.metadata.isFromCache && docs.isNotEmpty()) {
            cursor = docs.last()
            more = docs.size == 100
          }
        }
      } else null
    onDispose { reg?.remove() }
  }
  LaunchedEffect(messages.firstOrNull()?.id) {
    if (messages.isNotEmpty() && listState.firstVisibleItemIndex < 2) listState.scrollToItem(0)
  }
  Column(Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(12.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      IconButton(onClick = onBack) { Icon(Icons.Default.ArrowBack, contentDescription = "Back") }
      SocialAvatar(avatar, title, 42)
      Spacer(Modifier.width(10.dp))
      Column(Modifier.weight(1f)) {
        Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(if (username.isNotBlank()) "@"+username else "Private conversation",
          style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      IconButton(enabled = onInvite != null, onClick = { onInvite?.invoke() }) { Icon(Icons.Default.PlayArrow, contentDescription = "Listen together") }
      Box {
        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, contentDescription = "Chat options") }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
          DropdownMenuItem(text = { Text("Theme · "+themeName) }, onClick = { menu = false; onNextTheme() })
          DropdownMenuItem(text = { Text("Chat wallpaper") }, onClick = { menu = false; wallpaper.showPicker = true })
          if (canSend) DropdownMenuItem(text = { Text("Private nickname") }, onClick = { menu = false; onNickname() })
          if (onRemove != null) DropdownMenuItem(text = { Text("Remove friend") }, onClick = { menu = false; onRemove() })
          DropdownMenuItem(text = { Text("Block") }, onClick = { menu = false; onBlock() })
          DropdownMenuItem(text = { Text("Report") }, onClick = { menu = false; onReport() })
        }
      }
    }
    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
    if (!canSend) Text("Saved conversation · read only", style = MaterialTheme.typography.bodySmall)
    notice?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
    hubError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (!ready && error != null) TextButton(onClick = { retry++ }) { Text("Retry") }
    if (!ready && error == null) LinearProgressIndicator(Modifier.fillMaxWidth())
    Box(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp))) {
      MeloUsWallpaperBackground(wallpaper, Modifier.matchParentSize())
      LazyColumn(Modifier.fillMaxSize().padding(horizontal = 4.dp), state = listState, reverseLayout = true,
      verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 10.dp)) {
      items(messages, key = { it.id }) { msg ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = if (msg.sender == uid) Arrangement.End else Arrangement.Start) {
          if (msg.sender != uid) {
            SocialAvatar(avatar, title, 24)
            Spacer(Modifier.width(6.dp))
          }
          Surface(color = if (msg.sender == uid) {
            if (wallpaper.choice != "none") Color(0xFF711B2F) else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
          } else Color(0xFF242424),
            shape = RoundedCornerShape(20.dp), modifier = Modifier.widthIn(max = 275.dp)) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
              SelectionContainer { Text(msg.text, color = Color.White) }
              if (msg.time > 0L) Text(java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(msg.time)),
                color = Color.White.copy(alpha = 0.7f), style = MaterialTheme.typography.labelSmall)
              msg.roomCode?.takeIf { it.matches(Regex("^[A-Z0-9]{8}$")) && msg.sender != uid }?.let { code ->
                TextButton(onClick = { inviteToJoin = code }) { Text("Open listening room") }
              }
            }
          }
        }
      }
      if (more && cursor != null) item(key = "load-older") {
        TextButton(enabled = !loadingOlder, onClick = {
          val start = cursor ?: return@TextButton
          loadingOlder = true
          scope.launch {
            try {
              val page = messageQuery.startAfter(start).limit(100).get().await().documents
              history = history + page.mapNotNull { it.chatMessage() }.associateBy { it.id }
              if (page.isNotEmpty()) cursor = page.last()
              more = page.size == 100
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { error = "Could not load older messages. Try again." }
            finally { loadingOlder = false }
          }
        }) { Text(if (loadingOlder) "Loading…" else "Load older messages") }
      }
    }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
      OutlinedTextField(draft, { draft = it.take(4000) }, enabled = canSend, placeholder = { Text(if (canSend) "Message…" else "Conversation read only") },
        modifier = Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(28.dp),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Done))
      IconButton(enabled = canSend && ready && !sending && draft.isNotBlank(), onClick = {
        val text = draft.trim()
        sending = true; error = null
        scope.launch {
          try {
            val message = thread.collection("messages").add(mapOf("sender" to uid, "text" to text, "createdAt" to FieldValue.serverTimestamp())).await()
            MeloUsPushDispatch.enqueue(context, uid, thread.id, message.id)
            if (draft.trim() == text) draft = ""
          } catch (e: CancellationException) { throw e }
          catch (_: Exception) { error = "Message not sent. Your draft is retained." }
          finally { sending = false }
        }
      }) { Icon(Icons.Default.Send, contentDescription = if (sending) "Sending" else "Send") }
    }
  }
  MeloUsWallpaperPicker(wallpaper)
  inviteToJoin?.let { code ->
    AlertDialog(onDismissRequest = { inviteToJoin = null }, title = { Text("Open listening invitation?") },
      text = { Text("The room code will be filled in. Join only if you want to, and leave any current room first.") },
      confirmButton = { TextButton(onClick = { inviteToJoin = null; onJoinInvitation(code) }) { Text("Open room") } },
      dismissButton = { TextButton(onClick = { inviteToJoin = null }) { Text("Cancel") } })
  }
}

@Composable
private fun SocialAvatar(bitmap: android.graphics.Bitmap?, name: String, size: Int = 48) {
  Surface(modifier = Modifier.size(size.dp).clip(CircleShape), color = Color(0xFF6C2330)) {
    if (bitmap != null) Image(bitmap.asImageBitmap(), contentDescription = "Profile photo", modifier = Modifier.fillMaxSize(),
      contentScale = androidx.compose.ui.layout.ContentScale.Crop)
    else Box(contentAlignment = Alignment.Center) { Text(name.take(1).uppercase(Locale.ROOT), color = Color.White) }
  }
}
