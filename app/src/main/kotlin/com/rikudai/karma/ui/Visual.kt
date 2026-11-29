package com.rikudai.karma.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rikudai.karma.R
import com.rikudai.karma.dominio.Categoria
import com.rikudai.karma.dominio.Tipo

/** Pacote de ícones das tarefas: Material Symbols Rounded, Apache 2.0 (docs/licencas). */
@get:DrawableRes
val Tipo.icone: Int get() = when (this) {
  Tipo.LIMPEZA -> R.drawable.tipo_limpeza
  Tipo.COZINHA -> R.drawable.tipo_cozinha
  Tipo.LAVANDERIA -> R.drawable.tipo_lavanderia
  Tipo.COMPRAS -> R.drawable.tipo_compras
  Tipo.ORGANIZACAO -> R.drawable.tipo_organizacao
  Tipo.MANUTENCAO -> R.drawable.tipo_manutencao
  Tipo.ANIMAIS -> R.drawable.tipo_animais
  Tipo.FAMILIA -> R.drawable.tipo_familia
  Tipo.FINANCAS -> R.drawable.tipo_financas
  Tipo.SAUDE -> R.drawable.tipo_saude
  Tipo.ESTUDO -> R.drawable.tipo_estudo
  Tipo.OUTROS -> R.drawable.tipo_outros
}

/** Selo da tarefa: ícone e cor da categoria. [nome] nulo quando o tipo já está escrito ao lado. */
@Composable
fun Selo(t: Tipo, tamanho: Dp = 44.dp, modifier: Modifier = Modifier, nome: String? = null) {
  val k = LocalKarma.current
  Box(modifier.size(tamanho).clip(RoundedCornerShape(tamanho * 0.32f)).background(k.de(t)), contentAlignment = Alignment.Center) {
    Icon(painterResource(t.icone), nome, Modifier.size(tamanho * 0.58f), tint = k.sobreTipo)
  }
}

val Categoria.frase: String get() = when (this) {
  Categoria.PROFISSIONAL -> "A casa inteira confia em você."
  Categoria.GENTE_BOA -> "Dá gosto dividir a casa com você."
  Categoria.INDIFERENTE -> "Nem santo, nem vilão. Por enquanto."
  Categoria.AMADOR -> "Já foi melhor. Uma tarefa por dia resolve."
  Categoria.PREGUICOSO -> "O sofá já tem a sua marca."
  Categoria.DESLEIXADO -> "A louça está pedindo socorro."
}
