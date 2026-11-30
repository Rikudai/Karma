package com.rikudai.karma.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rikudai.karma.R
import com.rikudai.karma.dados.Convite
import com.rikudai.karma.dados.Grupo
import com.rikudai.karma.dados.Painel
import com.rikudai.karma.ia.EstadoModelo
import com.rikudai.karma.ia.EstadoNano

val margens = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp)

private val ABAS = listOf("Tarefas" to R.drawable.ui_lista, "Agenda" to R.drawable.ui_agenda, "Pessoas" to R.drawable.ui_grupo, "Perfil" to 0)

/** O app abre aqui, já dentro de um grupo. O grupo muda pela lista no topo. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Principal(e: Estado, p: Painel, vm: Acoes, novaTarefa: (String) -> Unit, editarAgenda: (String, String) -> Unit,
  abrirRealizadas: () -> Unit, abrirAjustes: () -> Unit) {
  var aba by rememberSaveable { mutableIntStateOf(0) }
  var escolhido by rememberSaveable { mutableStateOf<String?>(null) }
  var criando by rememberSaveable { mutableStateOf(false) }
  // O grupo aberto pode sumir (exclusão ou remoção): volta ao padrão.
  val g = p.grupos.firstOrNull { it.id == escolhido } ?: p.grupos.firstOrNull { it.id == e.grupoInicial() }
  // Veio de uma notificação: abre o grupo certo, e a lista abre os detalhes.
  LaunchedEffect(e.abrirTarefa, p.tarefas) {
    val t = p.tarefas.firstOrNull { it.id == e.abrirTarefa } ?: return@LaunchedEffect
    escolhido = t.grupo
    aba = 0
  }
  val agora = rememberAgora()
  val rush = p.rush(agora)
  val tempo = rush?.let { rememberTempoRush(it.inicioTexto, aba == 0) }
  if (e.modelo is EstadoModelo.Baixando || e.modelo == EstadoModelo.Conferindo) LaunchedEffect(Unit) { vm.acompanharModelo() }
  Scaffold(
    topBar = {
      TopAppBar(title = {
        if (aba == 3) Text("Perfil")
        else SeletorDeGrupo(p.grupos, g, e.grupoInicial(), { escolhido = it },
          // Escolher o padrão não pode trocar o grupo que está aberto.
          { escolhido = g?.id; vm.definirGrupoPadrao(it) }) { criando = true }
      }, actions = { if (aba == 3) IconButton(abrirAjustes) { Icon(Icons.Filled.Settings, "Ajustes") } })
    },
    bottomBar = {
      NavigationBar {
        ABAS.forEachIndexed { i, (nome, icone) ->
          NavigationBarItem(aba == i, { aba = i }, {
            if (icone == 0) Retrato(p.perfil(p.eu), 24.dp) else Icon(painterResource(icone), null)
          }, label = { Text(nome, maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(9.sp, 12.sp, 0.5.sp)) })
        }
      }
    },
    floatingActionButton = {
      if (g != null && aba < 2) FloatingActionButton({ novaTarefa(g.id) }, containerColor = if (rush != null && aba == 0) CORES_RUSH[1] else MaterialTheme.colorScheme.primary,
        contentColor = if (rush != null && aba == 0) TINTA_RUSH else MaterialTheme.colorScheme.onPrimary) { Icon(Icons.Filled.Add, "Nova tarefa") }
    },
  ) { borda ->
    Column(Modifier.padding(borda).fillMaxSize()) {
      if (e.semInternet) FaixaSemInternet()
      if (aba < 3) FaixaIa(e.modelo, e.nano)
      when {
        aba == 3 -> {
          LaunchedEffect(Unit) { vm.carregarExtrato() }
          MeuPerfil(p, e.extrato, e.ocupado, abrirRealizadas, vm::trocarFoto, vm::tirarFoto,
            { nome, fim -> p.perfil(p.eu)?.let { vm.salvarPerfil(nome, it.tz, it.silencioDe.take(5), it.silencioAte.take(5), fim) } },
            vm::renomearGrupo, vm::usarTitulo)
        }
        g == null -> SemGrupo(p, e.ocupado, { criando = true }, vm::aceitar, vm::recusar)
        aba == 0 -> Tarefas(p, g, e.ocupado, agora, vm, e.abrirTarefa, tempo)
        aba == 1 -> {
          LaunchedEffect(g.id, p.agendas) { vm.carregarProximas(g.id) }
          AgendaDoGrupo(p, g, e.proximas[g.id], e.ocupado, { a, v -> vm.pausar(a, v, g.id) }, { vm.pular(it, g.id) },
            { vm.excluirAgenda(it, g.id) }, { editarAgenda(g.id, it) })
        }
        else -> Pessoas(p, g, e.ocupado, { m, fim -> vm.convidar(g.id, m, fim) }, { vm.remover(g.id, it) },
          { vm.sairDoGrupo(g.id) }, { vm.excluirGrupo(g.id) },
          { nome, fim -> vm.renomearGrupo(g.id, nome, fim) })
      }
    }
  }
  if (criando) PedirTexto("Novo grupo", "Nome do grupo", "Criar", { criando = false }, ocupado = e.ocupado) { nome ->
    vm.criarGrupo(nome) { criando = false; escolhido = it; aba = 0 }
  }
  if (e.novidades.isNotEmpty()) PainelDeNovidades(e.novidades, vm::fecharNovidades)
  if (e.pedirIa) ConviteIa(e.nano, { vm.baixarNano() }, { vm.baixarModelo(it) }, vm::adiarIa)
}

@Composable
fun SeletorDeGrupo(grupos: List<Grupo>, atual: Grupo?, padrao: String?, escolher: (String) -> Unit, definirPadrao: (String) -> Unit, criar: () -> Unit) {
  if (atual == null) { Text("Karma"); return }
  var aberto by remember { mutableStateOf(false) }
  Box {
    Row(Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.DropdownList, onClickLabel = "Trocar de grupo") { aberto = true }
      .heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
      Text(atual.name, Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
      Icon(Icons.Filled.ArrowDropDown, "Trocar de grupo")
    }
    DropdownMenu(aberto, { aberto = false }) {
      grupos.forEach { g ->
        val ePadrao = g.id == padrao
        DropdownMenuItem(
          text = {
            Column {
              Text(g.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
              if (ePadrao) Text("Abre com o app", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
          },
          onClick = { aberto = false; escolher(g.id) },
          leadingIcon = { if (g.id == atual.id) Icon(Icons.Filled.Check, "Grupo aberto") else Spacer(Modifier.size(24.dp)) },
          trailingIcon = {
            IconButton({ if (!ePadrao) definirPadrao(g.id) }) {
              Icon(painterResource(if (ePadrao) R.drawable.ui_padrao else R.drawable.ui_padrao_nao),
                if (ePadrao) "${g.name} é o grupo padrão" else "Abrir o app em ${g.name}",
                tint = if (ePadrao) LocalKarma.current.positivo else MaterialTheme.colorScheme.onSurfaceVariant)
            }
          })
      }
      HorizontalDivider()
      DropdownMenuItem({ Text("Novo grupo") }, { aberto = false; criar() }, leadingIcon = { Icon(Icons.Filled.Add, null) })
    }
  }
}

@Composable
fun SemGrupo(p: Painel, ocupado: Boolean, criar: () -> Unit, aceitar: (String) -> Unit, recusar: (String) -> Unit) {
  LazyColumn(Modifier.fillMaxSize(), contentPadding = margens, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    items(p.convites, key = { "c" + it.id }) { CartaoConvite(it, ocupado, aceitar, recusar) }
    item { Vazio("Nenhum grupo ainda", "Crie um grupo e convide quem divide as tarefas com você.", "Criar grupo", criar) }
  }
}

@Composable
private fun FaixaIa(m: EstadoModelo, n: EstadoNano) {
  val texto = when {
    n == EstadoNano.BAIXANDO -> "O Android está baixando o Gemini Nano."
    m is EstadoModelo.Baixando -> if (m.esperandoRede) "IA esperando a rede (${m.porcento}%)" else "Baixando a IA: ${m.porcento}%"
    m == EstadoModelo.Conferindo -> "Conferindo a IA…"
    else -> return
  }
  Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
    Text(texto, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (m is EstadoModelo.Baixando) LinearProgressIndicator({ m.porcento / 100f }, Modifier.fillMaxWidth().padding(top = 4.dp)
      .semantics { contentDescription = "Download da IA" }, color = LocalKarma.current.positivo)
  }
}

/** Aparece ao abrir o app enquanto nenhuma IA estiver ligada. */
@Composable
fun ConviteIa(n: EstadoNano, ligarNano: () -> Unit, baixar: (Boolean) -> Unit, adiar: (Boolean) -> Unit) {
  var soWifi by rememberSaveable { mutableStateOf(true) }
  val nano = n == EstadoNano.BAIXAVEL
  AlertDialog(
    onDismissRequest = { adiar(false) },
    icon = { Icon(painterResource(R.drawable.ui_ia), null, Modifier.size(32.dp), tint = LocalKarma.current.positivo) },
    title = { Text("Ligar a IA do Karma?") },
    text = {
      Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Ela lê cada tarefa e diz quanto esforço vale. Roda dentro do celular: nada do que você escreve sai daqui.")
        if (nano) Text("Este aparelho já tem o Gemini Nano. É só ligar.")
        else {
          Text("Baixa uma vez só: 2,6 GB. Você pode usar o app enquanto isso.")
          Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Só no Wi-Fi", Modifier.weight(1f))
            Switch(soWifi, { soWifi = it }, Modifier.semantics { contentDescription = "Baixar só no Wi-Fi" })
          }
        }
      }
    },
    confirmButton = {
      Button({ if (nano) ligarNano() else baixar(soWifi); adiar(false) }) { Text(if (nano) "Ligar" else "Baixar e ligar") }
    },
    dismissButton = {
      Row {
        TextButton({ adiar(true) }) { Text("Não perguntar") }
        TextButton({ adiar(false) }) { Text("Agora não") }
      }
    },
  )
}

@Composable
fun CartaoConvite(c: Convite, ocupado: Boolean, aceitar: (String) -> Unit, recusar: (String) -> Unit) {
  Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(MaterialTheme.colorScheme.outlineVariant)) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Text("Convite para ${c.grupo}", style = MaterialTheme.typography.titleMedium)
      Text("${c.de ?: "Alguém"} chamou você. Ao entrar, tarefas perdidas contam para você também.")
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ aceitar(c.id) }, enabled = !ocupado) { Text("Entrar no grupo") }
        OutlinedButton({ recusar(c.id) }, enabled = !ocupado) { Text("Recusar") }
      }
    }
  }
}

