package com.rikudai.karma.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rikudai.karma.dados.Grupo
import com.rikudai.karma.dados.Painel
import com.rikudai.karma.dados.Perfil
import com.rikudai.karma.dados.Tarefa
import com.rikudai.karma.dados.Temporada
import com.rikudai.karma.dominio.comSinal
import java.time.Duration
import java.time.Instant
import kotlin.math.ceil

private val OURO = Color(0xFFF2C14E)
private val OURO_ESCURO = Color(0xFF9A6B00)

/** "termina em 12 dias", "último dia". Conta em dias inteiros até a virada do mês. */
fun faltaParaReset(fim: Instant, agora: Instant): String {
  val horas = Duration.between(agora, fim).toMinutes() / 60.0
  return when {
    horas <= 0 -> "terminou"
    horas <= 24 -> "último dia"
    else -> ceil(horas / 24).toInt().let { if (it == 1) "termina em 1 dia" else "termina em $it dias" }
  }
}

/** Placar do grupo na temporada: coroa para quem mais ganhou, chifres para quem perdeu mais do que ganhou. */
@Composable
fun PlacarTemporada(p: Painel, g: Grupo, abertas: List<Tarefa>, agora: Instant) {
  val temporada = p.temporadas[g.id]
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    if (temporada != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(temporada.nome, style = MaterialTheme.typography.titleSmall)
      Text(faltaParaReset(temporada.fim, agora), style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val membros = p.membrosDe(g.id)
    // Casa pequena: uma linha por pessoa. Grupo grande: fichas que rolam de lado.
    if (membros.size <= 3) membros.forEach { m -> Placa(m, p, temporada, Modifier.fillMaxWidth(), true) }
    else Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      membros.forEach { m -> Placa(m, p, temporada, Modifier.widthIn(max = 320.dp), false) }
    }
    val visiveis = abertas.filter { !it.oculta }
    if (abertas.isNotEmpty()) Text(
      (if (abertas.size == 1) "1 tarefa aberta" else "${abertas.size} tarefas abertas") + ", ${pontos(visiveis.sumOf { p.valor(it, agora) })} em jogo" +
        if (visiveis.size < abertas.size) " e mais um valor escondido" else "",
      style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

/** Foto com coroa ou chifres, nome, título e o saldo da temporada. O nível de karma continua no rosto. */
@Composable
private fun Placa(m: Perfil, p: Painel, t: Temporada?, modifier: Modifier, larga: Boolean) {
  val k = LocalKarma.current
  val s = p.saldo(m.id)
  val linha = t?.linha(m.id)
  val rei = t?.coroa == m.id
  val chifres = t?.chifres(m.id) == true
  val cor = when {
    rei -> OURO_ESCURO
    chifres -> k.negativo
    else -> k.de(s.categoria)
  }
  val titulo = p.titulos.firstOrNull { it.slug == m.titulo }
  val enfeite = listOfNotNull("coroa da temporada".takeIf { rei }, "chifres da temporada".takeIf { chifres }).joinToString(", ")
  Row(modifier.clip(RoundedCornerShape(24.dp)).background(MaterialTheme.colorScheme.surfaceContainer)
    .padding(start = 4.dp, top = 10.dp, bottom = 4.dp, end = 12.dp)
    .semantics(mergeDescendants = true) { if (enfeite.isNotEmpty()) contentDescription = "${m.name}, $enfeite" },
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Box(contentAlignment = Alignment.TopCenter) {
      Retrato(m, 36.dp, Modifier.border(2.dp, cor, CircleShape))
      if (rei) Coroa(22.dp, Modifier.offset(y = (-12).dp))
      if (chifres) Chifres(40.dp, k.negativo, Modifier.offset(y = (-9).dp))
    }
    Row(Modifier.weight(1f, fill = larga), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      Text(m.name.trim().substringBefore(' '), Modifier.widthIn(max = 120.dp), style = MaterialTheme.typography.labelLarge,
        maxLines = 1, overflow = TextOverflow.Ellipsis)
      if (titulo != null) Medalha(titulo, true, 22.dp)
      Text(p.nomeTitulo(m) ?: s.categoria.nome, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodySmall,
        color = titulo?.let { k.de(it) } ?: MaterialTheme.colorScheme.onSurfaceVariant)
    }
    IconeCategoria(s.categoria, 26.dp)
    Column(horizontalAlignment = Alignment.End) {
      Text(comSinal(linha?.saldo ?: 0.0), style = MaterialTheme.typography.labelLarge, maxLines = 1,
        color = when { (linha?.saldo ?: 0.0) > 0 -> k.positivo; (linha?.saldo ?: 0.0) < 0 -> k.negativo; else -> MaterialTheme.colorScheme.onSurfaceVariant })
      if (linha != null && (linha.positive > 0 || linha.negative > 0)) Text("+${linha.positive.toInt()} −${linha.negative.toInt()}",
        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
  }
}

/** Coroa de três pontas, dourada. */
@Composable
fun Coroa(largura: Dp, modifier: Modifier = Modifier) = Canvas(modifier.size(largura, largura * 0.7f)) {
  val w = size.width
  val h = size.height
  val coroa = Path().apply {
    moveTo(0.08f * w, 0.95f * h)
    lineTo(0f, 0.25f * h)
    lineTo(0.3f * w, 0.55f * h)
    lineTo(0.5f * w, 0.05f * h)
    lineTo(0.7f * w, 0.55f * h)
    lineTo(w, 0.25f * h)
    lineTo(0.92f * w, 0.95f * h)
    close()
  }
  drawPath(coroa, OURO)
  drawPath(coroa, OURO_ESCURO, style = Stroke(width = w * 0.06f))
  listOf(Offset(0f, 0.22f * h), Offset(0.5f * w, 0.05f * h), Offset(w, 0.22f * h)).forEach {
    drawCircle(OURO_ESCURO, w * 0.07f, it)
  }
}

/** Dois chifres curvos, um de cada lado da cabeça. */
@Composable
fun Chifres(largura: Dp, cor: Color, modifier: Modifier = Modifier) = Canvas(modifier.size(largura, largura * 0.4f)) {
  val w = size.width
  val h = size.height
  fun chifre(espelho: Boolean) = Path().apply {
    fun x(v: Float) = if (espelho) w - v * w else v * w
    moveTo(x(0.12f), h)
    quadraticTo(x(0.02f), 0.35f * h, x(0.1f), 0f)
    quadraticTo(x(0.2f), 0.45f * h, x(0.32f), h)
    close()
  }
  drawPath(chifre(false), cor)
  drawPath(chifre(true), cor)
}
