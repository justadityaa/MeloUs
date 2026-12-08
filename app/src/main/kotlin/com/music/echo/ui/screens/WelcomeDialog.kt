package echo.music.iad1tya.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.ui.res.painterResource
import echo.music.iad1tya.R
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

@Composable
fun WelcomeDialog(onDismissRequest: () -> Unit) {
  Dialog(onDismissRequest = onDismissRequest) {
    Card(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(28.dp),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Image(painter = painterResource(R.drawable.melous_brand_mark), contentDescription = "MeloUs logo", modifier = Modifier.size(112.dp))
        Text(
          "MeloUs",
          style = MaterialTheme.typography.headlineLarge,
          fontFamily = FontFamily.Serif,
          fontStyle = FontStyle.Italic,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.primary,
        )
        Text(
          "Miles apart, melodies together.",
          textAlign = TextAlign.Center,
          style = MaterialTheme.typography.bodyLarge,
        )
        Text(
          "Create a private listening room and enjoy music together.",
          textAlign = TextAlign.Center,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = onDismissRequest, modifier = Modifier.fillMaxWidth()) {
          Text("Continue")
        }
      }
    }
  }
}
