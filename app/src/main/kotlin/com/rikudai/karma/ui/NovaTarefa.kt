package com.rikudai.karma.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import com.rikudai.karma.dados.Agenda
import com.rikudai.karma.dados.Grupo
import com.rikudai.karma.dados.Painel
import com.rikudai.karma.dados.Repeticao
import com.rikudai.karma.dominio.DIAS
import com.rikudai.karma.dados.Nota
import com.rikudai.karma.dominio.Tipo
import com.rikudai.karma.dominio.diaPorExtenso
import com.rikudai.karma.palavras.Detector
import com.rikudai.karma.palavras.Faixa
import com.rikudai.karma.palavras.ModAplicado
import com.rikudai.karma.palavras.Modificador
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Escolhas da tela, em texto simples para sobreviver à rotação. */
@Serializable
data class Formulario(
  val titulo: String = "",
  val lista: String,
  /** 0 agora, 1 agendar, 2 repetir. */
  val quando: Int = 0,
  /** Prazo de "agora": sem, 1h, 3h, hoje, 1d, 3d, data. */
  val prazo: String = "sem",
  val dataPrazo: String,
  val horaPrazo: String = "23:59",
  val frequencia: String = "semanal",
  val dias: List<Int> = emptyList(),
  val diaDoMes: Int = 1,
  val inicio: String,
  val hora: String = "08:00",
  val fim: String = "hora",
  val horaFim: String = "23:59",
  val horas: Int = 3,
  /** Data final da repetição, opcional. */
  val ate: String? = null,
  /** Quem faz. Nulo: qualquer pessoa. */
  val responsavel: String? = null,
) {
  fun instantePrazo(agora: Instant, zona: ZoneId): Instant? = when (prazo) {
    "1h" -> agora.plusSeconds(3660) // um minuto de folga para rede e relógio adiantado do servidor
    "3h" -> agora.plusSeconds(3 * 3600)
    "hoje" -> agora.atZone(zona).toLocalDate().atTime(23, 59, 59).atZone(zona).toInstant()
    "1d" -> agora.plusSeconds(86_400)
    "3d" -> agora.plusSeconds(3 * 86_400)
    "data" -> LocalDate.parse(dataPrazo).atTime(LocalTime.parse(horaPrazo)).plusSeconds(if (horaPrazo == "23:59") 59 else 0).atZone(zona).toInstant()
    else -> null
  }

  fun repeticao() = Repeticao(
    tipo = if (quando == 1) "uma_vez" else frequencia,
    dias = dias, diaDoMes = diaDoMes, inicio = inicio, ate = if (quando == 2) ate else null, hora = hora, fim = fim, horaFim = horaFim, horas = horas)

  /** Motivo para não salvar, ou nulo. O servidor confere de novo. */
  fun problema(agora: Instant, zona: ZoneId): String? {
    if (titulo.isBlank()) return "Escreva o que precisa ser feito."
    if (quando == 0) {
      val p = instantePrazo(agora, zona) ?: return null
      return when {
        p.isBefore(agora.plusSeconds(3600 - 25)) -> "O prazo precisa ser de pelo menos 1 hora."
        p.isAfter(agora.plusSeconds(30L * 86_400)) -> "O prazo pode ser de no máximo 30 dias."
        else -> null
      }
    }
    if (quando == 2 && frequencia == "semanal" && dias.isEmpty()) return "Escolha pelo menos um dia da semana."
    if (quando == 2 && ate != null && ate < inicio) return "A data final precisa ser depois do início."
    if (quando == 1 && !LocalDate.parse(inicio).atTime(LocalTime.parse(hora)).atZone(zona).toInstant().isAfter(agora))
      return "Escolha um dia e horário que ainda não passaram."
    if (fim == "hora" && LocalTime.parse(horaFim).toSecondOfDay() + 59 - LocalTime.parse(hora).toSecondOfDay() < 3600)
      return "O término precisa ser no mesmo dia e pelo menos 1 hora depois do início."
    return null
  }

  companion object {
    fun novo(lista: String, hoje: LocalDate) = Formulario(lista = lista, dataPrazo = hoje.plusDays(1).toString(), inicio = hoje.toString())

    fun de(a: Agenda, hoje: LocalDate) = novo(a.lista, hoje).copy(
      titulo = a.title, quando = if (a.repeat == "uma_vez") 1 else 2,
      frequencia = if (a.repeat == "uma_vez") "semanal" else a.repeat, dias = a.weekdays.orEmpty(),
      diaDoMes = a.diaDoMes ?: 1, inicio = maxOf(LocalDate.parse(a.inicio), hoje).toString(), hora = a.hora.take(5),
      fim = a.fim, horaFim = a.horaFim?.take(5) ?: "23:59", horas = a.horas ?: 3, ate = a.ate, responsavel = a.responsavel)
  }
}

/** Guarda em JSON o que a pessoa preencheu: sobrevive a rotação, troca de tema e processo morto. */
private inline fun <reified T> guardar(): Saver<T, String> =
  Saver({ Json.encodeToString(it) }, { Json.decodeFromString<T>(it) })

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NovaTarefa(p: Painel, g: Grupo, editando: Agenda?, ocupado: Boolean, vm: Acoes, voltar: () -> Unit) {
  val listas = p.listas.filter { it.grupo == g.id }
  val hoje = LocalDate.now()
  val inicial = remember {
    editando?.let { Formulario.de(it, hoje) } ?: Formulario.novo(listas.firstOrNull()?.id.orEmpty(), hoje)
  }
  // O dicionário tem milhares de formas: carrega fora da tela, uma vez por processo.
  val detector by produceState<Detector?>(null) { value = withContext(Dispatchers.Default) { vm.detector() } }
  FormularioTarefa(p, g, editando != null, ocupado, inicial, detector, editando?.type,
    editando?.words?.mods?.map { it.id }.orEmpty(), voltar) { f, a ->
    val titulo = f.titulo.trim()
    val quem = f.responsavel?.takeIf { r -> p.membrosDe(g.id).any { it.id == r } }
    when {
      editando != null -> vm.editarAgenda(editando.id, titulo, a, f.repeticao(), quem, voltar)
      f.quando == 0 -> vm.criarTarefa(f.lista, titulo, a, f.instantePrazo(Instant.now(), ZoneId.systemDefault()), quem, voltar)
      else -> vm.agendar(f.lista, titulo, a, f.repeticao(), quem, voltar)
    }
  }
}

/** O que a pessoa mexeu na nota: categoria escolhida à mão e modificadores ligados ou desligados. */
@Serializable
data class AjustesDaNota(val tipo: String? = null, val ligados: List<String> = emptyList(), val desligados: List<String> = emptyList())

/** Junta o que o dicionário leu no título com o que a pessoa ajustou. Modificador de outra categoria cai fora. */
fun nota(d: Detector, titulo: String, a: AjustesDaNota): Pair<Nota, Faixa> {
  val det = d.detectar(titulo, a.tipo?.let(Tipo::de) ?: Tipo.OUTROS)
  val tipo = a.tipo?.let(Tipo::de) ?: det.tipo
  val validos = d.modificadores.filter { it.valePara(tipo) }.map { it.id }.toSet()
  val mods = (det.receita.mods.filter { it.id !in a.desligados } +
    a.ligados.filter { id -> det.receita.mods.none { it.id == id } }.map { ModAplicado(it) }).filter { it.id in validos }
  val receita = det.receita.copy(mods = mods)
  return Nota(tipo, receita) to d.faixa(receita)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FormularioTarefa(p: Painel, g: Grupo, editando: Boolean, ocupado: Boolean, inicial: Formulario, detector: Detector?,
  tipoInicial: String? = null, modsIniciais: List<String> = emptyList(), voltar: () -> Unit, salvar: (Formulario, Nota) -> Unit) {
  var f by rememberSaveable(stateSaver = guardar<Formulario>()) { mutableStateOf(inicial) }
  var titulo by rememberSaveable { mutableStateOf(inicial.titulo) }
  var ajustes by rememberSaveable(stateSaver = guardar<AjustesDaNota>()) { mutableStateOf(AjustesDaNota(tipoInicial, modsIniciais)) }
  var erro by remember { mutableStateOf<String?>(null) }
  val zona = ZoneId.systemDefault()
  val listas = p.listas.filter { it.grupo == g.id }
  val membros = p.membrosDe(g.id)
  val atual = f.copy(titulo = titulo)
  val lida = remember(detector, titulo, ajustes) { detector?.let { nota(it, titulo, ajustes) } }
  Scaffold(topBar = {
    TopAppBar({ Text(if (editando) "Editar agendamento" else "Nova tarefa") }, navigationIcon = {
      IconButton(voltar) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar") }
    })
  }) { borda ->
    Column(Modifier.padding(borda).fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp)) {
      OutlinedTextField(titulo, { titulo = it.replace('\n', ' ').take(120) }, Modifier.fillMaxWidth(),
        label = { Text("O que precisa ser feito?") },
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), maxLines = 3)
      if (listas.size > 1 && !editando) {
        Escolha("Lista", listas.map { it.id to it.name }, f.lista) { f = f.copy(lista = it) }
      }
      when {
        detector == null || lida == null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
          Text("Abrindo o dicionário…")
        }
        titulo.isBlank() -> Text("Escreva a tarefa: cada palavra conhecida tem um valor, e os pontos são sorteados dentro da faixa.",
          color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        else -> {
          val d = detector ?: return@Column
          val (nota, faixa) = lida ?: return@Column
          CartaoPontos(nota, faixa, d.modificadores.filter { it.valePara(nota.tipo) },
            mudarTipo = { ajustes = ajustes.copy(tipo = it.slug) }) { id ->
            val ligado = nota.receita.mods.any { it.id == id }
            ajustes = if (ligado) ajustes.copy(ligados = ajustes.ligados - id, desligados = ajustes.desligados + id)
            else ajustes.copy(ligados = ajustes.ligados + id, desligados = ajustes.desligados - id)
          }
          if (membros.size > 1) {
            Secao("Quem faz")
            QuemFaz(membros, p.eu, f.responsavel?.takeIf { r -> membros.any { it.id == r } }) { f = f.copy(responsavel = it) }
          }
          if (!editando) {
            Secao("Quando")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
              listOf("Agora", "Agendar", "Repetir").forEachIndexed { i, n ->
                SegmentedButton(f.quando == i, { f = f.copy(quando = i); erro = null }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(n) }
              }
            }
          }
          if (f.quando == 0) PrazoAgora(f) { f = it; erro = null } else Repetir(f, zona) { f = it; erro = null }
          erro?.let { Text(it, color = MaterialTheme.colorScheme.error) }
          Button({
            val problema = atual.problema(Instant.now(), zona)
            if (problema != null) erro = problema else salvar(atual, nota)
          }, Modifier.fillMaxWidth(), enabled = !ocupado) {
            Text(if (editando) "Salvar alterações" else if (f.quando == 0) "Criar tarefa" else "Agendar tarefa")
          }
          if (editando) Text("A mudança vale para as próximas ocorrências.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    }
  }
}

/** "+10", "x1,3", "−5". */
private fun efeito(m: Modificador) = when {
  m.fator != 1.0 -> "x" + "${m.fator}".removeSuffix(".0").replace('.', ',')
  m.soma > 0 -> "+${m.soma.toInt()}"
  else -> "−${(-m.soma).toInt()}"
}

/** A faixa de pontos ao vivo: muda a cada palavra escrita e a cada modificador tocado. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CartaoPontos(n: Nota, faixa: Faixa, chips: List<Modificador>, mudarTipo: (Tipo) -> Unit, alternar: (String) -> Unit) =
  Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(LocalKarma.current.cartao(n.tipo))) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Selo(n.tipo, 48.dp)
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
          Text(if (faixa.minimo == faixa.maximo) pontos(faixa.minimo) else "${faixa.minimo} a ${faixa.maximo} pontos",
            style = MaterialTheme.typography.headlineSmall)
          Text(if (faixa.motor == "sorte") "Nenhuma palavra conhecida: sorteio livre na criação."
            else if (faixa.minimo == faixa.maximo) "Valor fixo." else "O valor é sorteado ao criar.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      Escolha("Tipo", Tipo.entries.map { it.slug to it.nome }, n.tipo.slug, tipos = true) { mudarTipo(Tipo.de(it)) }
      if (chips.isNotEmpty()) {
        Text("O que pesa nesta tarefa", style = MaterialTheme.typography.labelLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          chips.forEach { m ->
            val ligado = n.receita.mods.any { it.id == m.id }
            FilterChip(ligado, { alternar(m.id) }, { Text("${m.rotulo} ${efeito(m)}") })
          }
        }
      }
    }
  }

@Composable
private fun Escolha(rotulo: String, opcoes: List<Pair<String, String>>, atual: String, tipos: Boolean = false, escolher: (String) -> Unit) {
  var aberto by remember { mutableStateOf(false) }
  Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
    Text(rotulo, Modifier.weight(1f))
    Box {
      OutlinedButton({ aberto = true }) { Text(opcoes.firstOrNull { it.first == atual }?.second ?: "Escolher") }
      DropdownMenu(aberto, { aberto = false }) {
        opcoes.forEach { (id, nome) ->
          val tipo = if (tipos) Tipo.de(id) else null
          DropdownMenuItem({ Text(nome) }, { aberto = false; escolher(id) }, leadingIcon = tipo?.let { { Selo(it, 28.dp) } })
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PrazoAgora(f: Formulario, mudar: (Formulario) -> Unit) {
  Secao("Prazo")
  FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    listOf("sem" to "Sem prazo", "1h" to "1 hora", "3h" to "3 horas", "hoje" to "Hoje, 23:59", "1d" to "1 dia", "3d" to "3 dias", "data" to "Escolher")
      .forEach { (id, nome) -> FilterChip(f.prazo == id, { mudar(f.copy(prazo = id)) }, { Text(nome) }) }
  }
  if (f.prazo == "data") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    BotaoData(f.dataPrazo) { mudar(f.copy(dataPrazo = it)) }
    BotaoHora(f.horaPrazo) { mudar(f.copy(horaPrazo = it)) }
  }
  Text(if (f.prazo == "sem") "Sem prazo, a tarefa não perde valor. Só gera prejuízo se alguém marcar como perdida."
    else if (f.responsavel != null) "Os pontos caem até zerar no prazo. Se zerar, só quem ficou com a tarefa recebe o valor cheio em karma negativo."
    else "Os pontos caem até zerar no prazo. Se zerar, todos do grupo recebem o valor cheio em karma negativo.",
    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Repetir(f: Formulario, zona: ZoneId, mudar: (Formulario) -> Unit) {
  if (f.quando == 2) {
    Escolha("Repete", listOf("diaria" to "Todo dia", "semanal" to "Toda semana", "mensal" to "Todo mês"), f.frequencia) { mudar(f.copy(frequencia = it)) }
    if (f.frequencia == "semanal") FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      DIAS.forEachIndexed { i, d ->
        val n = i + 1
        FilterChip(n in f.dias, { mudar(f.copy(dias = if (n in f.dias) f.dias - n else (f.dias + n).sorted())) }, { Text(d) })
      }
    }
    if (f.frequencia == "mensal") Escolha("Dia do mês", (1..31).map { "$it" to "dia $it" }, "${f.diaDoMes}") { mudar(f.copy(diaDoMes = it.toInt())) }
  } else {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text("Dia", Modifier.weight(1f))
      BotaoData(f.inicio) { mudar(f.copy(inicio = it)) }
    }
  }
  Secao("Começa")
  FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
    listOf("08:00" to "Manhã, 8h", "13:00" to "Tarde, 13h", "19:00" to "Noite, 19h")
      .forEach { (h, nome) -> FilterChip(f.hora == h, { mudar(f.copy(hora = h)) }, { Text(nome) }) }
    BotaoHora(f.hora) { mudar(f.copy(hora = it)) }
  }
  Secao("Termina")
  FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    listOf("hora" to "No mesmo dia", "duracao" to "Horas depois", "sem_prazo" to "Sem prazo")
      .forEach { (id, nome) -> FilterChip(f.fim == id, { mudar(f.copy(fim = id)) }, { Text(nome) }) }
  }
  when (f.fim) {
    "hora" -> Row(verticalAlignment = Alignment.CenterVertically) {
      Text("Até", Modifier.weight(1f))
      BotaoHora(f.horaFim) { mudar(f.copy(horaFim = it)) }
    }
    "duracao" -> Escolha("Duração do prazo", listOf(1, 2, 3, 4, 6, 8, 12, 24, 48, 72, 168).map { "$it" to if (it < 48) "$it h" else "${it / 24} dias" },
      "${f.horas}") { mudar(f.copy(horas = it.toInt())) }
  }
  if (f.quando == 2) {
    val ate = f.ate
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Text("Data final", Modifier.weight(1f))
      if (ate == null) TextButton({ mudar(f.copy(ate = LocalDate.parse(f.inicio).plusMonths(1).toString())) }) { Text("Sem data final") }
      else {
        BotaoData(ate) { mudar(f.copy(ate = it)) }
        TextButton({ mudar(f.copy(ate = null)) }) { Text("Tirar") }
      }
    }
  }
  Text("A tarefa nasce sozinha no horário e avisa todos do grupo. Ocorrências de hoje que já começaram ficam para a próxima.",
    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BotaoData(iso: String, escolher: (String) -> Unit) {
  var aberto by remember { mutableStateOf(false) }
  OutlinedButton({ aberto = true }) { Text(diaPorExtenso(LocalDate.parse(iso), LocalDate.now())) }
  if (aberto) {
    // O seletor do Material trabalha em UTC.
    val estado = rememberDatePickerState(LocalDate.parse(iso).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    DatePickerDialog({ aberto = false }, confirmButton = {
      TextButton({
        estado.selectedDateMillis?.let { escolher(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()) }
        aberto = false
      }) { Text("Escolher") }
    }, dismissButton = { TextButton({ aberto = false }) { Text("Voltar") } }) { DatePicker(estado) }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BotaoHora(valor: String, escolher: (String) -> Unit) {
  var aberto by remember { mutableStateOf(false) }
  OutlinedButton({ aberto = true }) { Text(valor) }
  if (aberto) {
    val (h, m) = valor.split(":").map { it.toInt() }
    val estado = rememberTimePickerState(h, m, is24Hour = true)
    AlertDialog({ aberto = false }, confirmButton = {
      TextButton({ escolher("%02d:%02d".format(estado.hour, estado.minute)); aberto = false }) { Text("Escolher") }
    }, dismissButton = { TextButton({ aberto = false }) { Text("Voltar") } }, text = { Column(Modifier.verticalScroll(rememberScrollState())) { TimePicker(estado) } })
  }
}
