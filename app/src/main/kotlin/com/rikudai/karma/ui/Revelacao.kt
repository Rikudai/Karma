package com.rikudai.karma.ui

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/** Tarefa oculta que fechou: concluída (com quanto a pessoa ganhou) ou perdida (o prejuízo foi só o piso). */
data class Revelacao(val tarefa: String, val titulo: String, val pontos: Int, val perdida: Boolean, val ganho: Int?)

/** Valor escondido: borrado no Android 12 ou mais novo, véu com "??" nos antigos. A faixa fica à vista. */
@Composable
fun ValorOculto(tamanho: TextUnit = 22.sp, cor: Color = MaterialTheme.colorScheme.onSurface, modifier: Modifier = Modifier) {
  val pulso by rememberInfiniteTransition(label = "oculto").animateFloat(0.55f, 1f,
    infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Reverse), label = "pulso")
  val texto = if (Build.VERSION.SDK_INT >= 31) "88" else "??"
  Box(modifier.clip(RoundedCornerShape(8.dp)).background(cor.copy(alpha = 0.12f)).padding(horizontal = 6.dp)
    .clearAndSetSemantics { contentDescription = "Valor oculto" }, contentAlignment = Alignment.Center) {
    Text(texto, Modifier.alpha(pulso).then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(6.dp) else Modifier),
      fontSize = tamanho, fontWeight = FontWeight.Bold, color = cor)
  }
}

/** O número sai do borrão contando do zero, e cresce um pouco no fim. */
@Composable
fun NumeroRevelado(alvo: Int, tamanho: TextUnit = 56.sp, cor: Color = MaterialTheme.colorScheme.primary, borrao: Dp = 16.dp) {
  val conta = remember(alvo) { Animatable(0f) }
  val nitidez = remember(alvo) { Animatable(0f) }
  val pulo = remember(alvo) { Animatable(0.6f) }
  LaunchedEffect(alvo) {
    launch { nitidez.animateTo(1f, tween(1100, easing = FastOutSlowInEasing)) }
    launch { pulo.animateTo(1.15f, tween(900, easing = FastOutSlowInEasing)); pulo.animateTo(1f, tween(250)) }
    conta.animateTo(alvo.toFloat(), tween(1100, easing = FastOutSlowInEasing))
  }
  val atual = conta.value.toInt()
  Text("$atual", Modifier.scale(pulo.value).alpha(0.3f + 0.7f * nitidez.value)
    .then(if (Build.VERSION.SDK_INT >= 31) Modifier.blur(borrao * (1 - nitidez.value)) else Modifier)
    .semantics { liveRegion = LiveRegionMode.Polite; contentDescription = pontos(alvo) },
    fontSize = tamanho, fontWeight = FontWeight.Bold, color = cor, textAlign = TextAlign.Center)
}

@Composable
fun PainelDeRevelacao(r: Revelacao, fechar: () -> Unit) {
  val k = LocalKarma.current
  AlertDialog(
    onDismissRequest = fechar,
    title = { Text(if (r.perdida) "O valor escondido era…" else "Valor revelado!") },
    text = {
      Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(r.titulo, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          NumeroRevelado(r.pontos, cor = if (r.perdida) k.negativo else k.positivo)
          Text(if (r.pontos == 1) "ponto" else "pontos", Modifier.padding(bottom = 12.dp), style = MaterialTheme.typography.titleMedium)
        }
        Text(when {
          r.perdida -> "A tarefa ficou para trás, mas o prejuízo foi só o piso da faixa."
          r.ganho != null -> "Você ganhou ${pontos(r.ganho)}."
          else -> "Concluída."
        }, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
      }
    },
    confirmButton = { Button(fechar) { Text("Legal") } },
  )
}
