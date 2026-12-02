package com.rikudai.karma

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.rikudai.karma.dados.Rush
import com.rikudai.karma.dominio.Categoria
import com.rikudai.karma.dominio.Tipo
import java.time.Instant
import com.rikudai.karma.ui.IconeCategoria
import com.rikudai.karma.ui.Selo
import com.rikudai.karma.ui.TemaKarma

// Para usar o app no Android Studio, sem celular e sem emulador: docs/testar-no-pc.md
private const val CELULAR = "spec:width=390dp,height=844dp,dpi=420"

@Preview(name = "1. App", device = CELULAR)
@Composable
fun AppEscuro() = TemaKarma(escuro = true) { AppDemo() }

@Preview(name = "2. App, tema claro", device = CELULAR)
@Composable
fun AppClaro() = TemaKarma(escuro = false) { AppDemo() }

@Preview(name = "3. App, letra grande (200%)", device = CELULAR, fontScale = 2f)
@Composable
fun AppLetraGrande() = TemaKarma(escuro = true) { AppDemo() }

@Preview(name = "4. Valor oculto revelado", device = CELULAR)
@Composable
fun AppRevelando() = TemaKarma(escuro = true) {
  AppDemo(Amostra.estado().copy(revelar = com.rikudai.karma.ui.Revelacao("8", "Organizar a despensa", 37, perdida = false, ganho = 37)))
}

@Preview(name = "8. Bonus Rush", device = CELULAR)
@Composable
fun AppNoRush() = TemaKarma(escuro = true) {
  AppDemo(Amostra.estado().let { e ->
    e.copy(painel = e.painel?.copy(rushes = listOf(Rush(Instant.now().minusSeconds(3600).toString(), Instant.now().plusSeconds(7200).toString()))))
  })
}

@Composable
fun Pacote() = Surface {
  Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Tipo.entries.forEach { t ->
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) { Selo(t); Text(t.nome) }
    }
  }
}

@Composable
fun Rostos() = Surface {
  Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Categoria.entries.forEach { c ->
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        IconeCategoria(c, 64.dp); IconeCategoria(c, 26.dp); IconeCategoria(c, 18.dp); Text(c.nome)
      }
    }
  }
}

@Preview(name = "7. Rostos de karma")
@Composable
fun RostosEscuro() = TemaKarma(escuro = true) { Rostos() }

@Preview(name = "5. Ícones e cores, escuro")
@Composable
fun PacoteEscuro() = TemaKarma(escuro = true) { Pacote() }

@Preview(name = "6. Ícones e cores, claro")
@Composable
fun PacoteClaro() = TemaKarma(escuro = false) { Pacote() }
