package com.rikudai.karma.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.rikudai.karma.dominio.Categoria

/** Paleta Balança: base neutra, e só o karma tem cor (spec, seção 8). */
class CoresKarma(private val categorias: Map<Categoria, Color>, val positivo: Color, val negativo: Color, val urgente: Color) {
  fun de(c: Categoria) = categorias.getValue(c)
}

private val KarmaEscuro = CoresKarma(
  mapOf(
    Categoria.PROFISSIONAL to Color(0xFF4FE0C0), Categoria.GENTE_BOA to Color(0xFF93D8A8),
    Categoria.INDIFERENTE to Color(0xFFA3B1B0), Categoria.AMADOR to Color(0xFFF2CF63),
    Categoria.PREGUICOSO to Color(0xFFFF9F5C), Categoria.DESLEIXADO to Color(0xFFFF6B6B),
  ), Color(0xFF4FE0C0), Color(0xFFFF6B6B), Color(0xFFFF9F5C))

private val KarmaClaro = CoresKarma(
  mapOf(
    Categoria.PROFISSIONAL to Color(0xFF00705C), Categoria.GENTE_BOA to Color(0xFF38753F),
    Categoria.INDIFERENTE to Color(0xFF556462), Categoria.AMADOR to Color(0xFF826000),
    Categoria.PREGUICOSO to Color(0xFFA84A00), Categoria.DESLEIXADO to Color(0xFFB3261E),
  ), Color(0xFF00705C), Color(0xFFB3261E), Color(0xFFA84A00))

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

val LocalKarma = staticCompositionLocalOf { KarmaEscuro }

@Composable
fun TemaKarma(escuro: Boolean = isSystemInDarkTheme(), conteudo: @Composable () -> Unit) {
  CompositionLocalProvider(LocalKarma provides if (escuro) KarmaEscuro else KarmaClaro) {
    MaterialTheme(if (escuro) Escuro else Claro,
      shapes = Shapes(small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(14.dp), large = RoundedCornerShape(18.dp)),
      content = conteudo)
  }
}
