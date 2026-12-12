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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rikudai.karma.R
import com.rikudai.karma.dados.Evento
import com.rikudai.karma.dados.ItemHistorico
import com.rikudai.karma.dados.Painel
import com.rikudai.karma.dados.Perfil
import com.rikudai.karma.dados.ProgressoTitulo
import com.rikudai.karma.dados.Realizada
import com.rikudai.karma.dados.Titulo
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
      else Realizadas(p, e.realizadas, e.historico)
    }
  }
}

/**
 * "Minhas" vem das realizadas, que sobrevivem à exclusão do grupo. "Dos grupos" é o histórico: concluídas e perdidas, com
 * quem ganhou ou perdeu pontos e as medalhas que cada tarefa desbloqueou. Sem [historico] (servidor sem a migração 20),
 * "Dos grupos" mostra as realizadas do grupo, como antes.
 */
@Composable
fun Realizadas(p: Painel, lista: List<Realizada>?, historico: List<ItemHistorico>? = null) {
  var minhas by rememberSaveable { mutableStateOf(true) }
  if (lista == null) { Carregando(); return }
  val zona = ZoneId.systemDefault()
  val hoje = LocalDate.now(zona)
  // As medalhas que cada tarefa me deu, para aparecerem também nas minhas.
  val meusTitulos = historico.orEmpty().associate { h -> h.tarefa to h.pessoas.firstOrNull { it.pessoa == p.eu }?.titulos.orEmpty() }
  LazyColumn(Modifier.fillMaxSize(), contentPadding = margens, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    item {
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(minhas, { minhas = true }, { Text("Minhas") })
        FilterChip(!minhas, { minhas = false }, { Text("Dos grupos") })
      }
    }
    if (!minhas && historico != null) {
      if (historico.isEmpty()) item {
        Vazio("Nada no histórico ainda", "As tarefas concluídas e perdidas dos seus grupos aparecem aqui, com quem ganhou ou perdeu pontos.")
      }
      historico.groupBy { instante(it.quando).atZone(zona).toLocalDate() }.forEach { (dia, itens) ->
        item(key = "d$dia") { Secao(diaPorExtenso(dia, hoje)) }
        items(itens, key = { "h" + it.tarefa }) { h -> ItemDoHistorico(p, h, zona) }
      }
      return@LazyColumn
    }
    val vistas = lista.filter { !minhas || it.pessoa == p.eu }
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
          if (r.pessoa == p.eu) MedalhasDaTarefa(p, meusTitulos[r.tarefa].orEmpty(), p.perfil(p.eu))
          Text("+${r.awarded}", style = MaterialTheme.typography.titleMedium, color = LocalKarma.current.positivo)
        }
      }
    }
  }
}

/** Nome de quem não está mais em nenhum grupo meu: o perfil dela não aparece para mim. */
private const val SAIU = "Quem saiu do grupo"

@Composable
private fun ItemDoHistorico(p: Painel, h: ItemHistorico, zona: ZoneId) {
  val k = LocalKarma.current
  val grupo = p.grupos.takeIf { it.size > 1 }?.firstOrNull { it.id == h.grupo }?.name
  Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Selo(Tipo.de(h.type), 36.dp)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(h.title, style = MaterialTheme.typography.bodyLarge)
      Text(listOfNotNull(hora(instante(h.quando), zona), if (h.perdida) "Perdida" else "Concluída", grupo).joinToString(" · "),
        style = MaterialTheme.typography.bodyMedium, color = if (h.perdida) k.negativo else MaterialTheme.colorScheme.onSurfaceVariant)
      if (h.pessoas.isEmpty() && h.bonus && h.perdida)
        Text("Bônus: ninguém perdeu pontos", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      h.pessoas.sortedWith(compareBy({ it.pessoa != p.eu }, { p.perfil(it.pessoa)?.name ?: "￿" })).forEach { a ->
        val perfil = p.perfil(a.pessoa)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Retrato(perfil, 24.dp)
          Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(perfil?.name ?: SAIU, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.bodyMedium)
            MedalhasDaTarefa(p, a.titulos, perfil)
          }
          Text(if (h.perdida) "−${a.points}" else "+${a.points}", style = MaterialTheme.typography.titleSmall,
            color = if (h.perdida) k.negativo else k.positivo)
        }
      }
    }
  }
}

/** As medalhas que a tarefa desbloqueou para a pessoa. Título que o app ainda não conhece fica de fora. */
@Composable
private fun MedalhasDaTarefa(p: Painel, slugs: List<String>, dono: Perfil?) {
  slugs.mapNotNull { s -> p.titulos.firstOrNull { it.slug == s } }.forEach { t ->
    Box(Modifier.semantics { contentDescription = "Desbloqueou o título ${t.nome(dono?.tituloAlt == true)}" }) { Medalha(t, true, 24.dp) }
  }
}

@Composable
fun MeuPerfil(p: Painel, extrato: List<Evento>?, ocupado: Boolean, abrirRealizadas: () -> Unit = {}, trocarFoto: (Uri) -> Unit = {},
  tirarFoto: () -> Unit = {}, mudarNome: (String, () -> Unit) -> Unit = { _, _ -> },
  renomearGrupo: (String, String, () -> Unit) -> Unit = { _, _, _ -> }, usarTitulo: (String?, Boolean) -> Unit) {
  var nomeando by rememberSaveable { mutableStateOf(false) }
  var grupo by rememberSaveable { mutableStateOf<String?>(null) }
  var todos by rememberSaveable { mutableStateOf(false) }
  val s = p.saldo(p.eu)
  val perfil = p.perfil(p.eu)
  val meus = p.ganhos.filter { it.pessoa == p.eu }.map { it.slug }.toSet()
  val zona = ZoneId.systemDefault()
  LazyColumn(Modifier.fillMaxSize(), contentPadding = margens, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    item {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        MinhaFoto(perfil, p.fotos.any { it.pessoa == p.eu }, ocupado, trocarFoto, tirarFoto)
        Column(Modifier.weight(1f)) {
          Row(Modifier.clip(RoundedCornerShape(10.dp)).clickable(enabled = !ocupado && perfil != null, role = Role.Button,
            onClickLabel = "Mudar o meu nome") { nomeando = true }, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(perfil?.name ?: "Você", Modifier.weight(1f, fill = false), style = MaterialTheme.typography.headlineSmall)
            Icon(painterResource(R.drawable.ui_editar), "Mudar o meu nome", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
          }
          val emUso = p.titulos.firstOrNull { it.slug == perfil?.titulo }
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (emUso != null) Medalha(emUso, true, 24.dp)
            Text(p.nomeTitulo(perfil) ?: "Sem título escolhido", color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
        Text(comSinal(s.total), style = MaterialTheme.typography.headlineSmall, color = LocalKarma.current.de(s.categoria))
      }
    }
    item {
      Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IconeCategoria(s.categoria, 48.dp)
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
    item { Secao("Seus grupos") }
    items(p.grupos, key = { "g" + it.id }) { g ->
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(painterResource(R.drawable.ui_grupo), null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(g.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (g.dono == p.eu) IconButton({ grupo = g.id }, enabled = !ocupado) { Icon(painterResource(R.drawable.ui_editar), "Mudar o nome de ${g.name}") }
      }
    }
    // Os que faltam menos, para dar vontade de terminar. Só aparece com o progresso do servidor.
    val quase = if (todos) emptyList() else quaseLa(p, meus)
    if (quase.isNotEmpty()) {
      item(key = "quase") { Secao("Quase lá") }
      items(quase, key = { "q" + it.slug }) { t -> LinhaTitulo(t, false, false, ocupado, p.progresso(t.slug), usarTitulo) }
    }
    item { Secao("Títulos: ${meus.size} de ${p.titulos.size}") }
    if (meus.isEmpty() && !todos) item { Text("Conclua a primeira tarefa para ganhar o primeiro.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
    Nivel.entries.reversed().forEach { n ->
      val doNivel = p.titulos.filter { it.nivel == n.slug && (todos || it.slug in meus) }
        .sortedWith(compareBy<Titulo> { it.slug !in meus }.thenByDescending { p.progresso(it.slug)?.fracao ?: 0f })
      if (doNivel.isNotEmpty() && todos) item(key = "n" + n.slug) {
        Text("${n.plural}: ${doNivel.count { it.slug in meus }} de ${doNivel.size}", style = MaterialTheme.typography.titleSmall)
      }
      items(doNivel, key = { it.slug }) { t -> LinhaTitulo(t, t.slug in meus, perfil?.titulo == t.slug, ocupado, p.progresso(t.slug), usarTitulo) }
    }
    item(key = "todos") {
      TextButton({ todos = !todos }) { Text(if (todos) "Mostrar só os meus" else "Ver as ${p.titulos.size} medalhas") }
    }
    item { Secao("Extrato de karma") }
    if (extrato?.isEmpty() == true) item { Text("Nenhum movimento ainda.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
    items(extrato.orEmpty(), key = { "e${it.id}" }) { ev ->
      Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          val tipo = when (ev.kind) { "conclusao" -> "Tarefa concluída"; "perda" -> "Tarefa perdida no grupo"; else -> "Dia sem tarefas" }
          val nome = ev.tarefa
          if (nome == null) Text(tipo)
          else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(nome, Modifier.weight(1f, fill = false), maxLines = 2, overflow = TextOverflow.Ellipsis)
              MedalhasDaTarefa(p, ev.titulos, perfil)
            }
            Text(tipo, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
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
  if (nomeando) PedirTexto("Seu nome", "Como aparece para o grupo", "Salvar", { nomeando = false }, ocupado = ocupado, inicial = perfil?.name.orEmpty()) {
    mudarNome(it) { nomeando = false }
  }
  p.grupos.firstOrNull { it.id == grupo }?.let { g ->
    PedirTexto("Nome do grupo", "Nome", "Salvar", { grupo = null }, ocupado = ocupado, inicial = g.name) { renomearGrupo(g.id, it) { grupo = null } }
  }
}

@Composable
private fun LinhaTitulo(t: Titulo, meu: Boolean, emUso: Boolean, ocupado: Boolean, progresso: ProgressoTitulo?,
  usar: (String?, Boolean) -> Unit) {
  val falta = if (meu) null else textoProgresso(t, progresso)
  Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    MedalhaComProgresso(t, meu, progresso)
    Column(Modifier.weight(1f)) {
      Text(t.name + (t.alternativo?.let { " / $it" } ?: ""), style = MaterialTheme.typography.bodyLarge,
        color = if (meu) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
      Text(t.condicao, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      if (falta != null) Text(falta, style = MaterialTheme.typography.labelLarge, color = LocalKarma.current.de(t))
    }
    when {
      !meu -> Unit
      emUso -> TextButton({ usar(null, false) }, enabled = !ocupado) { Text("Tirar") }
      t.alternativo == null -> TextButton({ usar(t.slug, false) }, enabled = !ocupado) { Text("Usar") }
      else -> Column(horizontalAlignment = Alignment.End) {
        TextButton({ usar(t.slug, false) }, enabled = !ocupado) { Text(t.name.substringBefore(' ')) }
        TextButton({ usar(t.slug, true) }, enabled = !ocupado) { Text(t.alternativo.substringBefore(' ')) }
      }
    }
  }
}

/** Regras que só se cumprem perdendo: não vale incentivar. */
private val REGRAS_DE_PERDA = setOf("perdas", "fundo")

/** Até três títulos que ainda não tenho, com algum progresso, dos mais perto de fechar. Os de perder ficam de fora. */
fun quaseLa(p: Painel, meus: Set<String>): List<Titulo> = p.titulos
  .filter { it.slug !in meus && it.rule !in REGRAS_DE_PERDA }
  .mapNotNull { t -> p.progresso(t.slug)?.takeIf { it.atual > 0 && !it.completo && it.meta > 1 }?.let { t to it.fracao } }
  .sortedByDescending { it.second }
  .take(3)
  .map { it.first }

private val milhar = java.text.NumberFormat.getIntegerInstance(java.util.Locale.forLanguageTag("pt-BR"))

/** "Agora: 4 de 11". Nada para condição de sim ou não, que o anel já mostra inteiro ou vazio. */
fun textoProgresso(t: Titulo, p: ProgressoTitulo?): String? {
  if (p == null || p.meta <= 1 || p.completo) return null
  val conta = "${milhar.format(p.atual)} de ${milhar.format(p.meta)}"
  return when (t.rule) {
    "dia" -> "Hoje: $conta"
    "sequencia" -> "Sequência atual: $conta"
    "perfeito" -> "Karma positivo: $conta"
    "pontos_total" -> "$conta pontos"
    else -> "Agora: $conta"
  }
}
