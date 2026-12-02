package com.rikudai.karma.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rikudai.karma.R
import com.rikudai.karma.dados.Conclusao
import com.rikudai.karma.dados.Painel
import com.rikudai.karma.dados.Tarefa
import com.rikudai.karma.dominio.Categoria
import com.rikudai.karma.dominio.Regras
import com.rikudai.karma.dominio.comSinal
import com.rikudai.karma.dominio.decimal
import java.time.Instant

/** O que acontece com os pontos ao concluir. */
fun ganho(t: Tarefa, p: Painel, agora: Instant): String =
  (if (t.oculta) "o valor escondido" + (faixaDe(t)?.let { " ($it)" } ?: "") else pontos(p.valor(t, agora))) +
    if (p.membrosDe(t.grupo).size > 1) " para quem fizer, divididos se for mais de uma pessoa" else " para você"

/** "entre 5 e 60", ou nulo na tarefa de valor fixo. */
fun faixaDe(t: Tarefa): String? = t.minimo?.let { a -> t.maximo?.takeIf { it > a }?.let { "entre $a e $it" } }

/** Quanto cada pessoa marcada recebe. */
fun partes(valor: Int, quem: List<String>, p: Painel, oculta: Boolean = false): String = when {
  quem.isEmpty() -> "Marque quem fez."
  oculta -> if (quem.size > 1) "O valor aparece ao concluir e se divide entre ${quem.size} pessoas." else "O valor aparece ao concluir."
  quem.size > 1 -> Regras.parte(valor, quem.size).let { "${decimal(it)} ${if (it <= 1.0) "ponto" else "pontos"} para cada pessoa." }
  quem[0] == p.eu -> "Você ganha ${pontos(valor)}."
  else -> "${p.perfil(quem[0])?.name ?: "Alguém"} ganha ${pontos(valor)}."
}

private fun nomes(quem: List<String>, p: Painel): String = quem.map { p.perfil(it)?.name ?: "Alguém" }.sorted()
  .let { n -> if (n.size < 2) n.joinToString() else n.dropLast(1).joinToString() + " e " + n.last() }

/** Mensagem depois de concluir. [quem] é quem fez. */
fun recadoDe(c: Conclusao, antes: String?, quem: List<String>, p: Painel): String = buildString {
  if (c.bonus) append("Bonus Rush! ")
  val saldo = " Saldo ${comSinal(c.positive - c.negative)}."
  append(when {
    !c.minha && c.pessoas > 1 -> "${pontos(c.total)} divididos entre ${nomes(quem, p)}."
    !c.minha -> "${pontos(c.total)} para ${nomes(quem, p)}."
    c.pessoas > 1 -> "${pontos(c.total)} divididos: ${decimal(Regras.parte(c.total, c.pessoas))} para cada pessoa.$saldo"
    else -> "+${pontos(c.awarded)}.$saldo"
  })
  if (c.minha && antes != null && antes != c.category) append(" Agora você é ${Categoria.de(c.category).nome}!")
  val ganhos = c.titulos.mapNotNull { s -> p.titulos.firstOrNull { it.slug == s }?.name }
  if (ganhos.size == 1) append(" Título novo: ${ganhos.first()}!")
  else if (c.titulos.isNotEmpty()) append(" Títulos novos desbloqueados!")
}

/** Pergunta quem fez antes de concluir. Sozinho no grupo não há o que perguntar: só confirma. */
@Composable
fun QuemFez(t: Tarefa, p: Painel, agora: Instant, fechar: () -> Unit, concluir: (List<String>) -> Unit) {
  val membros = p.membrosDe(t.grupo)
  val valor = p.valor(t, agora)
  val emDobro = if (p.rush(agora) != null) ", em dobro pelo Bonus Rush" else ""
  if (membros.size <= 1) {
    Confirmar(if (t.oculta) "Concluir e revelar o valor?" else "Concluir e ganhar ${pontos(valor)}?",
      "\"${t.title}\" vai para as suas realizadas$emDobro. Não dá para desfazer.", "Concluir", fechar) {
      concluir(listOf(p.eu))
    }
    return
  }
  // Quem ficou com a tarefa já vem marcado. Sem ninguém, a pessoa precisa responder.
  var marcados by rememberSaveable(t.id) { mutableStateOf<List<String>>(ArrayList(listOfNotNull(t.responsavel))) }
  val ids = membros.map { it.id }
  // Alguém pode sair do grupo com o diálogo aberto.
  val quem = ids.filter { it in marcados }
  AlertDialog(
    onDismissRequest = fechar,
    title = { Text("Quem fez?") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
          Text("\"${t.title}\" vale " + (if (t.oculta) "um valor escondido" else pontos(valor)) + "$emDobro. Não dá para desfazer.",
            Modifier.padding(bottom = 8.dp))
          Opcao("Todos", quem.size == ids.size, { Icon(painterResource(R.drawable.ui_grupo), null, Modifier.size(32.dp)) }) {
            marcados = ArrayList(if (it) ids else emptyList())
          }
          HorizontalDivider()
          membros.forEach { m ->
            Opcao(if (m.id == p.eu) "${m.name} (você)" else m.name, m.id in quem, { Retrato(m, 32.dp) }) {
              marcados = ArrayList(if (it) quem + m.id else quem - m.id)
            }
          }
        }
        Text(partes(valor, quem, p, t.oculta), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
          style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
      }
    },
    confirmButton = { TextButton({ fechar(); concluir(quem) }, enabled = quem.isNotEmpty()) { Text("Concluir") } },
    dismissButton = { TextButton(fechar) { Text("Voltar") } },
  )
}

@Composable
private fun Opcao(nome: String, marcada: Boolean, figura: @Composable () -> Unit, mudar: (Boolean) -> Unit) {
  Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).toggleable(marcada, role = Role.Checkbox, onValueChange = mudar)
    .heightIn(min = 52.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    figura()
    Text(nome, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    Checkbox(marcada, null)
  }
}
