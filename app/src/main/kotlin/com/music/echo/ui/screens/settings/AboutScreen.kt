@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package echo.music.iad1tya.ui.screens.settings

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import echo.music.iad1tya.BuildConfig
import echo.music.iad1tya.LocalPlayerAwareWindowInsets
import echo.music.iad1tya.R
import echo.music.iad1tya.ui.component.IconButton
import echo.music.iad1tya.ui.component.Material3SettingsGroup
import echo.music.iad1tya.ui.component.Material3SettingsItem
import echo.music.iad1tya.ui.utils.backToMain
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AboutScreen(
  navController: NavController,
  scrollBehavior: TopAppBarScrollBehavior,
  onBack: (() -> Unit)? = null,
  highlightKey: String? = null,
) {
  val uriHandler = LocalUriHandler.current

  data class Contributor(val login: String, val avatarUrl: String, val htmlUrl: String)
  var contributors by remember { mutableStateOf<List<Contributor>>(emptyList()) }

  LaunchedEffect(Unit) {
    withContext(Dispatchers.IO) {
      try {
        val url = java.net.URL("https://api.github.com/repos/EchoMusicApp/Echo-Music/contributors")
        val json = url.openStream().bufferedReader().use { it.readText() }
        val array = JSONArray(json)
        val list = mutableListOf<Contributor>()
        for (i in 0 until array.length()) {
          val obj = array.getJSONObject(i)
          list.add(
            Contributor(
              obj.getString("login"),
              obj.getString("avatar_url"),
              obj.getString("html_url"),
            ),
          )
        }
        contributors = list
      } catch (e: Exception) {
        e.printStackTrace()
      }
    }
  }
  val context = LocalContext.current

  Scaffold(
    modifier = Modifier.fillMaxSize(),
    containerColor = MaterialTheme.colorScheme.surface,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = stringResource(R.string.about),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
        navigationIcon = {
          IconButton(
            onClick = { onBack?.invoke() ?: navController.navigateUp() },
            onLongClick = navController::backToMain,
          ) {
            Icon(painterResource(R.drawable.arrow_back), contentDescription = null)
          }
        },
        windowInsets = TopAppBarDefaults.windowInsets,
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.surface,
            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
          ),
        scrollBehavior = scrollBehavior,
      )
    },
  ) { innerPadding ->
    LazyColumn(
      modifier =
        Modifier.fillMaxSize()
          .windowInsetsPadding(
            LocalPlayerAwareWindowInsets.current.only(
              WindowInsetsSides.Horizontal,
            ),
          ),
      contentPadding =
        PaddingValues(
          start = 16.dp,
          top = innerPadding.calculateTopPadding() + 8.dp,
          end = 16.dp,
          bottom =
            androidx.compose.foundation.layout.WindowInsets.systemBars
              .asPaddingValues()
              .calculateBottomPadding() + 32.dp,
        ),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item { AboutAppCard() }

      if (contributors.isNotEmpty()) {
        item {
          Column(modifier = Modifier.fillMaxWidth()) {
            echo.music.iad1tya.ui.component.PreferenceGroupTitle(title = "Contributors")
            Row(
              modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              contributors.forEach { contributor ->
                coil3.compose.AsyncImage(
                  model = contributor.avatarUrl,
                  contentDescription = contributor.login,
                  modifier =
                    Modifier.size(48.dp).clip(CircleShape).clickable {
                      uriHandler.openUri(contributor.htmlUrl)
                    },
                  contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                )
              }
            }
          }
        }
      }

      item {
        Material3SettingsGroup(
          title = "MeloUs • Open source",
          items = listOf(
            Material3SettingsItem(
              icon = painterResource(R.drawable.github),
              title = { Text("MeloUs source code") },
              description = { Text("Independent music listening and synchronization") },
              onClick = { uriHandler.openUri("https://github.com/justadityaa/MeloUs") },
            ),
            Material3SettingsItem(
              icon = painterResource(R.drawable.github),
              title = { Text("Original project: Echo Music") },
              description = { Text("Original developers, contributors and copyright notices") },
              onClick = { uriHandler.openUri("https://github.com/EchoMusicApp/Echo-Music") },
            ),
            Material3SettingsItem(
              icon = painterResource(R.drawable.website),
              title = { Text("GNU General Public License v3.0") },
              description = { Text("Open-source license and corresponding source") },
              onClick = { uriHandler.openUri("https://github.com/justadityaa/MeloUs/blob/main/LICENSE") },
            ),
          ),
        )
      }

    }
  }
}

@Composable
private fun AboutAppCard() {
  Column(
    modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 20.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Image(
      painter = painterResource(R.drawable.melous_brand_mark),
      contentDescription = "MeloUs logo",
      modifier = Modifier.size(128.dp),
    )
    Text(
      text = "MeloUs",
      style = MaterialTheme.typography.headlineLarge,
      fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.onSurface,
    )
    Text("Miles apart, melodies together.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text("Version " + BuildConfig.VERSION_NAME, color = MaterialTheme.colorScheme.primary)
  }
}
