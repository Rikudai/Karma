package com.rikudai.karma.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rikudai.karma.R
import com.rikudai.karma.dados.Agenda
import com.rikudai.karma.dados.Grupo
import com.rikudai.karma.dados.Painel
import com.rikudai.karma.dados.Proxima
import com.rikudai.karma.dados.instante
import com.rikudai.karma.dominio.DIAS
import com.rikudai.karma.dominio.Tipo
import com.rikudai.karma.dominio.diaPorExtenso
import com.rikudai.karma.dominio.hora
import java.time.LocalDate
import java.time.ZoneId

fun descrever(a: Agenda): String {
  val h = a.hora.take(5)
  val quando = when (a.repeat) {
    "uma_vez" -> "Uma vez, em " + LocalDate.parse(a.inicio).let { "%02d/%02d".format(it.dayOfMonth, it.monthValue) }
    "diaria" -> "Todo dia"
    "semanal" -> "Toda " + a.weekdays.orEmpty().sorted().joinToString(", ") { DIAS[it - 1] }
    else -> "Todo dia ${a.diaDoMes} do mês"
  }
  val fim = when (a.fim) { "hora" -> " às ${a.horaFim?.take(5)}"; "duracao" -> ", por ${a.horas}h"; else -> ", sem prazo" }
  return quando + if (a.fim == "hora") ", das $h$fim" else ", às $h$fim"
}

@Composable
fun AgendaDoGrupo(p: Painel, g: Grupo, proximas: List<Proxima>?, ocupado: Boolean, pausar: (String, Boolean) -> Unit,
  pular: (String) -> Unit, excluir: (String) -> Unit, editar: (String) -> Unit) {
  val zona = ZoneId.systemDefault()
  val hoje = LocalDate.now(zona)
  val agendas = p.agendas.filter { it.grupo == g.id }
  var aExcluir by remember { mutableStateOf<Agenda?>(null) }
  LazyColumn(Modifier.fillMaxSize(), contentPadding = margens, verticalArrangement = Arrangement.spacedBy(10.dp)) {
    if (agendas.isEmpty()) item {
      Vazio("Nada agendado", "Crie uma tarefa e escolha Agendar ou Repetir. Exemplo: toda terça de manhã, tirar o lixo até 23:59.")
    } else {
      item { Secao("Agendamentos") }
      items(agendas, key = { it.id }) { a ->
        val meu = a.criador == p.eu || g.dono == p.eu
        var menu by remember { mutableStateOf(false) }
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(LocalKarma.current.cartao(Tipo.de(a.type)))) {
          Row(Modifier.padding(start = 12.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Selo(Tipo.de(a.type), 44.dp, nome = Tipo.de(a.type).nome)
            Column(Modifier.weight(1f)) {
              Text(a.title, style = MaterialTheme.typography.titleMedium)
              Text(descrever(a), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
              // Com palavras, o valor de cada ocorrência é sorteado quando ela nasce: só o antigo, fixo, aparece aqui.
              Text(listOfNotNull(pontos(a.points).takeIf { a.words == null }, p.perfil(a.responsavel)?.name?.let { "com $it" }, "pausado".takeIf { a.paused },
                a.pulada?.let { "pula " + diaPorExtenso(LocalDate.parse(it), hoje) }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (meu) {
              Switch(!a.paused, { pausar(a.id, !it) }, Modifier.semantics { contentDescription = "Ativo: ${a.title}" }, enabled = !ocupado)
              Box {
                IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, "Opções de ${a.title}") }
                DropdownMenu(menu, { menu = false }) {
                  DropdownMenuItem({ Text("Pular a próxima") }, { menu = false; pular(a.id) }, enabled = !a.paused)
                  DropdownMenuItem({ Text("Editar") }, { menu = false; editar(a.id) })
                  DropdownMenuItem({ Text("Excluir") }, { menu = false; aExcluir = a })
                }
              }
            }
          }
        }
      }
      item { Secao("Próximos 14 dias") }
      if (proximas?.isEmpty() == true) item { Text("Nenhuma ocorrência.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
      items(proximas.orEmpty(), key = { it.agenda + it.inicioTexto }) { x ->
        val i = instante(x.inicioTexto)
        val agenda = agendas.firstOrNull { it.id == x.agenda }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Selo(Tipo.de(agenda?.type), 36.dp)
          Column(Modifier.weight(1f)) {
            Text(x.title)
            Text(diaPorExtenso(i.atZone(zona).toLocalDate(), hoje) + ", " + hora(i, zona) +
              (x.prazoTexto?.let { " até " + hora(instante(it), zona) } ?: ""),
              style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          p.perfil(agenda?.responsavel)?.let { Retrato(it, 28.dp) }
          if (agenda?.words == null) Text(pontos(x.points))
        }
      }
    }
  }
  aExcluir?.let { a ->
    Confirmar("Excluir o agendamento?", "\"${a.title}\" não vai mais se repetir. A tarefa que já está na lista continua.",
      "Excluir", { aExcluir = null }) { excluir(a.id) }
  }
}

@Composable
fun Pessoas(p: Painel, g: Grupo, ocupado: Boolean, convidar: (String, () -> Unit) -> Unit, remover: (String) -> Unit, sair: () -> Unit, excluir: () -> Unit,
  renomear: (String, () -> Unit) -> Unit = { _, _ -> }) {
  val dono = g.dono == p.eu
  var convidando by rememberSaveable { mutableStateOf(false) }
  var fim by rememberSaveable { mutableStateOf(false) }
  var nomeando by rememberSaveable { mutableStateOf(false) }
  var aRemover by remember { mutableStateOf<String?>(null) }
  LazyColumn(Modifier.fillMaxSize(), contentPadding = margens, verticalArrangement = Arrangement.spacedBy(14.dp)) {
    item(key = "nome") {
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(g.name, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
        if (dono) IconButton({ nomeando = true }, enabled = !ocupado) { Icon(painterResource(R.drawable.ui_editar), "Mudar o nome do grupo") }
      }
    }
    items(p.membrosDe(g.id), key = { it.id }) { m ->
      Pessoa(m, p.saldo(m.id), p.nomeTitulo(m)) {
        if (dono && m.id != p.eu) TextButton({ aRemover = m.id }, enabled = !ocupado) { Text("Remover") }
      }
    }
    if (dono) {
      items(p.enviados.filter { it.grupo == g.id }, key = { it.id }) {
        Text("${it.email}: convite pendente", color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
      item { Button({ convidando = true }, Modifier.fillMaxWidth(), enabled = !ocupado) { Text("Convidar por e-mail") } }
    }
    item { TextButton({ fim = true }, enabled = !ocupado) { Text(if (dono) "Excluir grupo" else "Sair do grupo") } }
  }
  if (convidando) PedirTexto("Convidar", "E-mail da pessoa", "Convidar", { convidando = false }, email = true, ocupado = ocupado) { convidar(it) { convidando = false } }
  if (nomeando) PedirTexto("Nome do grupo", "Nome", "Salvar", { nomeando = false }, ocupado = ocupado, inicial = g.name) { renomear(it) { nomeando = false } }
  aRemover?.let { id ->
    Confirmar("Remover do grupo?", "${p.perfil(id)?.name ?: "A pessoa"} deixa de ver as listas.", "Remover", { aRemover = null }) { remover(id) }
  }
  if (fim) Confirmar(if (dono) "Excluir o grupo?" else "Sair do grupo?",
    if (dono) "Listas, tarefas e agendamentos somem para todos. As realizadas de cada pessoa continuam." else "Você deixa de ver as listas deste grupo.",
    if (dono) "Excluir" else "Sair", { fim = false }) { if (dono) excluir() else sair() }
}
