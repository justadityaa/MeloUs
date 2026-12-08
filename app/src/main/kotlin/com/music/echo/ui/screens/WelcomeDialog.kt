package echo.music.iad1tya.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import echo.music.iad1tya.R

@Composable
fun WelcomeDialog(onDismissRequest: () -> Unit) {
  val uriHandler = LocalUriHandler.current
  Dialog(
    onDismissRequest = {},
    properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
  ) {
    Card(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(28.dp),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
      Column(modifier = Modifier.fillMaxWidth().padding(20.dp)) {
        Column(
          modifier = Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(rememberScrollState()),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Image(painter = painterResource(R.drawable.melous_brand_mark), contentDescription = "MeloUs logo", modifier = Modifier.size(88.dp))
          Text("MeloUs", style = MaterialTheme.typography.headlineLarge, fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
          Text("Miles apart, melodies together.", textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium)
          HorizontalDivider()
          Text("CUSTOMIZED & MAINTAINED BY", style = MaterialTheme.typography.labelSmall,
            letterSpacing = 1.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
          Text("Rajdor Aditya", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold,
            fontSize = 29.sp, lineHeight = 34.sp, textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.primary)
          TextButton(onClick = { runCatching { uriHandler.openUri("https://www.instagram.com/_.rajdoraditya/") } }) {
            Text("@_.rajdoraditya", fontWeight = FontWeight.SemiBold)
          }
          HorizontalDivider()
          Text("Terms & Conditions", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
          Text(
            "Use MeloUs responsibly and respect the rights of artists and music providers. Only access content you are authorized to use.\n\n" +
              "Room codes grant access to listening sessions subject to host approval. Share them only with people you trust. Room names, playback state and chat messages are transmitted through our relay; do not share passwords or sensitive information in chat.\n\n" +
              "This beta uses an in-memory relay. Room sessions may end when the service restarts or becomes unavailable. MeloUs is provided as-is, subject to the applicable open-source licenses and third-party service terms.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface,
          )
          Text("Based on Echo Music and its contributors. Original copyright notices and GNU GPL v3 license are retained.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center)
          TextButton(onClick = { runCatching { uriHandler.openUri("https://github.com/justadityaa/MeloUs") } }) {
            Text("Source code & license")
          }
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = onDismissRequest, modifier = Modifier.fillMaxWidth()) {
          Text("I agree & continue", fontWeight = FontWeight.Bold)
        }
        Text("By continuing, you accept these terms.", modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
          textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
  }
}
