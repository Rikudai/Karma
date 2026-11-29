package com.rikudai.karma.ui

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rikudai.karma.dados.Perfil
import com.rikudai.karma.dados.Saldo
import com.rikudai.karma.dominio.Categoria
import com.rikudai.karma.dominio.Regras
import com.rikudai.karma.dominio.comSinal
import java.time.Instant
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Relógio da tela: redesenha a queda dos pontos a cada 15 s. */
@Composable
fun rememberAgora(): Instant {
  val agora by produceState(Instant.now()) {
    while (true) {
      delay(15_000)
      value = Instant.now()
    }
  }
  return agora
}

/** Cada categoria tem forma própria, para não depender só da cor. */
@Composable
fun IconeCategoria(c: Categoria, tamanho: Dp = 18.dp) {
  val cor = LocalKarma.current.de(c)
  Canvas(Modifier.size(tamanho).semantics { contentDescription = c.nome }) {
    val u = size.width / 24f
    fun linha(vararg p: Pair<Float, Float>, fechar: Boolean = false) = drawPath(
      Path().apply {
        p.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x * u, y * u) else lineTo(x * u, y * u) }
        if (fechar) close()
      }, cor, style = Stroke(2.4f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
    when (c) {
      Categoria.PROFISSIONAL -> linha(12f to 3f, 14.7f to 8.6f, 20.8f to 9.4f, 16.3f to 13.6f, 17.4f to 19.7f, 12f to 16.8f,
        6.6f to 19.7f, 7.7f to 13.6f, 3.2f to 9.4f, 9.3f to 8.6f, fechar = true)
      Categoria.GENTE_BOA -> { linha(5f to 13f, 12f to 6f, 19f to 13f); linha(5f to 19f, 12f to 12f, 19f to 19f) }
      Categoria.INDIFERENTE -> linha(5f to 12f, 19f to 12f)
      Categoria.AMADOR -> linha(5f to 9f, 12f to 16f, 19f to 9f)
      Categoria.PREGUICOSO -> { linha(5f to 5f, 12f to 12f, 19f to 5f); linha(5f to 11f, 12f to 18f, 19f to 11f) }
      Categoria.DESLEIXADO -> { linha(6f to 6f, 18f to 18f); linha(18f to 6f, 6f to 18f) }
    }
  }
}

/** Fotos das pessoas, por id. Quem não tem foto aparece com a inicial. */
val LocalFotos = staticCompositionLocalOf<Map<String, ImageBitmap>> { emptyMap() }

@Composable
fun Retrato(p: Perfil?, tamanho: Dp = 40.dp, modifier: Modifier = Modifier) {
  val foto = LocalFotos.current[p?.id]
  Box(modifier.size(tamanho).clip(CircleShape).background(MaterialTheme.colorScheme.primary).clearAndSetSemantics {},
    contentAlignment = Alignment.Center) {
    if (foto != null) Image(foto, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    else Text(p?.name?.trim()?.firstOrNull()?.uppercase() ?: "?", color = MaterialTheme.colorScheme.onPrimary,
      // Acompanha o círculo, não a fonte do sistema: é um desenho, não um texto para ler.
      fontSize = with(LocalDensity.current) { (tamanho * 0.45f).toSp() }, lineHeight = with(LocalDensity.current) { (tamanho * 0.55f).toSp() },
      style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
  }
}

@Composable
fun Pessoa(p: Perfil?, saldo: Saldo, titulo: String?, modifier: Modifier = Modifier, fim: @Composable () -> Unit = {}) {
  Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Retrato(p)
    Column(Modifier.weight(1f)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(p?.name ?: "Alguém", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
        IconeCategoria(saldo.categoria)
      }
      Text(titulo ?: saldo.categoria.nome, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Text(comSinal(saldo.total), style = MaterialTheme.typography.titleMedium, color = LocalKarma.current.de(saldo.categoria))
    fim()
  }
}

/** Os dois saldos em uma balança: negativo à esquerda, positivo à direita. */
@Composable
fun Balanca(s: Saldo, modifier: Modifier = Modifier) {
  val k = LocalKarma.current
  val trilho = MaterialTheme.colorScheme.outlineVariant
  val meio = MaterialTheme.colorScheme.onSurface
  Column(modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text("−${s.negative.roundToInt()} negativo", color = k.negativo, style = MaterialTheme.typography.labelLarge)
      Text("+${s.positive.roundToInt()} positivo", color = k.positivo, style = MaterialTheme.typography.labelLarge)
    }
    Spacer(Modifier.height(6.dp))
    Canvas(Modifier.fillMaxWidth().height(14.dp).clearAndSetSemantics {}) {
      val h = 8.dp.toPx()
      val y = (size.height - h) / 2
      val c = size.width / 2
      val r = CornerRadius(h / 2)
      drawRoundRect(trilho, Offset(0f, y), Size(size.width, h), r)
      val n = (s.negative / Regras.MAXIMO).toFloat() * c
      val p = (s.positive / Regras.MAXIMO).toFloat() * c
      if (n > 0) drawRoundRect(k.negativo, Offset(c - n, y), Size(n, h), r)
      if (p > 0) drawRoundRect(k.positivo, Offset(c, y), Size(p, h), r)
      drawRect(meio, Offset(c - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height))
    }
  }
}

@Composable
fun Secao(texto: String, modifier: Modifier = Modifier) = Text(texto, modifier.padding(top = 8.dp).semantics { heading() },
  style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun Vazio(titulo: String, texto: String, acao: String? = null, aoTocar: () -> Unit = {}) {
  Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(titulo, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    Spacer(Modifier.height(6.dp))
    Text(texto, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    if (acao != null) {
      Spacer(Modifier.height(16.dp))
      Button(aoTocar) { Text(acao) }
    }
  }
}

@Composable
fun Carregando() = Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
  CircularProgressIndicator(Modifier.semantics { contentDescription = "Carregando" })
}

@Composable
fun FaixaSemInternet() = Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.outlineVariant)
  .padding(horizontal = 16.dp, vertical = 8.dp)) {
  Text("Sem internet. Mostrando a última leitura.", style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun Confirmar(titulo: String, texto: String, sim: String, aoFechar: () -> Unit, aoConfirmar: () -> Unit) = AlertDialog(
  onDismissRequest = aoFechar,
  title = { Text(titulo) },
  text = { Text(texto) },
  confirmButton = { TextButton({ aoFechar(); aoConfirmar() }) { Text(sim) } },
  dismissButton = { TextButton(aoFechar) { Text("Voltar") } },
)

@Composable
fun PedirTexto(titulo: String, rotulo: String, sim: String, aoFechar: () -> Unit, email: Boolean = false,
  ocupado: Boolean = false, aoConfirmar: (String) -> Unit) {
  var texto by rememberSaveable { mutableStateOf("") }
  AlertDialog(
    onDismissRequest = aoFechar,
    title = { Text(titulo) },
    text = {
      OutlinedTextField(texto, { texto = it.take(if (email) 254 else 60) }, label = { Text(rotulo) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (email) KeyboardType.Email else KeyboardType.Text))
    },
    confirmButton = { TextButton({ aoConfirmar(texto.trim()) }, enabled = !ocupado && texto.isNotBlank()) { Text(if (ocupado) "Enviando…" else sim) } },
    dismissButton = { TextButton(aoFechar) { Text("Voltar") } },
  )
}

@Composable
fun Espaco(largura: Dp) = Spacer(Modifier.width(largura))
