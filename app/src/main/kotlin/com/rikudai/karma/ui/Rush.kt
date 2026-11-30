package com.rikudai.karma.ui

import android.content.Context
import android.graphics.Matrix
import android.graphics.SweepGradient
import android.provider.Settings
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rikudai.karma.dados.Rush
import com.rikudai.karma.dados.Tarefa
import java.time.Duration
import java.time.Instant
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlinx.coroutines.delay

/*
 * Bonus Rush na tela. Tudo é desenhado a partir de um relógio só, lido apenas na fase de desenho: anima sem recompor a lista.
 * A agitação vem de movimento, nunca de clarões: nada pisca a tela inteira (fotossensibilidade). Com as animações do
 * Android desligadas, as mesmas figuras ficam paradas.
 */

/** Coral, laranja, ouro: o trecho quente da escala de karma. */
val CORES_RUSH = listOf(Color(0xFFFF6B6B), Color(0xFFFF9F5C), Color(0xFFF2CF63))
val TINTA_RUSH = Color(0xFF1A1005)
private val MENTA = Color(0xFF4FE0C0)
private val FAISCAS = CORES_RUSH + MENTA

private const val ENTRADA = 1.9f
private const val FESTA = 2.2f
/** Instante do desenho parado, depois da entrada. */
private const val PARADO = 6f
private val RETA_FINAL = Duration.ofMinutes(10)

/** Nos testes, o relógio é conduzido à mão. */
val LocalTempoRush = staticCompositionLocalOf<State<Float>?> { null }

fun animacoesLigadas(c: Context) = Settings.Global.getFloat(c.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f

/** Segundos desde que o rush apareceu na tela. A entrada passa uma vez por rush. Fora da aba, o relógio para. */
@Composable
fun rememberTempoRush(chave: String, ativo: Boolean): State<Float> {
  LocalTempoRush.current?.let { return it }
  val contexto = LocalContext.current
  val anima = remember { animacoesLigadas(contexto) }
  var vista by rememberSaveable { mutableStateOf("") }
  val t = remember(chave) { mutableFloatStateOf(if (anima && vista != chave) 0f else PARADO) }
  LaunchedEffect(chave, ativo, anima) {
    if (!anima || !ativo) return@LaunchedEffect
    vista = chave
    val base = t.floatValue
    val zero = withInfiniteAnimationFrameNanos { it }
    while (true) withInfiniteAnimationFrameNanos { t.floatValue = base + (it - zero) / 1e9f }
  }
  return t
}

/** 1:05:09 ou 05:09. Nunca negativo. */
fun contagem(falta: Duration): String {
  val s = falta.seconds.coerceAtLeast(0)
  return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
}

private fun faltam(falta: Duration): String {
  val h = falta.toHours().coerceAtLeast(0)
  val m = falta.toMinutes().coerceAtLeast(0) % 60
  val partes = listOfNotNull(if (h == 1L) "1 hora" else if (h > 1) "$h horas" else null, if (m == 1L) "1 minuto" else if (m > 1) "$m minutos" else null)
  return when {
    partes.isEmpty() -> "Falta menos de 1 minuto."
    h == 1L && m == 0L || h == 0L && m == 1L -> "Falta ${partes.first()}."
    else -> "Faltam ${partes.joinToString(" e ")}."
  }
}

/** Sorteio fixo por índice: a mesma faísca tem sempre o mesmo caminho, sem guardar nada entre quadros. */
private fun sorte(i: Int, sal: Int): Float {
  val v = sin(i * 127.1f + sal * 311.7f) * 43758.547f
  return v - kotlin.math.floor(v)
}
private fun volta(v: Float) = v - kotlin.math.floor(v)
private fun suave(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
/** Chega passando um pouco do ponto e volta, como um carimbo. */
private fun mola(x: Float): Float {
  val u = x.coerceIn(0f, 1f) - 1
  return 1 + 2.7f * u * u * u + 1.7f * u * u
}

/** Varredura de cor que gira em volta do centro, com um só shader reaproveitado. */
private class Luz(private val size: Size, cores: List<Color>) {
  private val m = Matrix()
  private val shader = SweepGradient(size.width / 2, size.height / 2, cores.map { it.toArgb() }.toIntArray(), null)
  private val pincel = object : ShaderBrush() { override fun createShader(size: Size) = shader }
  fun em(graus: Float): Brush {
    m.setRotate(graus, size.width / 2, size.height / 2)
    shader.setLocalMatrix(m)
    return pincel
  }
}

/** Atrás da lista: riscos de velocidade na diagonal, faíscas subindo e brasa no rodapé. */
@Composable
fun FundoRush(tempo: State<Float>) {
  val claro = MaterialTheme.colorScheme.background.luminance() > 0.5f
  val forca = if (claro) 1.35f else 1f
  Canvas(Modifier.fillMaxSize()) {
    val t = tempo.value
    val entra = suave((t - 0.5f) / 0.8f)
    drawRect(Brush.verticalGradient(listOf(Color.Transparent, CORES_RUSH[1].copy(alpha = 0.20f * entra)), startY = size.height * 0.45f))
    drawRect(Brush.verticalGradient(listOf(CORES_RUSH[0].copy(alpha = 0.14f * entra), Color.Transparent), endY = size.height * 0.4f))
    val incl = 0.38f // quanto o risco anda para o lado a cada passo para cima
    repeat(46) { i ->
      val comp = (40 + 150 * sorte(i, 1)).dp.toPx()
      val curso = size.height + comp * 2
      val y = size.height + comp - curso * volta(sorte(i, 2) + t * (0.55f + 0.95f * sorte(i, 3)))
      val x = size.width * (sorte(i, 4) * 1.5f - 0.5f) + (size.height - y) * incl
      val cor = FAISCAS[i % FAISCAS.size]
      val grosso = (1 + 2.4f * sorte(i, 5)).dp.toPx()
      drawLine(cor.copy(alpha = 0.20f * forca * entra), Offset(x, y), Offset(x - comp * incl, y + comp), grosso, StrokeCap.Round)
      drawLine(cor.copy(alpha = 0.55f * forca.coerceAtMost(1.2f) * entra), Offset(x, y), Offset(x - comp * 0.25f * incl, y + comp * 0.25f), grosso, StrokeCap.Round)
    }
    repeat(40) { i ->
      val vida = volta(sorte(i, 6) + t * (0.22f + 0.35f * sorte(i, 7)))
      val x = size.width * sorte(i, 8) + sin(t * 3 + i) * 14.dp.toPx()
      val r = (1.2f + 2.6f * sorte(i, 9)).dp.toPx() * (1 - vida * 0.6f)
      faisca(Offset(x, size.height * (1.05f - vida * 1.1f)), r * 2, t * 200 + i * 40f, FAISCAS[(i * 3) % FAISCAS.size].copy(alpha = (1 - vida) * 0.8f * entra))
    }
  }
}

/** Estrelinha de quatro pontas. */
private fun DrawScope.faisca(c: Offset, r: Float, graus: Float, cor: Color) = rotate(graus, c) {
  drawLine(cor, Offset(c.x - r, c.y), Offset(c.x + r, c.y), r * 0.42f, StrokeCap.Round)
  drawLine(cor, Offset(c.x, c.y - r), Offset(c.x, c.y + r), r * 0.42f, StrokeCap.Round)
}

/** Por cima de tudo, só nas bordas: luz que corre em volta da tela. Não recebe toque. */
@Composable
fun BordaRush(tempo: State<Float>) {
  Box(Modifier.fillMaxSize().drawWithCache {
    val luz = Luz(size, listOf(CORES_RUSH[0], CORES_RUSH[2], Color.Transparent, MENTA, Color.Transparent, CORES_RUSH[1], CORES_RUSH[0]))
    // Muitas camadas fracas somadas: o brilho some aos poucos, sem degraus.
    val camadas = (1..14).map { i -> (i * 1.6f).dp.toPx() to 0.085f * (1 - i / 16f) } + (2.5f.dp.toPx() to 0.9f)
    onDrawBehind {
      val t = tempo.value
      val pincel = luz.em(t * 210)
      val entra = suave((t - 0.9f) / 0.6f)
      camadas.forEach { (w, a) -> drawRect(pincel, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), alpha = a * entra, style = Stroke(w)) }
    }
  })
}

/** Contorno vivo do cartão. Cada cartão começa em um ponto diferente da volta. */
fun Modifier.luzRush(tempo: State<Float>?, semente: Int): Modifier = if (tempo == null) this else drawWithCache {
  val luz = Luz(size, listOf(CORES_RUSH[2], CORES_RUSH[1], Color.Transparent, Color.Transparent, CORES_RUSH[0], CORES_RUSH[2]))
  val fase = abs(semente % 360).toFloat()
  val w = 2.dp.toPx()
  val canto = CornerRadius(14.dp.toPx())
  onDrawWithContent {
    drawContent()
    drawRoundRect(luz.em(fase + tempo.value * 150), Offset(w / 2, w / 2), Size(size.width - w, size.height - w), canto, style = Stroke(w))
  }
}

/** O "2×" ao lado do valor. */
@Composable
fun SeloDobro(tempo: State<Float>, modifier: Modifier = Modifier) {
  Text("2×", modifier.graphicsLayer {
    val t = tempo.value
    rotationZ = -6 + sin(t * 8) * 4
    val s = 1 + 0.07f * sin(t * 10)
    scaleX = s
    scaleY = s
  }.drawWithCache {
    val fundo = Brush.linearGradient(CORES_RUSH)
    onDrawBehind { drawRoundRect(fundo, cornerRadius = CornerRadius(size.height * 0.35f)) }
  }.padding(horizontal = 6.dp, vertical = 1.dp).clearAndSetSemantics { contentDescription = "em dobro" },
    style = MaterialTheme.typography.labelLarge, color = TINTA_RUSH)
}

/** Letra de cartaz: cresce com a fonte do sistema só até [max], para a faixa não quebrar. */
@Composable
private fun cartaz(base: TextStyle, tam: Dp, max: Dp): TextStyle = with(LocalDensity.current) {
  val px = minOf(tam.toPx() * fontScale, max.toPx())
  base.copy(fontSize = px.toSp(), lineHeight = (px * 1.15f).toSp(), fontStyle = FontStyle.Italic)
}

/** Placar do rush, no topo da lista: raios girando, riscos correndo, letras pulando e o tempo acabando. */
@Composable
fun FaixaRush(r: Rush, tempo: State<Float>) {
  val falta by produceState(Duration.between(Instant.now(), r.fim), r) {
    while (true) {
      value = Duration.between(Instant.now(), r.fim)
      delay(1_000)
    }
  }
  val total = remember(r) { Duration.between(r.inicio, r.fim).toMillis().coerceAtLeast(1) }
  val final = falta <= RETA_FINAL
  val ritmo = if (final) 1.7f else 1f
  val minutos = faltam(falta)
  Row(Modifier.fillMaxWidth().graphicsLayer {
    val t = tempo.value * ritmo
    rotationZ = sin(t * 5) * 0.5f
    val s = 1 + 0.006f * sin(t * 11)
    scaleX = s
    scaleY = s
  }.clip(RoundedCornerShape(22.dp)).drawWithCache {
    val risco = Path()
    val raio = Path()
    onDrawBehind {
      val t = tempo.value * ritmo
      val desvio = size.width * volta(t * 0.35f)
      drawRect(Brush.linearGradient(CORES_RUSH + CORES_RUSH.reversed().drop(1), Offset(-desvio, 0f), Offset(size.width - desvio, size.height * 0.6f),
        androidx.compose.ui.graphics.TileMode.Repeated))
      // Raios de sol girando atrás do 2×.
      val c = Offset(52.dp.toPx(), size.height / 2)
      val longe = max(size.width, size.height) * 1.2f
      repeat(12) { i ->
        val a = (i * 30 + t * 40) * PI.toFloat() / 180
        raio.rewind()
        raio.moveTo(c.x, c.y)
        raio.lineTo(c.x + cos(a) * longe, c.y + sin(a) * longe)
        raio.lineTo(c.x + cos(a + 0.2f) * longe, c.y + sin(a + 0.2f) * longe)
        raio.close()
        drawPath(raio, Color.White.copy(alpha = 0.16f))
      }
      // Setas inclinadas correndo para a direita.
      val passo = 34.dp.toPx()
      val largo = 11.dp.toPx()
      val h = size.height
      var x = -passo * 2 + passo * volta(t * 2.6f)
      while (x < size.width + passo) {
        risco.rewind()
        risco.moveTo(x, h)
        risco.lineTo(x + h * 0.45f, 0f)
        risco.lineTo(x + h * 0.45f + largo, 0f)
        risco.lineTo(x + largo, h)
        risco.close()
        drawPath(risco, TINTA_RUSH.copy(alpha = 0.055f))
        x += passo
      }
      // Brilho que atravessa.
      val b = size.width * (volta(t * 0.55f) * 2.2f - 0.6f)
      drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.34f), Color.Transparent), Offset(b, 0f), Offset(b + 110.dp.toPx(), h * 0.5f)))
      repeat(14) { i ->
        val vida = volta(sorte(i, 21) + t * (0.5f + 0.5f * sorte(i, 22)))
        drawCircle(Color.White.copy(alpha = (1 - vida) * 0.75f), (1 + 2 * sorte(i, 23)).dp.toPx(),
          Offset(size.width * sorte(i, 24) + vida * 30.dp.toPx(), h * (1.05f - 1.1f * vida)))
      }
      // Quanto resta.
      val barra = 6.dp.toPx()
      drawRect(TINTA_RUSH.copy(alpha = 0.22f), Offset(0f, h - barra), Size(size.width, barra))
      drawRect(TINTA_RUSH, Offset(0f, h - barra), Size(size.width * (falta.toMillis().toFloat() / total).coerceIn(0f, 1f), barra))
    }
  }.clearAndSetSemantics { contentDescription = "Bonus Rush: pontos em dobro. $minutos" }
    .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 20.dp), verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(14.dp)) {
    Box(Modifier.size(76.dp).graphicsLayer {
      val t = tempo.value * ritmo
      rotationZ = -8 + sin(t * 6) * 5
      val s = 1 + 0.06f * sin(t * 9)
      scaleX = s
      scaleY = s
    }.drawBehind { estouro(tempo.value * ritmo * 25, TINTA_RUSH) }, contentAlignment = Alignment.Center) {
      Text("2×", style = cartaz(MaterialTheme.typography.displaySmall, 32.dp, 32.dp), color = CORES_RUSH[2], maxLines = 1)
    }
    Column(Modifier.weight(1f)) {
      val estilo = cartaz(MaterialTheme.typography.headlineSmall, 25.dp, 27.dp)
      Row { "BONUS RUSH".forEachIndexed { i, ch -> Letra(ch, i, estilo, tempo, ritmo) } }
      Text(if (final) "Reta final! Tudo vale o dobro" else "Tudo vale o dobro", style = MaterialTheme.typography.labelLarge, color = TINTA_RUSH)
      Text(contagem(falta), style = cartaz(MaterialTheme.typography.headlineSmall, 24.dp, 34.dp).copy(fontFeatureSettings = "tnum"), color = TINTA_RUSH, maxLines = 1)
    }
  }
}

@Composable
private fun Letra(ch: Char, i: Int, estilo: TextStyle, tempo: State<Float>, ritmo: Float) = Text("$ch", Modifier.graphicsLayer {
  val o = sin(tempo.value * ritmo * 9 - i * 0.7f)
  translationY = -max(0f, o) * 5.dp.toPx()
  rotationZ = o * 3
}, style = estilo, color = TINTA_RUSH, maxLines = 1, softWrap = false)

/** Selo de pontas, como etiqueta de oferta. */
private fun DrawScope.estouro(graus: Float, cor: Color) {
  val r = size.minDimension / 2
  val c = Offset(size.width / 2, size.height / 2)
  val p = Path()
  repeat(28) { i ->
    val a = (graus + i * 360f / 28) * PI.toFloat() / 180
    val k = if (i % 2 == 0) r else r * 0.84f
    val o = Offset(c.x + cos(a) * k, c.y + sin(a) * k)
    if (i == 0) p.moveTo(o.x, o.y) else p.lineTo(o.x, o.y)
  }
  p.close()
  drawPath(p, cor)
}

/** Abertura de menos de 2 s, uma vez por rush: linhas de velocidade, carimbo e onda. Não bloqueia o toque. */
@Composable
fun EntradaRush(tempo: State<Float>) {
  val passando by remember(tempo) { derivedStateOf { tempo.value < ENTRADA } }
  if (!passando) return
  val toque = LocalHapticFeedback.current
  LaunchedEffect(Unit) { toque.performHapticFeedback(HapticFeedbackType.LongPress) }
  fun sai(t: Float) = suave((t - 1.45f) / (ENTRADA - 1.45f))
  Box(Modifier.fillMaxSize().clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
    Canvas(Modifier.fillMaxSize()) {
      val t = tempo.value
      val fica = suave(t / 0.25f) * (1 - sai(t))
      drawRect(Color(0xFF101415), alpha = 0.86f * fica)
      val longe = size.maxDimension
      val p = Path()
      repeat(64) { i ->
        val a = (i + sorte(i, 31) * 0.8f) * 2 * PI.toFloat() / 64
        val v = volta(sorte(i, 32) + t * (1.3f + sorte(i, 33)))
        val de = longe * (0.16f + 0.75f * v * v)
        val ate = de + longe * (0.10f + 0.25f * v)
        val g = 0.006f + 0.012f * sorte(i, 34)
        p.rewind()
        p.moveTo(center.x + cos(a) * de, center.y + sin(a) * de)
        p.lineTo(center.x + cos(a - g) * ate, center.y + sin(a - g) * ate)
        p.lineTo(center.x + cos(a + g) * ate, center.y + sin(a + g) * ate)
        p.close()
        drawPath(p, FAISCAS[i % FAISCAS.size], alpha = fica * 0.85f)
      }
      repeat(2) { i ->
        val o = ((t - 0.35f - i * 0.18f) / 0.8f).coerceIn(0f, 1f)
        if (o > 0f && o < 1f) drawCircle(CORES_RUSH[2 - i], longe * 0.6f * suave(o), style = Stroke((1 - o) * 20.dp.toPx()), alpha = (1 - o) * 0.8f)
      }
    }
    Column(Modifier.graphicsLayer {
      val t = tempo.value
      val s = (2.6f - 1.6f * mola(t / 0.42f)) * (1 + sai(t) * 0.7f)
      scaleX = s
      scaleY = s
      // Treme depois do carimbo e assenta.
      val treme = (1 - suave((t - 0.4f) / 0.5f)) * if (t > 0.4f) 1f else 0f
      translationX = sin(t * 70) * 7.dp.toPx() * treme
      rotationZ = -7 + sin(t * 55) * 2 * treme
      alpha = suave(t / 0.18f) * (1 - sai(t))
    }, horizontalAlignment = Alignment.CenterHorizontally) {
      val enorme = cartaz(MaterialTheme.typography.displaySmall, 78.dp, 78.dp)
      Text("BONUS", style = enorme, color = CORES_RUSH[2], maxLines = 1)
      Text("RUSH", style = enorme, color = CORES_RUSH[0], maxLines = 1)
      Text("pontos em dobro", style = cartaz(MaterialTheme.typography.headlineSmall, 26.dp, 26.dp), color = Color.White, maxLines = 1)
    }
  }
}

/** Comemora cada tarefa concluída no rush, só depois de o servidor aceitar. */
class Festa(private val tempo: State<Float>?) {
  private var espera: Pair<String, Int>? = null
  private var viuOcupado = false
  private var valor by mutableStateOf(0)
  private var inicio by mutableFloatStateOf(0f)
  private var rodada by mutableStateOf(0)
  private val tocando by derivedStateOf { valor > 0 && tempo != null && tempo.value - inicio in 0f..FESTA }

  fun esperar(t: Tarefa, pontos: Int) {
    espera = t.id to pontos
    viuOcupado = false
  }

  /** Saiu da lista: deu certo. Continuou lá depois de o app tentar: não há o que comemorar. */
  @Composable
  fun Conferir(tarefas: List<Tarefa>, ocupado: Boolean) = LaunchedEffect(tarefas, ocupado) {
    val (id, pontos) = espera ?: return@LaunchedEffect
    if (tarefas.none { it.id == id }) {
      espera = null
      valor = pontos
      inicio = tempo?.value ?: 0f
      rodada++
    } else if (viuOcupado && !ocupado) espera = null
    viuOcupado = ocupado
  }

  @Composable
  fun Desenhar() {
    val relogio = tempo ?: return
    if (!tocando) return
    val toque = LocalHapticFeedback.current
    LaunchedEffect(rodada) { toque.performHapticFeedback(HapticFeedbackType.LongPress) }
    val salto = 140.dp
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      Canvas(Modifier.fillMaxSize()) {
        val t = relogio.value - inicio
        val some = 1 - suave((t - 1.4f) / 0.8f)
        val o = (t / 0.7f).coerceIn(0f, 1f)
        if (o < 1f) drawCircle(CORES_RUSH[2], size.width * 0.75f * suave(o), style = Stroke((1 - o) * 26.dp.toPx()), alpha = (1 - o) * 0.9f)
        repeat(110) { i ->
          val a = sorte(i, 41) * 2 * PI.toFloat()
          val v = (0.35f + 1.25f * sorte(i, 42)) * 420.dp.toPx()
          val freio = 1 - 1 / (1 + 2.2f * t)
          val x = center.x + cos(a) * v * freio * 0.75f + sin(t * 5 + i) * 8.dp.toPx()
          val y = center.y + sin(a) * v * freio * 0.75f + 190.dp.toPx() * t * t - salto.toPx() * freio * 0.5f
          val l = (5 + 8 * sorte(i, 43)).dp.toPx()
          val cor = FAISCAS[i % FAISCAS.size].copy(alpha = some)
          if (i % 5 == 0) faisca(Offset(x, y), l * 0.7f, t * 260 + i, cor)
          else rotate(t * (200 + 500 * sorte(i, 44)) + i * 31, Offset(x, y)) {
            // A tira vira de lado enquanto cai.
            drawRect(cor, Offset(x - l / 2, y - l * 0.25f), Size(l, l * 0.5f * (0.25f + 0.75f * abs(cos(t * 9 + i)))))
          }
        }
      }
      Text("+$valor", Modifier.clearAndSetSemantics {
        contentDescription = "Mais ${pontos(valor)} em dobro"
        liveRegion = LiveRegionMode.Polite
      }.graphicsLayer {
        val t = relogio.value - inicio
        val s = 0.3f + 0.7f * mola(t / 0.35f) + 0.04f * sin(t * 14) * (1 - suave(t))
        scaleX = s
        scaleY = s
        rotationZ = -6f
        translationY = -suave((t - 0.9f) / 1.1f) * salto.toPx()
        alpha = suave(t / 0.1f) * (1 - suave((t - 1.5f) / 0.6f))
      }.drawBehind { placa() }.padding(horizontal = 30.dp, vertical = 12.dp),
        style = cartaz(MaterialTheme.typography.displaySmall, 72.dp, 72.dp), color = TINTA_RUSH, maxLines = 1)
    }
  }

  private fun DrawScope.placa() {
    val canto = CornerRadius(size.height * 0.3f)
    drawRoundRect(TINTA_RUSH.copy(alpha = 0.45f), Offset(0f, 6.dp.toPx()), size, canto)
    drawRoundRect(Brush.linearGradient(listOf(lerp(CORES_RUSH[0], CORES_RUSH[1], 0.4f), CORES_RUSH[2])), cornerRadius = canto)
    val m = 5.dp.toPx()
    val r = Rect(Offset(m, m), Size(size.width - 2 * m, size.height - 2 * m))
    drawRoundRect(Color.White.copy(alpha = 0.5f), r.topLeft, r.size, CornerRadius(canto.x - m), style = Stroke(2.dp.toPx()))
  }
}

/** Sem animações no Android não há festa: a mensagem de sempre já diz o que aconteceu. */
@Composable
fun rememberFesta(tempo: State<Float>?): Festa {
  val contexto = LocalContext.current
  val anima = LocalTempoRush.current != null || remember { animacoesLigadas(contexto) }
  return remember(tempo, anima) { Festa(tempo.takeIf { anima }) }
}
