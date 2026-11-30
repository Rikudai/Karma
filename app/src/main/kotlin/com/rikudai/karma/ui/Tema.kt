package com.rikudai.karma.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rikudai.karma.R
import com.rikudai.karma.dominio.Categoria
import com.rikudai.karma.dominio.Tipo

/**
 * Paleta Balança (spec, seção 8): base neutra, e a cor vem do karma e do tipo da tarefa. As cores dos tipos
 * ficam entre o verde-água e o vermelho da própria escala de karma, sem tons de fora dela.
 */
class CoresKarma(private val categorias: Map<Categoria, Color>, private val tipos: Map<Tipo, Color>, val positivo: Color,
  val negativo: Color, val urgente: Color, private val base: Color, val sobreTipo: Color) {
  fun de(c: Categoria) = categorias.getValue(c)
  fun de(t: Tipo) = tipos.getValue(t)
  /** Fundo do cartão: um toque da cor do tipo sobre a base neutra. */
  fun cartao(t: Tipo) = de(t).copy(alpha = 0.10f).compositeOver(base)
  fun trilho(t: Tipo) = de(t).copy(alpha = 0.22f).compositeOver(base)
}

private val KarmaEscuro = CoresKarma(
  mapOf(
    Categoria.PROFISSIONAL to Color(0xFF4FE0C0), Categoria.GENTE_BOA to Color(0xFF93D8A8),
    Categoria.INDIFERENTE to Color(0xFFA3B1B0), Categoria.AMADOR to Color(0xFFF2CF63),
    Categoria.PREGUICOSO to Color(0xFFFF9F5C), Categoria.DESLEIXADO to Color(0xFFFF6B6B),
  ),
  mapOf(
    Tipo.LIMPEZA to Color(0xFF4FE0C0), Tipo.COZINHA to Color(0xFFFF9F5C), Tipo.LAVANDERIA to Color(0xFFA6E6E0),
    Tipo.COMPRAS to Color(0xFFF2CF63), Tipo.ORGANIZACAO to Color(0xFF7FBF86), Tipo.MANUTENCAO to Color(0xFFD0814A),
    Tipo.ANIMAIS to Color(0xFFB7D45C), Tipo.FAMILIA to Color(0xFFFFBFA6), Tipo.FINANCAS to Color(0xFFC29A3A),
    Tipo.SAUDE to Color(0xFFF57F78), Tipo.ESTUDO to Color(0xFF58A99B), Tipo.OUTROS to Color(0xFFA3B1B0),
  ), Color(0xFF4FE0C0), Color(0xFFFF6B6B), Color(0xFFFF9F5C), Color(0xFF1A2021), Color(0xFF101415))

private val KarmaClaro = CoresKarma(
  mapOf(
    Categoria.PROFISSIONAL to Color(0xFF00705C), Categoria.GENTE_BOA to Color(0xFF38753F),
    Categoria.INDIFERENTE to Color(0xFF556462), Categoria.AMADOR to Color(0xFF826000),
    Categoria.PREGUICOSO to Color(0xFFA84A00), Categoria.DESLEIXADO to Color(0xFFB3261E),
  ),
  mapOf(
    Tipo.LIMPEZA to Color(0xFF00705C), Tipo.COZINHA to Color(0xFFA84A00), Tipo.LAVANDERIA to Color(0xFF1B6B73),
    Tipo.COMPRAS to Color(0xFF826000), Tipo.ORGANIZACAO to Color(0xFF38753F), Tipo.MANUTENCAO to Color(0xFF7F4A22),
    Tipo.ANIMAIS to Color(0xFF55660A), Tipo.FAMILIA to Color(0xFF9C4A3C), Tipo.FINANCAS to Color(0xFF665320),
    Tipo.SAUDE to Color(0xFFA8283A), Tipo.ESTUDO to Color(0xFF2A5A52), Tipo.OUTROS to Color(0xFF556462),
  ), Color(0xFF00705C), Color(0xFFB3261E), Color(0xFFA84A00), Color(0xFFF6F8F7), Color(0xFFFFFFFF))

private fun esquema(escuro: Boolean, fundo: Color, sup: Color, texto: Color, sec: Color, linha: Color, p: Color, sobreP: Color, erro: Color) =
  (if (escuro) darkColorScheme() else lightColorScheme()).copy(
    primary = p, onPrimary = sobreP, primaryContainer = sup, onPrimaryContainer = texto,
    secondary = p, onSecondary = sobreP, secondaryContainer = linha, onSecondaryContainer = texto,
    tertiary = p, onTertiary = sobreP, tertiaryContainer = linha, onTertiaryContainer = texto,
    background = fundo, onBackground = texto, surface = fundo, onSurface = texto, surfaceVariant = sup, onSurfaceVariant = sec,
    surfaceContainerLowest = fundo, surfaceContainerLow = sup, surfaceContainer = sup, surfaceContainerHigh = sup,
    surfaceContainerHighest = sup, surfaceTint = fundo, outline = sec, outlineVariant = linha,
    inverseSurface = texto, inverseOnSurface = fundo, inversePrimary = sobreP, error = erro,
  )

private val Escuro = esquema(true, Color(0xFF101415), Color(0xFF1A2021), Color(0xFFEEF3F2), Color(0xFFA3B1B0),
  Color(0xFF303A3B), Color(0xFFEEF3F2), Color(0xFF101415), Color(0xFFFF6B6B)).copy(onError = Color(0xFF101415))
private val Claro = esquema(false, Color(0xFFF6F8F7), Color(0xFFE8EDEB), Color(0xFF14201F), Color(0xFF556462),
  Color(0xFFD3DCD9), Color(0xFF14201F), Color(0xFFFFFFFF), Color(0xFFB3261E)).copy(onError = Color.White)

@OptIn(ExperimentalTextApi::class)
private val Bricolage = FontFamily(listOf(400, 500, 600, 700, 800).map {
  Font(R.font.bricolage, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
})

private val Letras = Typography().run {
  fun TextStyle.marca(peso: Int) = copy(fontFamily = Bricolage, fontWeight = FontWeight(peso))
  copy(displaySmall = displaySmall.marca(800), headlineMedium = headlineMedium.marca(800), headlineSmall = headlineSmall.marca(800),
    titleLarge = titleLarge.marca(700), titleMedium = titleMedium.marca(600), titleSmall = titleSmall.marca(600),
    labelLarge = labelLarge.marca(600), labelMedium = labelMedium.marca(600))
}

/** Notificações ficam sobre o fundo do sistema, claro ou escuro: as figuras usam sempre a mesma paleta. */
val CORES_AVISO: CoresKarma get() = KarmaEscuro

/** Cor do nome do app na notificação: a escura contrasta nos dois temas, e o Android ajusta o resto. */
val CORES_DESTAQUE: CoresKarma get() = KarmaClaro

val LocalKarma = staticCompositionLocalOf { KarmaEscuro }

@Composable
fun TemaKarma(escuro: Boolean = isSystemInDarkTheme(), conteudo: @Composable () -> Unit) {
  CompositionLocalProvider(LocalKarma provides if (escuro) KarmaEscuro else KarmaClaro) {
    MaterialTheme(if (escuro) Escuro else Claro,
      shapes = Shapes(small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(14.dp), large = RoundedCornerShape(18.dp)),
      typography = Letras, content = conteudo)
  }
}
