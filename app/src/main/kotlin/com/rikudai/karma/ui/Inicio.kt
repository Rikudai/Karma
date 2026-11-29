package com.rikudai.karma.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rikudai.karma.dados.Convite
import com.rikudai.karma.dados.Evento
import com.rikudai.karma.dados.Painel
import com.rikudai.karma.dados.Realizada
import com.rikudai.karma.dados.instante
import com.rikudai.karma.dominio.Categoria
import com.rikudai.karma.dominio.Tipo
import com.rikudai.karma.dominio.comSinal
import com.rikudai.karma.dominio.diaPorExtenso
import com.rikudai.karma.dominio.hora
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

val margens = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Inicio(e: Estado, p: Painel, vm: AppVM, abrirGrupo: (String) -> Unit, abrirAjustes: () -> Unit) {
  var aba by rememberSaveable { mutableIntStateOf(0) }
  var criando by rememberSaveable { mutableStateOf(false) }
  Scaffold(
    topBar = {
      TopAppBar(title = { Text(listOf("Grupos", "Realizadas", "Perfil")[aba]) }, actions = {
        IconButton(abrirAjustes) { Icon(Icons.Filled.Settings, "Ajustes") }
      })
    },
    bottomBar = {
      NavigationBar {
        listOf("Grupos" to Icons.Filled.Home, "Realizadas" to Icons.Filled.CheckCircle, "Perfil" to Icons.Filled.Person)
          .forEachIndexed { i, (nome, icone) ->
            NavigationBarItem(aba == i, { aba = i }, { Icon(icone, null) }, label = { Text(nome) })
          }
      }
    },
    floatingActionButton = {
      if (aba == 0 && p.grupos.isNotEmpty()) ExtendedFloatingActionButton({ Text("Grupo") }, { Icon(Icons.Filled.Add, null) }, { criando = true })
    },
  ) { borda ->
    Column(Modifier.padding(borda).fillMaxSize()) {
      if (e.semInternet) FaixaSemInternet()
      when (aba) {
        0 -> Grupos(p, e.ocupado, abrirGrupo, { criando = true }, vm::aceitar, vm::recusar)
        1 -> {
          LaunchedEffect(Unit) { vm.carregarRealizadas() }
          if (e.realizadas == null && e.erroRealizadas != null)
            Vazio("Não foi possível carregar", e.erroRealizadas, "Tentar de novo") { vm.carregarRealizadas() }
          else Realizadas(p, e.realizadas)
        }
        else -> {
          LaunchedEffect(Unit) { vm.carregarExtrato() }
          MeuPerfil(p, e.extrato, e.ocupado, vm::usarTitulo)
        }
      }
    }
  }
  if (criando) PedirTexto("Novo grupo", "Nome do grupo", "Criar", { criando = false }, ocupado = e.ocupado) { vm.criarGrupo(it) { criando = false } }
}

@Composable
fun Grupos(p: Painel, ocupado: Boolean, abrir: (String) -> Unit, criar: () -> Unit, aceitar: (String) -> Unit, recusar: (String) -> Unit) {
  val agora = rememberAgora()
  LazyColumn(Modifier.fillMaxSize(), contentPadding = margens, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    items(p.convites, key = { "c" + it.id }) { CartaoConvite(it, ocupado, aceitar, recusar) }
    if (p.grupos.isEmpty()) item {
      Vazio("Nenhum grupo ainda", "Crie um grupo e convide quem divide as tarefas com você.", "Criar grupo", criar)
    }
    items(p.grupos, key = { it.id }) { g ->
      val abertas = p.abertas(g.id)
      Card(Modifier.fillMaxWidth().clickable { abrir(g.id) }) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(g.name, style = MaterialTheme.typography.titleLarge)
          Text(
            when (abertas.size) { 0 -> "Nenhuma tarefa aberta"; 1 -> "1 tarefa aberta"; else -> "${abertas.size} tarefas abertas" } +
              (abertas.sumOf { it.valor(agora) }.takeIf { it > 0 }?.let { ", $it pontos em jogo" } ?: ""),
            color = MaterialTheme.colorScheme.onSurfaceVariant)
          p.membrosDe(g.id).forEach { m ->
            val s = p.saldo(m.id)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              IconeCategoria(s.categoria)
              Text(m.name, Modifier.weight(1f))
              Text(comSinal(s.total), color = LocalKarma.current.de(s.categoria))
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CartaoConvite(c: Convite, ocupado: Boolean, aceitar: (String) -> Unit, recusar: (String) -> Unit) {
  Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.outlineVariant)) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text("Convite para ${c.grupo}", style = MaterialTheme.typography.titleMedium)
      Text("${c.de ?: "Alguém"} chamou você. Ao entrar, prazos perdidos no grupo contam para você também.")
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ aceitar(c.id) }, enabled = !ocupado) { Text("Entrar no grupo") }
        OutlinedButton({ recusar(c.id) }, enabled = !ocupado) { Text("Recusar") }
      }
    }
  }
}

@Composable
fun Realizadas(p: Painel, lista: List<Realizada>?) {
  var minhas by rememberSaveable { mutableStateOf(true) }
  if (lista == null) { Carregando(); return }
  val zona = ZoneId.systemDefault()
  val hoje = LocalDate.now(zona)
  val vistas = lista.filter { !minhas || it.pessoa == p.eu }
  LazyColumn(Modifier.fillMaxSize(), contentPadding = margens, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    item {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(minhas, { minhas = true }, { Text("Minhas") })
        FilterChip(!minhas, { minhas = false }, { Text("Dos grupos") })
      }
    }
    if (vistas.isEmpty()) item { Vazio("Nada concluído ainda", "As tarefas que você concluir aparecem aqui, com a data.") }
    vistas.groupBy { instante(it.quando).atZone(zona).toLocalDate() }.forEach { (dia, itens) ->
      item(key = dia.toString()) { Secao(diaPorExtenso(dia, hoje)) }
      items(itens, key = { it.id }) { r ->
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
          Column(Modifier.weight(1f)) {
            Text(r.title, style = MaterialTheme.typography.bodyLarge)
            Text(listOfNotNull(hora(instante(r.quando), zona), Tipo.de(r.type).nome,
              p.perfil(r.pessoa)?.name.takeIf { !minhas }).joinToString(" · "),
              style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          Text("+${r.awarded}", style = MaterialTheme.typography.titleMedium, color = LocalKarma.current.positivo)
        }
      }
    }
  }
}

@Composable
fun MeuPerfil(p: Painel, extrato: List<Evento>?, ocupado: Boolean, usarTitulo: (String?, Boolean) -> Unit) {
  val s = p.saldo(p.eu)
  val perfil = p.perfil(p.eu)
  val meus = p.ganhos.filter { it.pessoa == p.eu }.map { it.slug }.toSet()
  val zona = ZoneId.systemDefault()
  LazyColumn(Modifier.fillMaxSize(), contentPadding = margens, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    item { Pessoa(perfil, s, p.nomeTitulo(perfil)) }
    item {
      Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconeCategoria(s.categoria, 24.dp)
            Text(s.categoria.nome, style = MaterialTheme.typography.titleLarge, color = LocalKarma.current.de(s.categoria))
          }
          Balanca(s)
          val abaixo = Categoria.entries.getOrNull(s.categoria.ordinal + 1)
          val folga = s.folga
          if (abaixo != null && folga != null && folga < 50) {
            Text(if (folga < 1) "No limite para cair para ${abaixo.nome}." else "Faltam ${pontos(folga)} para você cair para ${abaixo.nome}.",
              color = LocalKarma.current.urgente, style = MaterialTheme.typography.bodyMedium)
          }
        }
      }
    }
    item { Secao("Títulos: ${meus.size} de ${p.titulos.size}") }
    items(p.titulos.sortedBy { it.slug !in meus }, key = { it.slug }) { t ->
      val meu = t.slug in meus
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          Text(t.name + (t.alternativo?.let { " / $it" } ?: ""), style = MaterialTheme.typography.bodyLarge,
            color = if (meu) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
          Text(if (meu) "Desbloqueado" else t.condicao, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val emUso = perfil?.titulo == t.slug
        when {
          !meu -> Unit
          emUso -> TextButton({ usarTitulo(null, false) }, enabled = !ocupado) { Text("Tirar") }
          t.alternativo == null -> TextButton({ usarTitulo(t.slug, false) }, enabled = !ocupado) { Text("Usar") }
          else -> {
            TextButton({ usarTitulo(t.slug, false) }, enabled = !ocupado) { Text(t.name.substringBefore(' ')) }
            TextButton({ usarTitulo(t.slug, true) }, enabled = !ocupado) { Text(t.alternativo.substringBefore(' ')) }
          }
        }
      }
    }
    item { Secao("Extrato de karma") }
    if (extrato?.isEmpty() == true) item { Text("Nenhum movimento ainda.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
    items(extrato.orEmpty(), key = { "e${it.id}" }) { ev ->
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          Text(when (ev.kind) { "conclusao" -> "Tarefa concluída"; "perda" -> "Prazo perdido no grupo"; else -> "Dia sem tarefas" })
          Text(diaPorExtenso(instante(ev.at).atZone(zona).toLocalDate(), LocalDate.now(zona)) + ", " + hora(instante(ev.at), zona),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End) {
          if (ev.positivo != 0.0) Text("${comSinal(ev.positivo)} positivo", color = LocalKarma.current.positivo)
          if (ev.negativo != 0.0) Text("${comSinal(ev.negativo)} negativo",
            color = if (ev.negativo < 0) LocalKarma.current.positivo else LocalKarma.current.negativo)
        }
      }
    }
  }
}
