package echo.music.iad1tya.social

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max

internal suspend fun encodeSocialAvatar(context: Context, uri: Uri): ByteArray = withContext(Dispatchers.IO) {
  val resolver = context.contentResolver
  val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,bounds) }
  check(bounds.outWidth > 0 && bounds.outHeight > 0)
  var sample = 1
  while (max(bounds.outWidth,bounds.outHeight) / sample > 256) sample *= 2
  val options = BitmapFactory.Options().apply { inSampleSize = sample }
  val source = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,options) } ?: error("Image unavailable")
  val scale = minOf(1f,128f / max(source.width,source.height))
  val image = Bitmap.createScaledBitmap(source,max(1,(source.width * scale).toInt()),max(1,(source.height * scale).toInt()),true)
  try {
    for (quality in listOf(85,70,50,35)) {
      val out = ByteArrayOutputStream()
      check(image.compress(Bitmap.CompressFormat.JPEG,quality,out))
      val bytes = out.toByteArray()
      if (bytes.size <= 24576) return@withContext bytes
    }
    error("Image too large")
  } finally { if (image !== source) image.recycle(); source.recycle() }
}
internal fun decodeSocialAvatar(bytes: ByteArray?): Bitmap? {
  if (bytes == null || bytes.size !in 1..24576) return null
  return runCatching {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes,0,bytes.size,options)
    if (options.outWidth !in 1..128 || options.outHeight !in 1..128) null
    else BitmapFactory.decodeByteArray(bytes,0,bytes.size)
  }.getOrNull()
}
@Composable
internal fun MeloUsPresence(uid: String) {
  val context = LocalContext.current
  LaunchedEffect(uid) {
    val prefs = context.getSharedPreferences("melous_presence", Context.MODE_PRIVATE)
    val doc = FirebaseFirestore.getInstance().collection("presence").document(uid)
    ProcessLifecycleOwner.get().lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
      while (true) {
        if (FirebaseAuth.getInstance().currentUser?.uid != uid) break
        if (prefs.getBoolean(uid,false)) {
          try { doc.set(mapOf("lastActive" to FieldValue.serverTimestamp())).await() }
          catch (e: CancellationException) { throw e }
          catch (_: Exception) { /* transient connectivity or rules failure; retry later */ }
        }
        delay(120000)
      }
    }
  }
}
