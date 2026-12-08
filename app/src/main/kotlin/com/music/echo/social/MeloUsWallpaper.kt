package echo.music.iad1tya.social

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.AtomicFile
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest
import kotlin.math.max

private val wallpaperPresets = listOf(
  "none" to "Default theme",
  "rose" to "Midnight rose",
  "ocean" to "Deep ocean",
  "violet" to "Purple dusk",
  "forest" to "Dark forest"
)

internal class MeloUsWallpaperState(private val context: Context, uid: String, peer: String) {
  private val key = MessageDigest.getInstance("SHA-256").digest((uid + ":" + peer).toByteArray(Charsets.UTF_8))
    .joinToString("") { "%02x".format(it.toInt() and 255) }
  private val prefs = context.getSharedPreferences("melous_local_wallpapers", Context.MODE_PRIVATE)
  // noBackupFilesDir keeps personal pictures out of cloud backup.
  private val file = AtomicFile(File(File(context.noBackupFilesDir, "chat_wallpapers"), key + ".jpg"))
  var choice by mutableStateOf(prefs.getString(key, "none") ?: "none")
    private set
  var bitmap by mutableStateOf<Bitmap?>(null)
    private set
  var shade by mutableFloatStateOf(prefs.getFloat(key + "_shade", 0.45f).coerceIn(0.25f, 0.8f))
    private set
  var showPicker by mutableStateOf(false)
  var busy by mutableStateOf(false)
    private set
  var error by mutableStateOf<String?>(null)
    private set

  suspend fun load() {
    val decoded = withContext(Dispatchers.IO) {
      runCatching { file.openRead().use { BitmapFactory.decodeStream(it) } }.getOrNull()
    }
    bitmap = decoded
    if (choice == "custom" && decoded == null) select("none")
  }

  fun select(value: String) {
    if (busy || (value != "custom" && wallpaperPresets.none { it.first == value })) return
    if (value == "custom" && bitmap == null) return
    choice = value
    prefs.edit().putString(key, value).apply()
    error = null
  }

  fun changeShade(value: Float) {
    shade = value.coerceIn(0.25f, 0.8f)
    prefs.edit().putFloat(key + "_shade", shade).apply()
  }

  suspend fun importPhoto(uri: Uri) {
    if (busy) return
    busy = true
    error = null
    try {
      val decoded = withContext(Dispatchers.IO) {
        val image = if (Build.VERSION.SDK_INT >= 28) {
          ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val scale = minOf(1.0, 1600.0 / max(info.size.width, info.size.height))
            decoder.setTargetSize(max(1, (info.size.width * scale).toInt()), max(1, (info.size.height * scale).toInt()))
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
          }
        } else {
          val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
          context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
          require(bounds.outWidth > 0 && bounds.outHeight > 0)
          var sample = 1
          while (max(bounds.outWidth, bounds.outHeight) / sample > 1600) sample *= 2
          context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
          } ?: error("Invalid image")
        }
        file.baseFile.parentFile?.mkdirs()
        val out = file.startWrite()
        try {
          check(image.compress(Bitmap.CompressFormat.JPEG, 85, out))
          file.finishWrite(out)
        } catch (e: Exception) {
          file.failWrite(out)
          throw e
        }
        image
      }
      bitmap = decoded
      choice = "custom"
      prefs.edit().putString(key, choice).apply()
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { error = "Could not open this image. Try another photo." }
    finally { busy = false }
  }

  suspend fun remove() {
    if (busy) return
    busy = true
    try {
      withContext(Dispatchers.IO) { file.delete() }
      bitmap = null
      choice = "none"
      prefs.edit().putString(key, choice).apply()
    } finally { busy = false }
  }
}

@Composable
internal fun MeloUsWallpaperBackground(state: MeloUsWallpaperState, modifier: Modifier = Modifier) {
  val photo = state.bitmap
  val colors = when (state.choice) {
    "rose" -> listOf(Color(0xFF15070D), Color(0xFF702039), Color(0xFF12080D))
    "ocean" -> listOf(Color(0xFF061525), Color(0xFF214D63), Color(0xFF080E1F))
    "violet" -> listOf(Color(0xFF180F30), Color(0xFF69417C), Color(0xFF100918))
    "forest" -> listOf(Color(0xFF091A16), Color(0xFF315A45), Color(0xFF07100C))
    else -> null
  }
  Box(modifier) {
    if (state.choice == "custom" && photo != null) {
      Image(photo.asImageBitmap(), contentDescription = null, modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop)
      Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = state.shade)))
    } else if (colors != null) {
      Box(Modifier.matchParentSize().background(Brush.verticalGradient(colors)))
    }
  }
}

@Composable
internal fun MeloUsWallpaperPicker(state: MeloUsWallpaperState) {
  val scope = rememberCoroutineScope()
  val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
    if (uri != null) scope.launch { state.importPhoto(uri) }
  }
  if (state.showPicker) AlertDialog(
    onDismissRequest = { if (!state.busy) state.showPicker = false },
    title = { Text("Chat wallpaper") },
    text = {
      Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text("Only visible on this device. Each chat can have a different wallpaper.", style = MaterialTheme.typography.bodySmall)
        Box(Modifier.fillMaxWidth().height(96.dp).clip(RoundedCornerShape(12.dp))
          .background(MaterialTheme.colorScheme.surfaceVariant)) {
          MeloUsWallpaperBackground(state, Modifier.matchParentSize())
          Surface(Modifier.padding(12.dp), shape = RoundedCornerShape(16.dp), color = Color(0xFF711B2F)) {
            Text("MeloUs ♥", Modifier.padding(horizontal = 12.dp, vertical = 8.dp), color = Color.White)
          }
        }
        wallpaperPresets.forEach { (id, label) ->
          Row {
            RadioButton(selected = state.choice == id, enabled = !state.busy, onClick = { state.select(id) })
            TextButton(enabled = !state.busy, onClick = { state.select(id) }) { Text(label) }
          }
        }
        OutlinedButton(enabled = !state.busy, onClick = { picker.launch("image/*") }) {
          Text("Choose photo from phone")
        }
        if (state.bitmap != null) {
          TextButton(enabled = !state.busy, onClick = { state.select("custom") }) { Text("Use saved photo") }
          if (state.choice == "custom") {
            Text("Background darkness", style = MaterialTheme.typography.labelMedium)
            Slider(value = state.shade, onValueChange = state::changeShade, valueRange = 0.25f..0.8f)
          }
          TextButton(enabled = !state.busy, onClick = { scope.launch { state.remove() } }) { Text("Remove saved photo") }
        }
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
      }
    },
    confirmButton = { TextButton(enabled = !state.busy, onClick = { state.showPicker = false }) { Text("Done") } }
  )
}
