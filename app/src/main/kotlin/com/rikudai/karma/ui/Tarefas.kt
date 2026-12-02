package com.rikudai.karma.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rikudai.karma.R
import com.rikudai.karma.dados.Grupo
import com.rikudai.karma.dados.Lista
import com.rikudai.karma.dados.Painel
import com.rikudai.karma.dados.Perfil
import com.rikudai.karma.dados.Tarefa
import com.rikudai.karma.dominio.Regras
import com.rikudai.karma.dominio.comSinal
import com.rikudai.karma.dominio.tempoRestante
import java.time.Instant
import java.time.ZoneId

fun pontos(n: Int) = if (n == 1) "1 ponto" else "$n pontos"

/** Sem responsável e com mais gente no grupo, o prejuízo é dividido por igual, como os pontos de quem conclui. */
fun prejuizoDividido(t: Tarefa, p: Painel) = !t.bonus && p.perfil(t.responsavel) == null && p.membrosDe(t.grupo).size > 1

/** Quem recebe o prejuízo se a tarefa for perdida ou zerar: quem ficou com ela ou, sem ninguém, o grupo todo dividido. */
fun prejuizo(t: Tarefa, p: Painel): String {
  if (t.bonus) return "ninguém recebe karma negativo, porque é Bônus"
  val quem = p.perfil(t.responsavel)
  // Na oculta, points é o piso da faixa: é só isso que se perde.
  val quanto = pontos(t.points) + if (t.oculta) ", o piso da faixa," else ""
  val n = p.membrosDe(t.grupo).size
  return when {
    quem == null && n > 1 -> "os $quanto viram karma negativo dividido entre as $n pessoas do grupo, " +
      "${pontos(Math.round(Regras.parte(t.points, n)).toInt().coerceAtLeast(1))} para cada"
    quem == null || quem.id == p.eu -> "você recebe $quanto de karma negativo"
    else -> "só ${quem.name} recebe $quanto de karma negativo"
  }
}

/** Hoje, depois e sem prazo: a ordem em que a pessoa precisa olhar. */
fun porUrgencia(tarefas: List<Tarefa>, agora: Instant, zona: ZoneId): List<Pair<String, List<Tarefa>>> {
  val hoje = agora.atZone(zona).toLocalDate()
  return tarefas.groupBy { t ->
    val prazo = t.prazo
    when {
      prazo == null -> "Sem prazo"
      prazo.atZone(zona).toLocalDate() <= hoje -> "Vence hoje"
      else -> "Próximos dias"
    }
  }.toList().sortedBy { listOf("Vence hoje", "Próximos dias", "Sem prazo").indexOf(it.first) }
}

private const val MINHAS = "minhas"

@Composable
fun Tarefas(p: Painel, g: Grupo, ocupado: Boolean, agora: Instant, vm: Acoes, abrir: String? = null, tempo: State<Float>? = null) {
  val listas = p.listas.filter { it.grupo == g.id }
  val rush = p.rush(agora).takeIf { tempo != null }
  val festa = rememberFesta(tempo)
  var escolha by rememberSaveable(g.id) { mutableStateOf<String?>(null) }
  // Um filtro que deixou de existir não pode esconder as tarefas.
  val filtro = escolha?.takeIf { it == MINHAS || listas.any { l -> l.id == it } }
  var criando by rememberSaveable { mutableStateOf(false) }
  var dialogo by rememberSaveable { mutableStateOf<String?>(null) }
  var alvo by rememberSaveable { mutableStateOf<String?>(null) }
  fun pedir(qual: String, t: Tarefa) { dialogo = qual; alvo = t.id }
  LaunchedEffect(abrir, g.id, p.tarefas) {
    val t = p.tarefas.firstOrNull { it.id == abrir && it.grupo == g.id } ?: return@LaunchedEffect
    pedir("detalhes", t)
    vm.tarefaAberta()
  }
  val todas = p.abertas(g.id)
  val minhas = todas.count { it.responsavel == p.eu }
  val vistas = todas.filter { t -> when (filtro) { null -> true; MINHAS -> t.responsavel == p.eu; else -> t.lista == filtro } }
  festa.Conferir(p.tarefas, ocupado)
  Box(Modifier.fillMaxSize()) {
  if (rush != null && tempo != null) FundoRush(tempo)
  LazyColumn(Modifier.fillMaxSize(), contentPadding = margens, verticalArrangement = Arrangement.spacedBy(8.dp)) {
    items(p.convites, key = { "c" + it.id }) { CartaoConvite(it, ocupado, vm::aceitar, vm::recusar) }
    if (rush != null && tempo != null) item(key = "rush") { FaixaRush(rush, tempo) }
    item(key = "placar") { PlacarTemporada(p, g, todas, agora) }
    item(key = "filtros") {
      Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(filtro == null, { escolha = null }, { Text("Todas") })
        FilterChip(filtro == MINHAS, { escolha = MINHAS }, { Text(if (minhas > 0) "Minhas ($minhas)" else "Minhas") })
        if (listas.size > 1) listas.forEach { l: Lista -> FilterChip(filtro == l.id, { escolha = l.id }, { Text(l.name) }) }
        AssistChip({ criando = true }, { Text("Nova lista") })
      }
    }
    if (vistas.isEmpty()) item(key = "vazio") {
      if (filtro == MINHAS && todas.isNotEmpty()) Vazio("Nada com o seu nome", "Toque no círculo ao lado de uma tarefa para ficar com ela.")
      else Vazio("Tudo em dia", "A casa agradece. Toque em + para lançar a próxima.")
    }
    porUrgencia(vistas, agora, ZoneId.systemDefault()).forEach { (nome, itens) ->
      item(key = nome) { Secao(nome) }
      items(itens, key = { it.id }) { t ->
        CartaoTarefa(t, p, agora, ocupado, listas.firstOrNull { it.id == t.lista }?.name.takeIf { listas.size > 1 }, { vm.atribuir(t, it) },
          { pedir("concluir", t) }, { pedir("perder", t) }, { pedir("detalhes", t) }, Modifier.animateItem(), tempo.takeIf { rush != null })
      }
    }
  }
  if (rush != null && tempo != null) {
    BordaRush(tempo)
    EntradaRush(tempo)
  }
  festa.Desenhar()
  }
  if (criando) PedirTexto("Nova lista", "Nome da lista", "Criar", { criando = false }) { criando = false; vm.criarLista(g.id, it) }
  // A tarefa pode sumir com o diálogo aberto: outra pessoa concluiu ou o prazo acabou.
  val t = p.tarefas.firstOrNull { it.id == alvo } ?: return
  val fechar = { dialogo = null }
  when (dialogo) {
    "concluir" -> QuemFez(t, p, agora, fechar) { quem ->
      if (rush != null) festa.esperar(t, p.valor(t, agora))
      vm.concluir(t, quem)
    }
    "perder" -> if (t.bonus) Confirmar("Dispensar a tarefa Bônus?", "\"${t.title}\" sai da lista sem prejuízo e não volta a ser sugerida nas próximas semanas.",
      "Dispensar", fechar) { vm.dispensar(t) }
      else Confirmar("Marcar como perdida?", "\"${t.title}\" sai da lista e ${prejuizo(t, p)}" +
        (if (t.oculta || prejuizoDividido(t, p)) "" else ", o valor cheio") + ". Não dá para desfazer.", "Perder", fechar) { vm.perder(t) }
    "cancelar" -> Confirmar("Cancelar a tarefa?", "\"${t.title}\" sai da lista sem prejuízo para ninguém.", "Cancelar tarefa", fechar) { vm.cancelar(t) }
    "detalhes" -> Detalhes(t, p, agora, ocupado, listas.firstOrNull { it.id == t.lista }?.name, { vm.atribuir(t, it) },
      { dialogo = it }, fechar)
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CartaoTarefa(t: Tarefa, p: Painel, agora: Instant, ocupado: Boolean, lista: String?, atribuir: (String?) -> Unit,
  concluir: () -> Unit, perder: () -> Unit, abrir: () -> Unit, modifier: Modifier = Modifier, rush: State<Float>? = null) {
  val k = LocalKarma.current
  val valor = t.valor(agora)
  val prazo = t.prazo
  val acabou = prazo != null && !agora.isBefore(prazo)
  val urgente = prazo != null && valor * 4 <= t.cheio
  val secundaria = MaterialTheme.colorScheme.onSurfaceVariant
  val dobro = if (rush != null) Regras.DOBRO else 1
  Card(modifier.fillMaxWidth().luzRush(rush, t.id.hashCode()).clickable(onClickLabel = "Ver detalhes", onClick = abrir), colors = CardDefaults.cardColors(k.cartao(t.tipo))) {
    Column(Modifier.padding(start = 12.dp, top = 12.dp, end = 8.dp, bottom = 4.dp)) {
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Selo(t.tipo, 44.dp, nome = t.tipo.nome)
        Column(Modifier.weight(1f)) {
          Text(t.title, style = MaterialTheme.typography.titleMedium)
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (t.bonus) EtiquetaBonus()
            if (prazo != null) Icon(painterResource(R.drawable.ui_tempo), null, Modifier.size(16.dp), tint = if (urgente) k.urgente else secundaria)
            else if (t.agenda != null) Icon(painterResource(R.drawable.ui_repete), null, Modifier.size(16.dp), tint = secundaria)
            Text(listOfNotNull(prazo?.let { tempoRestante(it, agora) }, "sem prazo".takeIf { prazo == null }, lista).joinToString(" · "),
              color = if (urgente) k.urgente else secundaria, style = MaterialTheme.typography.bodyMedium)
          }
        }
        Responsavel(t, p, ocupado || acabou, atribuir)
      }
      FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).padding(start = 2.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
          if (t.oculta) {
            ValorOculto(cor = k.de(t.tipo), modifier = Modifier.align(Alignment.CenterVertically))
            Text(faixaDe(t) ?: "valor escondido", Modifier.padding(bottom = 3.dp), style = MaterialTheme.typography.bodySmall, color = secundaria)
          } else {
            // O valor de antes riscado, e o dobro já somado ao lado.
            if (rush != null) Text("$valor", Modifier.padding(bottom = 3.dp).clearAndSetSemantics {}, color = secundaria,
              style = MaterialTheme.typography.bodyMedium.copy(textDecoration = TextDecoration.LineThrough))
            Text("${t.valor(agora, dobro)}", style = MaterialTheme.typography.titleLarge, color = if (urgente) k.urgente else k.de(t.tipo))
            Text(if (rush != null) "pontos" else if (valor < t.cheio) "de ${pontos(t.cheio)}" else if (valor == 1) "ponto" else "pontos", Modifier.padding(bottom = 3.dp),
              style = MaterialTheme.typography.bodySmall, color = secundaria)
          }
          if (t.multiplicador > 1) SeloMultiplicador(t.multiplicador, Modifier.align(Alignment.CenterVertically))
          if (rush != null) SeloDobro(rush, Modifier.align(Alignment.CenterVertically))
        }
        if (t.bonus) Mini("Dispensar", R.drawable.ui_perdida, "Dispensar: ${t.title}", !ocupado && !acabou, Color.Transparent, secundaria, perder)
        else Mini("Perdida", R.drawable.ui_perdida, "Marcar como perdida: ${t.title}", !ocupado && !acabou, Color.Transparent, k.negativo, perder)
        Mini("Concluir", R.drawable.ui_feita, "Concluir: ${t.title}", !ocupado && !acabou, k.de(t.tipo), k.sobreTipo, concluir)
      }
    }
    if (prazo != null) {
      val parte by animateFloatAsState(valor.toFloat() / t.cheio.coerceAtLeast(1), label = "valor")
      Box(Modifier.fillMaxWidth().height(4.dp).background(k.trilho(t.tipo)).clearAndSetSemantics {}) {
        Box(Modifier.fillMaxWidth(parte).fillMaxHeight().background(if (urgente) k.urgente else k.de(t.tipo)))
      }
    }
  }
}

/** "Bônus": tarefa sugerida pelo app a partir do que o grupo costuma fazer. */
@Composable
fun EtiquetaBonus() {
  Text("Bônus", Modifier.clip(RoundedCornerShape(6.dp)).background(LocalKarma.current.positivo.copy(alpha = 0.18f))
    .padding(horizontal = 6.dp, vertical = 1.dp), style = MaterialTheme.typography.labelSmall, color = LocalKarma.current.positivo)
}

/** "x2", "x1,5". */
fun textoMultiplicador(m: Double) = "x" + if (m % 1.0 == 0.0) "${m.toInt()}" else "$m".replace('.', ',')

/** O recado logo depois de criar: é a primeira vez que a pessoa vê quanto a tarefa vale. */
fun criada(t: Tarefa?): String = when {
  t == null -> "Tarefa criada."
  t.oculta -> "Tarefa criada. O valor fica escondido até ela fechar."
  t.multiplicador > 1.0 -> "Tarefa criada: vale ${pontos(t.cheio)}, com ${textoMultiplicador(t.multiplicador)}!"
  else -> "Tarefa criada: vale ${pontos(t.cheio)}."
}

/** "x2": multiplicador sorteado ao criar a tarefa. */
@Composable
fun SeloMultiplicador(m: Double, modifier: Modifier = Modifier) {
  val texto = textoMultiplicador(m)
  Text(texto, modifier.clip(RoundedCornerShape(8.dp)).background(LocalKarma.current.urgente.copy(alpha = 0.2f))
    .padding(horizontal = 6.dp, vertical = 2.dp).semantics { contentDescription = "Pontos multiplicados por $texto" },
    style = MaterialTheme.typography.labelLarge, color = LocalKarma.current.urgente)
}

/** Botão de 32 dp para ver e 48 dp para tocar: o desenho é menor que a área do toque. */
@Composable
private fun Mini(texto: String, @DrawableRes icone: Int, descricao: String, ativo: Boolean, fundo: Color, cor: Color, tocar: () -> Unit) {
  val apagado = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
  Row(Modifier.minimumInteractiveComponentSize().clip(CircleShape).clickable(enabled = ativo, role = Role.Button, onClick = tocar)
    .semantics { contentDescription = descricao }.background(if (ativo) fundo else Color.Transparent).heightIn(min = 32.dp)
    .padding(start = 10.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
    Icon(painterResource(icone), null, Modifier.size(16.dp), tint = if (ativo) cor else apagado)
    Text(texto, Modifier.clearAndSetSemantics {}, color = if (ativo) cor else apagado, style = MaterialTheme.typography.labelLarge, maxLines = 1)
  }
}

/** Foto de quem vai fazer. Tocar troca a pessoa. */
@Composable
private fun Responsavel(t: Tarefa, p: Painel, parado: Boolean, atribuir: (String?) -> Unit) {
  var menu by remember { mutableStateOf(false) }
  val quem = p.perfil(t.responsavel)
  Box {
    Box(Modifier.minimumInteractiveComponentSize().clip(CircleShape).clickable(enabled = !parado, role = Role.Button) { menu = true }
      .semantics { contentDescription = if (quem == null) "Escolher quem faz: ${t.title}" else "${quem.name} faz: ${t.title}. Trocar" }) {
      if (quem != null) Retrato(quem, 36.dp)
      else Box(Modifier.size(36.dp).border(1.5.dp, MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f), CircleShape), contentAlignment = Alignment.Center) {
        Icon(painterResource(R.drawable.ui_atribuir), null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
    DropdownMenu(menu, { menu = false }) {
      p.membrosDe(t.grupo).forEach { m ->
        DropdownMenuItem({ Text(if (m.id == p.eu) "${m.name} (você)" else m.name) }, { menu = false; if (m.id != t.responsavel) atribuir(m.id) },
          leadingIcon = { Retrato(m, 28.dp) }, trailingIcon = { if (m.id == t.responsavel) Icon(Icons.Filled.Check, "Faz esta tarefa") })
      }
      if (t.responsavel != null) DropdownMenuItem({ Text("Qualquer pessoa") }, { menu = false; atribuir(null) },
        leadingIcon = { Icon(painterResource(R.drawable.ui_grupo), null) })
    }
  }
}

/** Escolha de quem faz, em fichas com foto. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuemFaz(membros: List<Perfil>, eu: String, atual: String?, ativo: Boolean = true, escolher: (String?) -> Unit) {
  FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    FilterChip(atual == null, { escolher(null) }, { Text("Qualquer pessoa") }, enabled = ativo)
    membros.forEach { m ->
      FilterChip(atual == m.id, { escolher(m.id) }, { Text(if (m.id == eu) "Eu" else m.name) }, enabled = ativo, leadingIcon = { Retrato(m, 24.dp) })
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Detalhes(t: Tarefa, p: Painel, agora: Instant, ocupado: Boolean, lista: String?, atribuir: (String?) -> Unit,
  pedir: (String) -> Unit, fechar: () -> Unit) {
  val k = LocalKarma.current
  val aberta = t.prazo?.let { agora.isBefore(it) } ?: true
  ModalBottomSheet(fechar, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Selo(t.tipo, 56.dp)
        Column(Modifier.weight(1f)) {
          Text(t.title, style = MaterialTheme.typography.titleLarge)
          Text(t.tipo.nome, color = k.de(t.tipo), style = MaterialTheme.typography.labelLarge)
        }
      }
      val dobro = if (p.rush(agora) != null) Regras.DOBRO else 1
      Text(listOfNotNull(
        if (t.oculta) "Valor escondido" + (faixaDe(t)?.let { ", $it" } ?: "")
        else "Vale ${pontos(p.valor(t, agora))}" + if (t.valor(agora) < t.cheio) " de ${Regras.comMultiplicador(t.points, t.multiplicador * dobro)}" else "",
        t.multiplicador.takeIf { it > 1 }?.let { "multiplicado por ${"$it".removeSuffix(".0").replace('.', ',')}" },
        "em dobro".takeIf { p.rush(agora) != null }, "Bônus".takeIf { t.bonus },
        t.prazo?.let { tempoRestante(it, agora) } ?: "sem prazo", lista?.let { "lista $it" }, p.perfil(t.criador)?.name?.let { "por $it" },
        "recorrente".takeIf { t.agenda != null }, "valor sorteado entre 1 e 100".takeIf { t.engine == "sorte" }).joinToString(" · "),
        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
      Secao("Quem faz")
      QuemFaz(p.membrosDe(t.grupo), p.eu, t.responsavel, !ocupado && aberta, atribuir)
      Text("Ao concluir: ${ganho(t, p, agora)}.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
      Text(if (t.bonus) "Bônus: sugerida pelo app a partir do que o grupo costuma fazer. Se zerar, ninguém recebe karma negativo."
        else "Se perder${if (t.prazo != null) " ou zerar" else ""}, ${prejuizo(t, p)}.", style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
      Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
        if (t.bonus) Mini("Dispensar", R.drawable.ui_perdida, "Dispensar", !ocupado && aberta, Color.Transparent, MaterialTheme.colorScheme.onSurfaceVariant) { pedir("perder") }
        else Mini("Perdida", R.drawable.ui_perdida, "Marcar como perdida", !ocupado && aberta, Color.Transparent, k.negativo) { pedir("perder") }
        Mini("Concluir", R.drawable.ui_feita, "Concluir", !ocupado && aberta, k.de(t.tipo), k.sobreTipo) { pedir("concluir") }
      }
      if (aberta && t.podeCancelar(p.eu, agora)) TextButton({ pedir("cancelar") }, enabled = !ocupado) { Text("Cancelar sem prejuízo") }
    }
  }
}
