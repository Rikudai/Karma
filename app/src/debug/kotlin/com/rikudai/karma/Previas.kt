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
import com.rikudai.karma.dados.ProgressoTitulo
import com.rikudai.karma.dados.Rush
import com.rikudai.karma.dados.Titulo
import com.rikudai.karma.dominio.Categoria
import com.rikudai.karma.dominio.Tipo
import java.time.Instant
import com.rikudai.karma.ui.IconeCategoria
import com.rikudai.karma.ui.MedalhaComProgresso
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

@Preview(name = "9. Perfil com progresso dos títulos", device = "spec:width=390dp,height=1900dp,dpi=420")
@Composable
fun PerfilComProgresso() = TemaKarma(escuro = true) {
  Surface { com.rikudai.karma.ui.MeuPerfil(Amostra.painel(), emptyList(), false) { _, _ -> } }
}

@Preview(name = "10. Perfil com progresso, tema claro", device = "spec:width=390dp,height=1900dp,dpi=420")
@Composable
fun PerfilComProgressoClaro() = TemaKarma(escuro = false) {
  Surface { com.rikudai.karma.ui.MeuPerfil(Amostra.painel(), emptyList(), false) { _, _ -> } }
}

/** Anéis de perto: 25 dias com 0, 7 e 25; meta de 100 em 50 pedaços; 21 de 30; sim ou não; e no tamanho real. */
@Preview(name = "11. Anéis de progresso", widthDp = 390, heightDp = 420)
@Composable
fun AneisDeProgresso() = TemaKarma(escuro = true) { Surface { AneisDemo() } }

@Preview(name = "12. Anéis de progresso, tema claro", widthDp = 390, heightDp = 420)
@Composable
fun AneisDeProgressoClaro() = TemaKarma(escuro = false) { Surface { AneisDemo() } }

@Composable
private fun AneisDemo() {
  val seq = Titulo("mes_sem_falhar", "Mês sem falhar", null, "sequencia", null, 25, 41, "lendario")
  val cem = Titulo("cem", "Cem por cento", null, "total", null, 100, 13)
  val louca = Titulo("refem_louca", "Refém da louça", null, "tipo", "cozinha", 30, 30, "zoeiro")
  val fenix = Titulo("fenix", "Fênix", null, "fenix", null, 1, 48, "lendario")
  fun p(t: Titulo, a: Int, m: Int) = ProgressoTitulo(t.slug, a, m)
  Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      MedalhaComProgresso(seq, false, p(seq, 0, 25), 110.dp)
      MedalhaComProgresso(seq, false, p(seq, 7, 25), 110.dp)
      MedalhaComProgresso(seq, true, p(seq, 25, 25), 110.dp)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      MedalhaComProgresso(cem, false, p(cem, 63, 100), 110.dp)
      MedalhaComProgresso(louca, false, p(louca, 21, 30), 110.dp)
      MedalhaComProgresso(fenix, false, p(fenix, 0, 1), 110.dp)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      MedalhaComProgresso(seq, false, p(seq, 7, 25))
      MedalhaComProgresso(cem, false, p(cem, 63, 100))
      MedalhaComProgresso(louca, false, p(louca, 21, 30))
      Text("tamanho real")
    }
  }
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
