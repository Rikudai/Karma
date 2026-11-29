package com.rikudai.karma.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.rikudai.karma.R
import com.rikudai.karma.dados.Evento
import com.rikudai.karma.dados.Painel
import com.rikudai.karma.dados.Perfil
import com.rikudai.karma.dados.Realizada
import com.rikudai.karma.dados.instante
import com.rikudai.karma.dominio.Categoria
import com.rikudai.karma.dominio.Tipo
import com.rikudai.karma.dominio.comSinal
import com.rikudai.karma.dominio.diaPorExtenso
import com.rikudai.karma.dominio.hora
import java.time.LocalDate
import java.time.ZoneId

@Composable
private fun MinhaFoto(p: Perfil?, tem: Boolean, ocupado: Boolean, trocar: (Uri) -> Unit, tirar: () -> Unit) {
  var menu by remember { mutableStateOf(false) }
  val galeria = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(trocar) }
  val escolher = { galeria.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
  Box(Modifier.clickable(enabled = !ocupado, role = Role.Button,
    onClickLabel = if (tem) "Mudar a foto" else "Escolher foto") { if (tem) menu = true else escolher() }) {
    Retrato(p, 72.dp)
    Box(Modifier.align(Alignment.BottomEnd).size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.outlineVariant),
      contentAlignment = Alignment.Center) {
      Icon(painterResource(R.drawable.ui_foto), if (tem) "Mudar a foto" else "Escolher foto", Modifier.size(16.dp))
    }
    DropdownMenu(menu, { menu = false }) {
      DropdownMenuItem({ Text("Escolher outra foto") }, { menu = false; escolher() })
      DropdownMenuItem({ Text("Tirar a foto") }, { menu = false; tirar() })
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TelaDeRealizadas(e: Estado, p: Painel, vm: Acoes, voltar: () -> Unit) {
  LaunchedEffect(Unit) { vm.carregarRealizadas() }
  Scaffold(topBar = {
    TopAppBar({ Text("Tarefas realizadas") }, navigationIcon = { IconButton(voltar) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") } })
  }) { borda ->
    Column(Modifier.padding(borda).fillMaxSize()) {
      if (e.semInternet) FaixaSemInternet()
      if (e.realizadas == null && e.erroRealizadas != null)
        Vazio("Não foi possível carregar", e.erroRealizadas, "Tentar de novo") { vm.carregarRealizadas() }
      else Realizadas(p, e.realizadas)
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
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Selo(Tipo.de(r.type), 36.dp)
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
fun MeuPerfil(p: Painel, extrato: List<Evento>?, ocupado: Boolean, abrirRealizadas: () -> Unit = {}, trocarFoto: (Uri) -> Unit = {},
  tirarFoto: () -> Unit = {}, usarTitulo: (String?, Boolean) -> Unit) {
  val s = p.saldo(p.eu)
  val perfil = p.perfil(p.eu)
  val meus = p.ganhos.filter { it.pessoa == p.eu }.map { it.slug }.toSet()
  val zona = ZoneId.systemDefault()
  LazyColumn(Modifier.fillMaxSize(), contentPadding = margens, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    item {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        MinhaFoto(perfil, p.fotos.any { it.pessoa == p.eu }, ocupado, trocarFoto, tirarFoto)
        Column(Modifier.weight(1f)) {
          Text(perfil?.name ?: "Você", style = MaterialTheme.typography.headlineSmall)
          Text(p.nomeTitulo(perfil) ?: "Sem título escolhido", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(comSinal(s.total), style = MaterialTheme.typography.headlineSmall, color = LocalKarma.current.de(s.categoria))
      }
    }
    item {
      Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconeCategoria(s.categoria, 24.dp)
            Text(s.categoria.nome, style = MaterialTheme.typography.titleLarge, color = LocalKarma.current.de(s.categoria))
          }
          Text(s.categoria.frase, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    item {
      Card(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = abrirRealizadas)) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          Icon(painterResource(R.drawable.ui_realizadas), null)
          Text("Tarefas realizadas", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
          Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
        }
      }
    }
    item { Secao("Títulos: ${meus.size} de ${p.titulos.size}") }
    items(p.titulos.sortedBy { it.slug !in meus }, key = { it.slug }) { t ->
      val meu = t.slug in meus
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Selo(Tipo.de(t.type), 36.dp, Modifier.alpha(if (meu) 1f else 0.45f))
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
          Text(when (ev.kind) { "conclusao" -> "Tarefa concluída"; "perda" -> "Tarefa perdida no grupo"; else -> "Dia sem tarefas" })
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
