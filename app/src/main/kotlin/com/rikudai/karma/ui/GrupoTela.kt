package com.rikudai.karma.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.rikudai.karma.dados.Agenda
import com.rikudai.karma.dados.Grupo
import com.rikudai.karma.dados.Lista
import com.rikudai.karma.dados.Painel
import com.rikudai.karma.dados.Proxima
import com.rikudai.karma.dados.Tarefa
import com.rikudai.karma.dados.instante
import com.rikudai.karma.dominio.DIAS
import com.rikudai.karma.dominio.diaPorExtenso
import com.rikudai.karma.dominio.hora
import com.rikudai.karma.dominio.tempoRestante
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GrupoAberto(e: Estado, p: Painel, g: Grupo, vm: AppVM, voltar: () -> Unit, novaTarefa: () -> Unit, editarAgenda: (String) -> Unit) {
  var aba by rememberSaveable { mutableIntStateOf(0) }
  val agora = rememberAgora()
  Scaffold(
    topBar = {
      TopAppBar({ Text(g.name, maxLines = 1) }, navigationIcon = {
        IconButton(voltar) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
      })
    },
    floatingActionButton = {
      if (aba < 2) ExtendedFloatingActionButton({ Text("Tarefa") }, { Icon(Icons.Filled.Add, null) }, novaTarefa)
    },
  ) { borda ->
    Column(Modifier.padding(borda).fillMaxSize()) {
      if (e.semInternet) FaixaSemInternet()
      PrimaryTabRow(aba) {
        listOf("Tarefas", "Agenda", "Pessoas").forEachIndexed { i, n -> Tab(aba == i, { aba = i }, text = { Text(n) }) }
      }
      when (aba) {
        0 -> Tarefas(p, g, e.ocupado, agora, vm::concluir, vm::cancelar) { vm.criarLista(g.id, it) }
        1 -> {
          LaunchedEffect(g.id, p.agendas) { vm.carregarProximas(g.id) }
          AgendaDoGrupo(p, g, e.proximas[g.id], e.ocupado, { a, v -> vm.pausar(a, v, g.id) }, { vm.pular(it, g.id) },
            { vm.excluirAgenda(it, g.id) }, editarAgenda)
        }
        else -> Pessoas(p, g, e.ocupado, { m, fim -> vm.convidar(g.id, m, fim) }, { vm.remover(g.id, it) },
          { vm.sairDoGrupo(g.id, voltar) }, { vm.excluirGrupo(g.id, voltar) })
      }
    }
  }
}

@Composable
fun Tarefas(p: Painel, g: Grupo, ocupado: Boolean, agora: Instant, concluir: (Tarefa) -> Unit, cancelar: (Tarefa) -> Unit, criarLista: (String) -> Unit) {
  val listas = p.listas.filter { it.grupo == g.id }
  var filtro by rememberSaveable { mutableStateOf<String?>(null) }
  var criando by rememberSaveable { mutableStateOf(false) }
  var aConcluir by remember { mutableStateOf<Tarefa?>(null) }
  var aCancelar by remember { mutableStateOf<Tarefa?>(null) }
  val tarefas = p.abertas(g.id).filter { filtro == null || it.lista == filtro }
  LazyColumn(Modifier.fillMaxSize(), contentPadding = margens, verticalArrangement = Arrangement.spacedBy(10.dp)) {
    item {
      Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (listas.size > 1) {
          FilterChip(filtro == null, { filtro = null }, { Text("Todas") })
          listas.forEach { l: Lista -> FilterChip(filtro == l.id, { filtro = l.id }, { Text(l.name) }) }
        }
        AssistChip({ criando = true }, { Text("Nova lista") })
      }
    }
    if (tarefas.isEmpty()) item { Vazio("Tudo em dia", "Toque em + Tarefa para lançar a próxima.") }
    items(tarefas, key = { it.id }) { t ->
      CartaoTarefa(t, p, agora, ocupado, { aConcluir = t }, if (t.podeCancelar(p.eu, agora)) ({ aCancelar = t }) else null,
        listas.firstOrNull { it.id == t.lista }?.name.takeIf { listas.size > 1 })
    }
  }
  if (criando) PedirTexto("Nova lista", "Nome da lista", "Criar", { criando = false }) { criando = false; criarLista(it) }
  aConcluir?.let { t ->
    Confirmar("Concluir e ganhar ${pontos(t.valor(agora))}?", "\"${t.title}\" vai para as suas realizadas. Não dá para desfazer.",
      "Concluir", { aConcluir = null }) { concluir(t) }
  }
  aCancelar?.let { t ->
    Confirmar("Cancelar a tarefa?", "\"${t.title}\" sai da lista sem prejuízo para ninguém.", "Cancelar tarefa", { aCancelar = null }) { cancelar(t) }
  }
}

fun pontos(n: Int) = if (n == 1) "1 ponto" else "$n pontos"

@Composable
fun CartaoTarefa(t: Tarefa, p: Painel, agora: Instant, ocupado: Boolean, concluir: () -> Unit, cancelar: (() -> Unit)?, lista: String?) {
  val valor = t.valor(agora)
  val prazo = t.prazo
  val acabou = prazo != null && !agora.isBefore(prazo)
  val urgente = prazo != null && valor * 4 <= t.points
  val cor = if (urgente) LocalKarma.current.urgente else MaterialTheme.colorScheme.onSurface
  Card(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(t.title, style = MaterialTheme.typography.titleMedium)
          if (prazo != null) Text(tempoRestante(prazo, agora), color = cor, style = MaterialTheme.typography.bodyMedium)
          Text(listOfNotNull(t.tipo.nome, lista, p.perfil(t.criador)?.name?.let { "por $it" },
            "recorrente".takeIf { t.agenda != null }, "estimado por regras".takeIf { t.engine == "regras" }).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.semantics(mergeDescendants = true) {}) {
          Text("$valor", style = MaterialTheme.typography.headlineSmall, color = cor)
          Text(if (valor < t.points) "de ${t.points}" else if (valor == 1) "ponto" else "pontos",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(concluir, Modifier.weight(1f), enabled = !ocupado && !acabou) { Text("Concluir") }
        if (cancelar != null && !acabou) OutlinedButton(cancelar, enabled = !ocupado) { Text("Cancelar") }
      }
    }
  }
}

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
        Card(Modifier.fillMaxWidth()) {
          Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
              Text(a.title, style = MaterialTheme.typography.titleMedium)
              Text(descrever(a), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
              Text(listOfNotNull(pontos(a.points), "pausado".takeIf { a.paused },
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
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
            Text(x.title)
            Text(diaPorExtenso(i.atZone(zona).toLocalDate(), hoje) + ", " + hora(i, zona) +
              (x.prazoTexto?.let { " até " + hora(instante(it), zona) } ?: ""),
              style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          Text(pontos(x.points))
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
fun Pessoas(p: Painel, g: Grupo, ocupado: Boolean, convidar: (String, () -> Unit) -> Unit, remover: (String) -> Unit, sair: () -> Unit, excluir: () -> Unit) {
  val dono = g.dono == p.eu
  var convidando by rememberSaveable { mutableStateOf(false) }
  var fim by rememberSaveable { mutableStateOf(false) }
  var aRemover by remember { mutableStateOf<String?>(null) }
  LazyColumn(Modifier.fillMaxSize(), contentPadding = margens, verticalArrangement = Arrangement.spacedBy(14.dp)) {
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
  aRemover?.let { id ->
    Confirmar("Remover do grupo?", "${p.perfil(id)?.name ?: "A pessoa"} deixa de ver as listas.", "Remover", { aRemover = null }) { remover(id) }
  }
  if (fim) Confirmar(if (dono) "Excluir o grupo?" else "Sair do grupo?",
    if (dono) "Listas, tarefas e agendamentos somem para todos. As realizadas de cada pessoa continuam." else "Você deixa de ver as listas deste grupo.",
    if (dono) "Excluir" else "Sair", { fim = false }) { if (dono) excluir() else sair() }
}
