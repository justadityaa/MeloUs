package echo.music.iad1tya.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun MeloUsLoveLetter() {
  var opened by rememberSaveable { mutableStateOf(false) }
  val progress by animateFloatAsState(
    targetValue = if (opened) 1f else 0f,
    animationSpec = tween(durationMillis = 650),
    label = "envelope opening",
  )
  val crimson = Color(0xFFA80720)
  val silver = Color(0xFFE5E5E5)
  val shape = RoundedCornerShape(24.dp)

  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)
      .clip(shape)
      .background(Brush.verticalGradient(listOf(Color(0xFF1C1115), Color(0xFF080808))))
      .border(1.dp, Color(0xFF58333A), shape)
      .clickable(role = Role.Button, onClickLabel = if (opened) "Close love letter" else "Open love letter") {
        opened = !opened
      }
      .padding(horizontal = 18.dp, vertical = 14.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(5.dp),
  ) {
    Text("A LITTLE SOMETHING FOR YOU", color = silver.copy(alpha = 0.75f),
      fontSize = 10.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Medium)
    Canvas(modifier = Modifier.fillMaxWidth().height(148.dp)) {
      val w = size.width * 0.62f
      val left = (size.width - w) / 2
      val right = left + w
      val mid = size.width / 2
      val top = size.height * 0.36f
      val bottom = size.height * 0.91f
      val crease = top + (bottom - top) * 0.56f
      val flap = Path().apply {
        moveTo(left, top)
        lineTo(mid, crease - (crease - size.height * 0.04f) * progress)
        lineTo(right, top)
        close()
      }
      drawRoundRect(Color(0xFF742130), Offset(left, top), Size(w, bottom - top), CornerRadius(9.dp.toPx()))
      if (progress > 0.5f) {
        drawPath(flap, Color(0xFFB76A72))
      }
      val paperTop = top + 10.dp.toPx() - size.height * 0.30f * progress
      drawRoundRect(Color(0xFFFFF5E8), Offset(left + w * 0.1f, paperTop),
        Size(w * 0.8f, (bottom - paperTop).coerceAtLeast(1f)), CornerRadius(5.dp.toPx()))
      repeat(3) { i ->
        val y = paperTop + 12.dp.toPx() + i * 7.dp.toPx()
        drawLine(Color(0xFFB99B91), Offset(left + w * 0.24f, y),
          Offset(right - w * 0.24f, y), strokeWidth = 1.dp.toPx())
      }
      val pocket = Path().apply {
        moveTo(left, top)
        lineTo(mid, crease)
        lineTo(right, top)
        lineTo(right, bottom)
        lineTo(left, bottom)
        close()
      }
      drawPath(pocket, Color(0xFF922437))
      val fold = Path().apply {
        moveTo(left, bottom)
        lineTo(mid, top + (bottom - top) * 0.35f)
        lineTo(right, bottom)
        close()
      }
      drawPath(fold, Color(0xFFB0394D))
      if (progress <= 0.5f) {
        drawPath(flap, Color(0xFFC05B68))
      }
      val r = 12.dp.toPx()
      val sealY = crease + 2.dp.toPx()
      val sealAlpha = (1f - progress * 2f).coerceIn(0f, 1f)
      drawCircle(Color(0xFF6B0719).copy(alpha = sealAlpha), r, Offset(mid, sealY))
      val heart = Path().apply {
        moveTo(mid, sealY + r * 0.5f)
        cubicTo(mid - r * 1.1f, sealY - r * 0.1f, mid - r * 0.52f, sealY - r * 0.85f, mid, sealY - r * 0.22f)
        cubicTo(mid + r * 0.52f, sealY - r * 0.85f, mid + r * 1.1f, sealY - r * 0.1f, mid, sealY + r * 0.5f)
        close()
      }
      drawPath(heart, silver.copy(alpha = sealAlpha))
    }
    Text("For my favourite person", color = silver, fontFamily = FontFamily.Serif,
      fontStyle = FontStyle.Italic, fontSize = 21.sp, textAlign = TextAlign.Center)
    Text(if (opened) "Tap to seal the letter again" else "Tap to open your letter",
      color = Color(0xFFE8A7B1), fontSize = 12.sp, textAlign = TextAlign.Center)

    AnimatedVisibility(
      visible = opened,
      enter = expandVertically(animationSpec = tween(550, delayMillis = 240)) +
        fadeIn(animationSpec = tween(450, delayMillis = 240)),
      exit = shrinkVertically(animationSpec = tween(250)) + fadeOut(animationSpec = tween(200)),
    ) {
      Box(modifier = Modifier.fillMaxWidth().padding(top = 10.dp)
        .clip(RoundedCornerShape(14.dp)).background(Color(0xFFFFF5E8))
        .border(1.dp, Color(0xFFD9B8A6), RoundedCornerShape(14.dp)).padding(20.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Text("My love,", color = crimson, fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic, fontSize = 24.sp)
          Text(
            "No matter how many miles are between us, every song feels a little closer when I listen with you. I wish I could hold your hand through every melody, but until then, let these songs be our little home.\n\nYou are my favourite notification, my sweetest thought, and the song I never want to skip.",
            color = Color(0xFF432B30), fontFamily = FontFamily.Serif,
            fontSize = 16.sp, lineHeight = 24.sp, textAlign = TextAlign.Center,
          )
          Text("Always, yours.  ♥", color = crimson, fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic, fontSize = 18.sp)
        }
      }
    }
  }
}
