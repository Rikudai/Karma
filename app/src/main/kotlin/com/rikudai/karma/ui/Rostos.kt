package com.rikudai.karma.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rikudai.karma.R
import com.rikudai.karma.dados.ProgressoTitulo
import com.rikudai.karma.dados.Titulo
import com.rikudai.karma.dominio.Categoria
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Os rostos do karma, do halo aos chifres. Desenho próprio do Karma: cabeça de azulejo, sem contorno, na cor da categoria.
 * Cada um tem silhueta e expressão próprias, para não depender só da cor.
 */
@Composable
fun IconeCategoria(c: Categoria, tamanho: Dp = 20.dp) {
  val k = LocalKarma.current
  Canvas(Modifier.size(tamanho).semantics { contentDescription = c.nome }) { rosto(c, k.de(c), k.sobreTipo) }
}

/** Grade de 48 por 48, para caber em qualquer tamanho. */
fun DrawScope.rosto(c: Categoria, corpo: Color, traco: Color) {
  val u = size.minDimension / 48f
  fun caminho(f: Path.() -> Unit) = Path().apply(f)
  fun linha(largura: Float, cor: Color = traco, f: Path.() -> Unit) =
    drawPath(caminho(f), cor, style = Stroke(largura * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
  fun forma(cor: Color, f: Path.() -> Unit) = drawPath(caminho(f), cor)
  fun Path.m(x: Float, y: Float) = moveTo(x * u, y * u)
  fun Path.l(x: Float, y: Float) = lineTo(x * u, y * u)
  fun Path.q(a: Float, b: Float, x: Float, y: Float) = quadraticTo(a * u, b * u, x * u, y * u)
  fun ponto(x: Float, y: Float, r: Float, cor: Color = traco) = drawCircle(cor, r * u, Offset(x * u, y * u))
  fun halo(y: Float, larg: Float) = drawOval(corpo, Offset((24f - larg / 2) * u, (y - 3.2f) * u), Size(larg * u, 6.4f * u), style = Stroke(3f * u))
  // Cabeça
  drawRoundRect(corpo, Offset(5f * u, 14f * u), Size(38f * u, 32f * u), CornerRadius(14f * u))
  when (c) {
    Categoria.PROFISSIONAL -> {
      halo(6.2f, 26f)
      linha(3.2f) { m(12f, 27f); q(16f, 20.5f, 20f, 27f) }
      linha(3.2f) { m(28f, 27f); q(32f, 20.5f, 36f, 27f) }
      forma(traco) { m(13.5f, 31.5f); l(34.5f, 31.5f); q(33.5f, 42f, 24f, 42f); q(14.5f, 42f, 13.5f, 31.5f); close() }
    }
    Categoria.GENTE_BOA -> {
      rotate(-14f, Offset(24f * u, 8f * u)) { halo(8f, 18f) }
      ponto(16.5f, 26f, 3f); ponto(31.5f, 26f, 3f)
      linha(3.2f) { m(15f, 34f); q(24f, 42.5f, 33f, 34f) }
    }
    Categoria.INDIFERENTE -> {
      // Pálpebra a meio: tanto faz.
      forma(traco) { m(11.5f, 25.5f); l(21f, 25.5f); q(21f, 31f, 16.2f, 31f); q(11.5f, 31f, 11.5f, 25.5f); close() }
      forma(traco) { m(27f, 25.5f); l(36.5f, 25.5f); q(36.5f, 31f, 31.8f, 31f); q(27f, 31f, 27f, 25.5f); close() }
      linha(3.2f) { m(17f, 38f); l(31f, 38f) }
    }
    Categoria.AMADOR -> {
      forma(corpo) { m(9f, 20f); q(8.5f, 12f, 11.5f, 8f); q(15f, 11f, 18f, 16f); close() }
      forma(corpo) { m(39f, 20f); q(39.5f, 12f, 36.5f, 8f); q(33f, 11f, 30f, 16f); close() }
      linha(2.6f) { m(12f, 24f); l(19f, 21.5f) }
      linha(2.6f) { m(36f, 24f); l(29f, 21.5f) }
      ponto(16.5f, 28.5f, 2.6f); ponto(31.5f, 28.5f, 2.6f)
      linha(3f) { m(16f, 38.5f); q(20f, 34f, 24f, 37.5f); q(28f, 41f, 32f, 36.5f) }
    }
    Categoria.PREGUICOSO -> {
      forma(corpo) { m(7f, 22f); q(3f, 13f, 8f, 5f); q(11.5f, 12f, 19f, 15f); close() }
      forma(corpo) { m(41f, 22f); q(47f, 18f, 46.5f, 9f); q(39f, 10f, 31f, 15.5f); close() }
      linha(3.2f) { m(11.5f, 27f); q(16f, 31f, 20.5f, 27f) }
      linha(3.2f) { m(27.5f, 27f); q(32f, 31f, 36.5f, 27f) }
      linha(3f) { m(17f, 37f); l(31f, 37f) }
      // Língua de fora: já dormiu.
      forma(traco) { m(23f, 37f); l(31f, 37f); q(31f, 44.5f, 27f, 44.5f); q(23f, 44.5f, 23f, 37f); close() }
    }
    Categoria.DESLEIXADO -> {
      forma(corpo) { m(6f, 25f); q(-2f, 12f, 5f, 1f); q(8f, 10f, 21f, 14.5f); close() }
      forma(corpo) { m(42f, 25f); q(50f, 12f, 43f, 1f); q(40f, 10f, 27f, 14.5f); close() }
      forma(traco) { m(10.5f, 21.5f); l(21.5f, 26.5f); q(20.5f, 31f, 16f, 30.5f); q(11f, 29.5f, 10.5f, 21.5f); close() }
      forma(traco) { m(37.5f, 21.5f); l(26.5f, 26.5f); q(27.5f, 31f, 32f, 30.5f); q(37f, 29.5f, 37.5f, 21.5f); close() }
      forma(traco) {
        m(12.5f, 34f); l(35.5f, 34f); q(35f, 42.5f, 24f, 42.5f); q(13f, 42.5f, 12.5f, 34f); close()
      }
      // Dentes
      forma(corpo) { m(15.5f, 34f); l(21.5f, 34f); l(18.5f, 38.6f); close() }
      forma(corpo) { m(26.5f, 34f); l(32.5f, 34f); l(29.5f, 38.6f); close() }
    }
  }
}

enum class Nivel(val slug: String, val plural: String) {
  COMUM("comum", "Clássicos"), ZOEIRO("zoeiro", "Zoeiros"), LENDARIO("lendario", "Lendários");

  companion object { fun de(slug: String?) = entries.firstOrNull { it.slug == slug } ?: COMUM }
}

/** Um desenho por título: Material Symbols Rounded, Apache 2.0 (docs/licencas). Título novo no servidor usa o troféu. */
@DrawableRes
fun iconeDoTitulo(slug: String): Int = when (slug) {
  "mestre_limpeza" -> R.drawable.titulo_mestre_limpeza
  "chef_casa" -> R.drawable.titulo_chef_casa
  "varal" -> R.drawable.titulo_varal
  "cacador_ofertas" -> R.drawable.titulo_cacador_ofertas
  "tudo_no_lugar" -> R.drawable.titulo_tudo_no_lugar
  "faz_tudo" -> R.drawable.titulo_faz_tudo
  "melhor_amigo" -> R.drawable.titulo_melhor_amigo
  "coracao_familia" -> R.drawable.titulo_coracao_familia
  "dono_contas" -> R.drawable.titulo_dono_contas
  "corpo_sao" -> R.drawable.titulo_corpo_sao
  "cabeca_feita" -> R.drawable.titulo_cabeca_feita
  "primeira" -> R.drawable.titulo_primeira
  "cem" -> R.drawable.titulo_cem
  "maratonista" -> R.drawable.titulo_maratonista
  "semana_perfeita" -> R.drawable.titulo_semana_perfeita
  "ultimo_minuto" -> R.drawable.titulo_ultimo_minuto
  "peso_pesado" -> R.drawable.titulo_peso_pesado
  "meio_caminho" -> R.drawable.titulo_meio_caminho
  "lenda" -> R.drawable.titulo_lenda
  "volta_por_cima" -> R.drawable.titulo_volta_por_cima
  "nem_esquentou" -> R.drawable.titulo_nem_esquentou
  "ja_vou" -> R.drawable.titulo_ja_vou
  "migalhas" -> R.drawable.titulo_migalhas
  "de_grao" -> R.drawable.titulo_de_grao
  "coruja" -> R.drawable.titulo_coruja
  "galo" -> R.drawable.titulo_galo
  "sextou" -> R.drawable.titulo_sextou
  "domingo" -> R.drawable.titulo_domingo
  "fominha" -> R.drawable.titulo_fominha
  "refem_louca" -> R.drawable.titulo_refem_louca
  "meia_perdida" -> R.drawable.titulo_meia_perdida
  "zelador" -> R.drawable.titulo_zelador
  "gambiarra" -> R.drawable.titulo_gambiarra
  "boletos" -> R.drawable.titulo_boletos
  "estagio_pet" -> R.drawable.titulo_estagio_pet
  "socio_sofa" -> R.drawable.titulo_socio_sofa
  "fundo_poco" -> R.drawable.titulo_fundo_poco
  "mes_sem_falhar" -> R.drawable.titulo_mes_sem_falhar
  "relogio_suico" -> R.drawable.titulo_relogio_suico
  "fora_de_si" -> R.drawable.titulo_fora_de_si
  "doze_trabalhos" -> R.drawable.titulo_doze_trabalhos
  "mil_e_uma" -> R.drawable.titulo_mil_e_uma
  "imortal" -> R.drawable.titulo_imortal
  "dominio_total" -> R.drawable.titulo_dominio_total
  "fenix" -> R.drawable.titulo_fenix
  "intocavel" -> R.drawable.titulo_intocavel
  "divindade" -> R.drawable.titulo_divindade
  else -> R.drawable.ui_titulo
}

/** Cor da medalha: a do tipo da tarefa, quando há um, ou a do nível. Sempre dentro da paleta. */
fun CoresKarma.de(t: Titulo): Color = when (Nivel.de(t.nivel)) {
  Nivel.LENDARIO -> de(Categoria.AMADOR)
  Nivel.ZOEIRO -> t.type?.let { de(com.rikudai.karma.dominio.Tipo.de(it)) } ?: de(Categoria.PREGUICOSO)
  Nivel.COMUM -> t.type?.let { de(com.rikudai.karma.dominio.Tipo.de(it)) } ?: de(Categoria.PROFISSIONAL)
}

/** Medalha do título. A moldura diz o nível: moeda, adesivo torto ou sol dourado. Bloqueada fica apagada. */
@Composable
fun Medalha(t: Titulo, ganha: Boolean, tamanho: Dp = 44.dp) {
  val k = LocalKarma.current
  val apagado = androidx.compose.material3.MaterialTheme.colorScheme.outlineVariant
  val glifo = painterResource(iconeDoTitulo(t.slug))
  val cor = if (ganha) k.de(t) else apagado
  val tinta = if (ganha) k.sobreTipo else androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
  Canvas(Modifier.size(tamanho)) {
    moldura(Nivel.de(t.nivel), cor, tinta, if (ganha && t.nivel == Nivel.LENDARIO.slug) k.de(Categoria.PREGUICOSO) else cor) {
      with(glifo) { draw(size, colorFilter = ColorFilter.tint(tinta)) }
    }
  }
}

/** Desenha [f] em um quadrado no meio, com [parte] do lado. */
fun DrawScope.noMeio(parte: Float, f: DrawScope.() -> Unit) {
  val antes = size
  val g = size.minDimension * parte
  translate((antes.width - g) / 2, (antes.height - g) / 2) {
    drawContext.size = Size(g, g)
    f()
    drawContext.size = antes
  }
}

/** [glifo] desenha em um quadrado já posicionado no meio da medalha. */
fun DrawScope.moldura(n: Nivel, cor: Color, tinta: Color, cor2: Color, glifo: DrawScope.() -> Unit) {
  val lado = size.minDimension
  // Pequena, só a forma e o desenho: traço fino vira sujeira.
  val detalhe = lado / density >= 32f
  val centro = Offset(lado / 2, lado / 2)
  when (n) {
    Nivel.COMUM -> {
      drawCircle(cor, lado * 0.46f, centro)
      if (detalhe) drawCircle(tinta.copy(alpha = 0.45f), lado * 0.385f, centro, style = Stroke(lado * 0.025f))
      noMeio(if (detalhe) 0.54f else 0.66f, glifo)
    }
    Nivel.ZOEIRO -> rotate(-9f, centro) {
      // Adesivo: borda clara e o canto de cima descolando.
      val borda = lerp(cor, tinta, 0.5f)
      val r = Rect(lado * 0.09f, lado * 0.09f, lado * 0.91f, lado * 0.91f)
      drawRoundRect(cor, r.topLeft, r.size, CornerRadius(lado * 0.24f))
      if (detalhe) drawRoundRect(tinta.copy(alpha = 0.5f), Offset(lado * 0.15f, lado * 0.15f), Size(lado * 0.7f, lado * 0.7f), CornerRadius(lado * 0.19f),
        style = Stroke(lado * 0.028f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(lado * 0.07f, lado * 0.055f))))
      if (detalhe) drawPath(Path().apply {
        moveTo(r.right - lado * 0.3f, r.top); quadraticTo(r.right - lado * 0.24f, r.top + lado * 0.24f, r.right, r.top + lado * 0.3f)
        quadraticTo(r.right - lado * 0.02f, r.top + lado * 0.02f, r.right - lado * 0.3f, r.top); close()
      }, borda)
      noMeio(if (detalhe) 0.54f else 0.66f, glifo)
    }
    Nivel.LENDARIO -> {
      // Sol de doze pontas.
      drawPath(Path().apply {
        repeat(24) { i ->
          val a = i * PI / 12 - PI / 2
          val raio = lado * (if (i % 2 == 0) 0.5f else 0.41f)
          val x = centro.x + (raio * cos(a)).toFloat()
          val y = centro.y + (raio * sin(a)).toFloat()
          if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
        close()
      }, cor2)
      drawCircle(cor, lado * 0.385f, centro)
      if (detalhe) drawCircle(tinta.copy(alpha = 0.55f), lado * 0.335f, centro, style = Stroke(lado * 0.022f))
      noMeio(if (detalhe) 0.48f else 0.56f, glifo)
    }
  }
}

/** Mais pedaços que isso não cabem no anel: a meta é dividida em grupos iguais. */
const val PEDACOS_MAX = 60

/** Quantos pedaços tem o anel: um por unidade da meta até [PEDACOS_MAX]; acima disso, a maior divisão exata entre 30 e 60, ou 50. */
fun pedacos(meta: Int): Int = when {
  meta <= 1 -> 1
  meta <= PEDACOS_MAX -> meta
  else -> (PEDACOS_MAX downTo PEDACOS_MAX / 2).firstOrNull { meta % it == 0 } ?: 50
}

/** Pedaços pintados: só pedaço inteiro conta, e o anel só fecha quando a meta fecha. */
fun pintados(p: ProgressoTitulo): Int {
  val n = pedacos(p.meta)
  return if (p.completo) n else (p.atual.coerceIn(0, p.meta).toLong() * n / p.meta.coerceAtLeast(1)).toInt().coerceAtMost(n - 1)
}

/**
 * Medalha dentro de um anel de progresso em pedaços, começando no topo e andando no sentido do relógio.
 * Sem [progresso] (servidor antigo), só a medalha, do mesmo tamanho que teria dentro do anel.
 */
@Composable
fun MedalhaComProgresso(t: Titulo, ganha: Boolean, progresso: ProgressoTitulo?, tamanho: Dp = 60.dp) {
  val k = LocalKarma.current
  val vazio = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
  val cheio = k.de(t)
  val n = progresso?.let { pedacos(it.meta) } ?: 0
  val alvo = progresso?.let { pintados(it) } ?: 0
  // Pinta pedaço por pedaço ao aparecer, como uma barra de carregamento.
  val andou = remember(t.slug) { Animatable(0f) }
  LaunchedEffect(alvo) { andou.animateTo(alvo.toFloat(), tween(durationMillis = (350 + alvo * 25).coerceAtMost(1100))) }
  Box(Modifier.size(tamanho), contentAlignment = Alignment.Center) {
    if (progresso != null) Canvas(Modifier.fillMaxSize()) {
      val traco = size.minDimension * 0.075f
      val raio = (size.minDimension - traco) / 2
      val canto = Offset(size.width / 2 - raio, size.height / 2 - raio)
      val arco = Size(raio * 2, raio * 2)
      val passo = 360f / n
      val folga = if (n == 1) 0f else minOf(passo * 0.35f, (1.6.dp.toPx() / raio * 180f / PI.toFloat()))
      val feito = andou.value
      for (i in 0 until n) {
        val inicio = -90f + i * passo + folga / 2
        val largura = passo - folga
        drawArc(vazio, inicio, largura, false, canto, arco, style = Stroke(traco))
        val parte = (feito - i).coerceIn(0f, 1f)
        if (parte > 0f) drawArc(cheio, inicio, largura * parte, false, canto, arco, style = Stroke(traco))
      }
    }
    Medalha(t, ganha, tamanho * 0.72f)
  }
}
