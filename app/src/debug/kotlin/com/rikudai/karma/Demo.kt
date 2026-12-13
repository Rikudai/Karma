package com.rikudai.karma

import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import com.rikudai.karma.avisos.Periodo
import com.rikudai.karma.avisos.TipoAviso
import com.rikudai.karma.dados.Afetado
import com.rikudai.karma.dados.Agenda
import com.rikudai.karma.dados.Convite
import com.rikudai.karma.dados.Evento
import com.rikudai.karma.dados.Grupo
import com.rikudai.karma.dados.ItemHistorico
import com.rikudai.karma.dados.Lista
import com.rikudai.karma.dados.Membro
import com.rikudai.karma.dados.Painel
import com.rikudai.karma.dados.Perfil
import com.rikudai.karma.dados.Proxima
import com.rikudai.karma.dados.Realizada
import com.rikudai.karma.dados.Repeticao
import com.rikudai.karma.dados.Saldo
import com.rikudai.karma.dados.Tarefa
import com.rikudai.karma.dados.ProgressoTitulo
import com.rikudai.karma.dados.Titulo
import com.rikudai.karma.dados.TituloGanho
import com.rikudai.karma.dados.VersaoFoto
import com.rikudai.karma.dominio.Regras
import com.rikudai.karma.dados.LinhaPlacar
import com.rikudai.karma.dados.Nota
import com.rikudai.karma.dados.Temporada
import com.rikudai.karma.palavras.Detector
import com.rikudai.karma.ui.Acoes
import com.rikudai.karma.ui.Ajustes
import com.rikudai.karma.ui.Estado
import com.rikudai.karma.ui.LocalFotos
import com.rikudai.karma.ui.NovaTarefa
import com.rikudai.karma.ui.Principal
import com.rikudai.karma.ui.Sessao
import com.rikudai.karma.ui.TelaDeRealizadas
import com.rikudai.karma.ui.partes
import com.rikudai.karma.ui.criada
import com.rikudai.karma.ui.prejuizo
import java.time.Instant
import java.time.LocalTime
import java.util.UUID
import kotlinx.coroutines.launch

/** Dados inventados para ver o app sem celular, sem internet e sem conta. Só existe na versão de depuração. */
object Amostra {
  private fun daqui(min: Long) = Instant.now().plusSeconds(min * 60).toString()
  val grupo = Grupo("g", "Nossa casa", "a")
  val convite = Convite("c", "Vizinhos", "Clara")

  fun painel() = Painel(
    eu = "a", grupos = listOf(grupo, Grupo("f", "Família Souza", "c")),
    membros = listOf(Membro("g", "a"), Membro("g", "b"), Membro("f", "a"), Membro("f", "c")),
    perfis = listOf(Perfil("a", "Marina", titulo = "mestre_limpeza"), Perfil("b", "Beto", titulo = "socio_sofa"), Perfil("c", "Clara")),
    saldos = listOf(Saldo("a", 1260.0, 130.0, "profissional"), Saldo("b", 40.0, 190.0, "amador"), Saldo("c", 420.0, 20.0, "gente_boa")),
    listas = listOf(Lista("l", "g", "Casa"), Lista("m", "g", "Mercado"), Lista("n", "f", "Geral")),
    tarefas = listOf(
      Tarefa("1", "l", "g", "b", "Lavar a louça do jantar", "cozinha", 20, "litert", daqui(-100), daqui(80), responsavel = "a"),
      Tarefa("2", "l", "g", "a", "Tirar o lixo", "limpeza", 6, "litert", daqui(-700), daqui(40), agenda = "s", responsavel = "b"),
      Tarefa("3", "m", "g", "a", "Compras do mês", "compras", 45, "palavras", daqui(-300), daqui(4200), minimo = 40, maximo = 70, multiplicador = 2.0),
      Tarefa("4", "l", "g", "b", "Levar a Nina ao veterinário", "animais", 34, "litert", daqui(-60), daqui(2900), responsavel = "b"),
      Tarefa("5", "l", "g", "a", "Trocar a lâmpada do quarto", "manutencao", 12, "regras", daqui(-5)),
      Tarefa("6", "l", "g", "b", "Pagar o condomínio", "financas", 6, "litert", daqui(-90), responsavel = "a"),
      Tarefa("7", "l", "g", "b", "Estender as roupas no varal", "lavanderia", 11, "litert", daqui(-200)),
      Tarefa("8", "l", "g", "a", "Organizar a despensa", "organizacao", 20, "palavras", daqui(-200), minimo = 20, maximo = 45, oculta = true),
      Tarefa("10", "l", "g", null, "Lavar a louça", "cozinha", 18, "palavras", daqui(-120), daqui(600), minimo = 12, maximo = 25, origin = "bonus"),
      Tarefa("9", "n", "f", "c", "Ligar para a vó", "familia", 11, "litert", daqui(-30))),
    agendas = listOf(
      Agenda("s", "l", "g", "a", "Tirar o lixo", "limpeza", 1, 1, 3, 6, "litert", "semanal", listOf(2), null, "2026-11-30", null,
        "08:00:00", "hora", "23:59:00", responsavel = "b"),
      Agenda("t", "l", "g", "b", "Estudar inglês", "estudo", 3, 4, 2, 39, "litert", "diaria", null, null, "2026-11-30", null,
        "19:00:00", "duracao", null, 3, paused = true)),
    titulos = listOf(Titulo("mestre_limpeza", "Mestre da limpeza", null, "tipo", "limpeza", 11, 1),
      Titulo("chef_casa", "Chef da casa", null, "tipo", "cozinha", 11, 2),
      Titulo("varal", "Rei do varal", "Rainha do varal", "tipo", "lavanderia", 11, 3),
      Titulo("maratonista", "Maratonista", null, "dia", null, 5, 14),
      Titulo("refem_louca", "Refém da louça", null, "tipo", "cozinha", 30, 30, "zoeiro", "30 tarefas de cozinha"),
      Titulo("socio_sofa", "Sócio do sofá", "Sócia do sofá", "perdas", null, 5, 36, "zoeiro", "Levar prejuízo em 5 tarefas"),
      Titulo("coruja", "Coruja da faxina", null, "madrugada", null, 3, 25, "zoeiro", "3 tarefas entre meia-noite e 5h"),
      Titulo("fenix", "Fênix", null, "fenix", null, 1, 48, "lendario", "De Desleixado a Profissional"),
      Titulo("divindade", "Divindade do lar", null, "pontos_total", null, 50000, 50, "lendario", "50000 pontos ganhos no total")),
    ganhos = listOf(TituloGanho("a", "mestre_limpeza"), TituloGanho("a", "varal"), TituloGanho("a", "coruja"), TituloGanho("a", "fenix"),
      TituloGanho("b", "socio_sofa")),
    progresso = listOf(ProgressoTitulo("mestre_limpeza", 11, 11), ProgressoTitulo("chef_casa", 8, 11), ProgressoTitulo("varal", 11, 11),
      ProgressoTitulo("maratonista", 2, 5), ProgressoTitulo("refem_louca", 21, 30), ProgressoTitulo("socio_sofa", 1, 5),
      ProgressoTitulo("coruja", 3, 3), ProgressoTitulo("fenix", 1, 1), ProgressoTitulo("divindade", 6380, 50000)),
    fotos = listOf(VersaoFoto("b", daqui(0))),
    temporadas = mapOf("g" to Temporada("2026-12-01", "2026-12-01T03:00:00Z", "2027-01-01T03:00:00Z",
      listOf(LinhaPlacar("a", 320.0, 40.0), LinhaPlacar("b", 30.0, 90.0)))))

  /** Um retrato desenhado, para ver como a foto aparece. */
  fun foto(): ImageBitmap = ImageBitmap(96, 96).also { img ->
    val c = Canvas(img)
    fun cor(x: Long) = Paint().apply { color = Color(x); isAntiAlias = true }
    c.drawRect(Rect(0f, 0f, 96f, 96f), cor(0xFF2F5F58))
    c.drawCircle(Offset(48f, 104f), 40f, cor(0xFFF2CF63))
    c.drawCircle(Offset(48f, 42f), 20f, cor(0xFFE0B08C))
    c.drawArc(Rect(27f, 18f, 69f, 58f), 180f, 180f, true, cor(0xFF3A2A20))
  }

  fun estado() = Estado(sessao = Sessao.DENTRO, painel = painel(), fotos = mapOf("b" to foto()), grupoPadrao = "g",
    extrato = listOf(Evento(1, "conclusao", 20.0, -6.5, daqui(-60)), Evento(2, "perda", 0.0, 45.0, daqui(-900))),
    realizadas = listOf(Realizada("1", "a", "g", "Varrer a sala", "limpeza", 11, 11, daqui(-30), "t1"),
      Realizada("2", "b", "g", "Fazer o almoço", "cozinha", 45, 40, daqui(-1600), "t3")),
    historico = listOf(
      ItemHistorico("t1", "g", "Varrer a sala", "limpeza", "concluida", daqui(-30), pessoas = listOf(Afetado("a", 11, listOf("mestre_limpeza")))),
      ItemHistorico("t2", "g", "Regar as plantas", "animais", "perdida", daqui(-200),
        pessoas = listOf(Afetado("a", 8), Afetado("b", 8, listOf("socio_sofa")))),
      ItemHistorico("t3", "g", "Fazer o almoço", "cozinha", "concluida", daqui(-1600), pessoas = listOf(Afetado("b", 40)))),
    proximas = mapOf("g" to listOf(Proxima("s", "Tirar o lixo", 6, daqui(2000), daqui(2900)))))
}

/** As mesmas telas do app sobre dados em memória: dá para clicar em tudo. */
class AcoesDemo(inicio: Estado = Amostra.estado(), private val recado: (String) -> Unit = {},
  private val dicionario: () -> Detector = { error("A demonstração precisa do dicionário do app.") }) : Acoes {
  var e by mutableStateOf(inicio)
    private set
  private fun painel(f: (Painel) -> Painel) { e = e.copy(painel = e.painel?.let(f)) }
  private fun novo() = UUID.randomUUID().toString()
  private fun tirar(t: Tarefa) = painel { p -> p.copy(tarefas = p.tarefas.filter { it.id != t.id }) }
  private fun mudarSaldo(quem: String, pos: Double, neg: Double) = painel { p ->
    val s = p.saldo(quem).let { it.copy(positive = it.positive + pos, negative = it.negative + neg) }
    p.copy(saldos = p.saldos.filter { it.pessoa != quem } + s.copy(category = Regras.categoria(s.total, s.categoria).slug))
  }

  override fun criarGrupo(nome: String, depois: (String) -> Unit) {
    val id = novo()
    painel { it.copy(grupos = it.grupos + Grupo(id, nome, it.eu), membros = it.membros + Membro(id, it.eu), listas = it.listas + Lista(novo(), id, "Geral")) }
    depois(id)
  }
  override fun definirGrupoPadrao(id: String) { e = e.copy(grupoPadrao = id); recado("Grupo padrão trocado.") }
  override fun criarLista(grupo: String, nome: String) = painel { it.copy(listas = it.listas + Lista(novo(), grupo, nome)) }
  override fun convidar(grupo: String, email: String, depois: () -> Unit) { depois(); recado("Convite criado.") }
  override fun aceitar(id: String) = painel { it.copy(convites = emptyList()) }
  override fun recusar(id: String) = painel { it.copy(convites = emptyList()) }
  override fun sairDoGrupo(id: String) = painel { p -> p.copy(grupos = p.grupos.filter { it.id != id }) }
  override fun excluirGrupo(id: String) = sairDoGrupo(id)
  override fun renomearGrupo(id: String, nome: String, depois: () -> Unit) {
    painel { p -> p.copy(grupos = p.grupos.map { if (it.id == id) it.copy(name = nome) else it }) }
    depois()
  }
  override fun remover(grupo: String, pessoa: String) = painel { it.copy(membros = it.membros - Membro(grupo, pessoa)) }

  override fun concluir(t: Tarefa, pessoas: List<String>) {
    val p = e.painel ?: return
    val v = p.valor(t, Instant.now())
    tirar(t)
    pessoas.forEach { mudarSaldo(it, Regras.parte(v, pessoas.size), 0.0) }
    recado(partes(v, pessoas, p))
  }
  override fun perder(t: Tarefa) {
    val p = e.painel ?: return
    tirar(t)
    val quem = t.responsavel?.let(::listOf) ?: p.membrosDe(t.grupo).map { it.id }
    quem.forEach { mudarSaldo(it, 0.0, Regras.parte(t.points, quem.size)) }
    recado("Tarefa perdida: ${prejuizo(t, p)}.")
  }
  override fun cancelar(t: Tarefa) = tirar(t)
  override fun dispensar(t: Tarefa) = tirar(t)
  override fun definirSugestoes(grupo: String, ligado: Boolean) =
    painel { p -> p.copy(grupos = p.grupos.map { if (it.id == grupo) it.copy(suggestions = ligado) else it }) }
  override fun revelacaoVista(tarefa: String) { e = e.copy(revelar = null) }
  private val detectorDemo by lazy { dicionario() }
  override fun detector() = detectorDemo
  private fun sorteio(a: Nota) = detector().faixa(a.receita).let { f -> (f.minimo..f.maximo).random() to f }
  override fun atribuir(t: Tarefa, pessoa: String?) =
    painel { p -> p.copy(tarefas = p.tarefas.map { if (it.id == t.id) it.copy(responsavel = pessoa) else it }) }
  override fun criarTarefa(lista: String, titulo: String, a: Nota, prazo: Instant?, responsavel: String?, depois: () -> Unit) {
    val (pontos, f) = sorteio(a)
    val p0 = e.painel ?: return
    val t = Tarefa(novo(), lista, p0.listas.first { it.id == lista }.grupo, p0.eu, titulo, a.tipo.slug, pontos, f.motor,
      Instant.now().toString(), prazo?.toString(), responsavel = responsavel, minimo = f.minimo, maximo = f.maximo)
    painel { p -> p.copy(tarefas = p.tarefas + t) }
    recado(criada(t))
    depois()
  }
  override fun agendar(lista: String, titulo: String, a: Nota, r: Repeticao, responsavel: String?, depois: () -> Unit) {
    val f = sorteio(a).second
    painel { p ->
      p.copy(agendas = p.agendas + Agenda(novo(), lista, p.listas.first { it.id == lista }.grupo, p.eu, titulo, a.tipo.slug, 3, 3,
        3, f.minimo, f.motor, r.tipo, r.dias, r.diaDoMes, r.inicio, r.ate, r.hora, r.fim, r.horaFim, r.horas, responsavel = responsavel,
        words = a.receita, minimo = f.minimo, maximo = f.maximo))
    }
    depois()
  }
  override fun editarAgenda(id: String, titulo: String, a: Nota, r: Repeticao, responsavel: String?, depois: () -> Unit) {
    val f = sorteio(a).second
    painel { p ->
      p.copy(agendas = p.agendas.map {
        if (it.id != id) it else it.copy(title = titulo, type = a.tipo.slug, points = f.minimo, engine = f.motor, words = a.receita,
          minimo = f.minimo, maximo = f.maximo, repeat = r.tipo, weekdays = r.dias, diaDoMes = r.diaDoMes, inicio = r.inicio, ate = r.ate,
          hora = r.hora, fim = r.fim, horaFim = r.horaFim, horas = r.horas, responsavel = responsavel)
      })
    }
    depois()
  }
  override fun pausar(id: String, pausar: Boolean, grupo: String) =
    painel { p -> p.copy(agendas = p.agendas.map { if (it.id == id) it.copy(paused = pausar) else it }) }
  override fun pular(id: String, grupo: String) = recado("A próxima ocorrência será pulada.")
  override fun excluirAgenda(id: String, grupo: String) = painel { p -> p.copy(agendas = p.agendas.filter { it.id != id }) }
  override fun carregarProximas(grupo: String) = Unit

  override fun usarTitulo(slug: String?, alt: Boolean) =
    painel { p -> p.copy(perfis = p.perfis.map { if (it.id == p.eu) it.copy(titulo = slug, tituloAlt = alt) else it }) }
  override fun salvarPerfil(nome: String, tz: String, de: String, ate: String, depois: () -> Unit) {
    painel { p -> p.copy(perfis = p.perfis.map { if (it.id == p.eu) it.copy(name = nome) else it }) }
    depois()
  }
  override fun definirAviso(t: TipoAviso, ligado: Boolean) { e = e.copy(avisos = e.avisos.copy(ligados = e.avisos.ligados.let { if (ligado) it + t else it - t })) }
  override fun definirHora(q: Periodo, hora: LocalTime) { e = e.copy(avisos = e.avisos.copy(horas = e.avisos.horas + (q to hora))) }
  override fun procurarAtualizacao() = recado("Na demonstração não há atualização.")
  override fun tarefaAberta() { e = e.copy(abrirTarefa = null) }
  override fun fecharNovidades() { e = e.copy(novidades = emptyList()) }
  override fun trocarFoto(uri: Uri) = recado("Na demonstração a foto não muda.")
  override fun tirarFoto() = Unit
  override fun carregarRealizadas() = Unit
  override fun carregarExtrato() = Unit
  override fun sair() = recado("Na demonstração não há conta para sair.")
}

@Composable
fun AppDemo(inicio: Estado? = null) {
  var tela by remember { mutableStateOf("inicio") }
  var alvo by remember { mutableStateOf("" to (null as String?)) }
  val barra = remember { SnackbarHostState() }
  val escopo = rememberCoroutineScope()
  val contexto = androidx.compose.ui.platform.LocalContext.current
  val vm = remember {
    AcoesDemo(inicio ?: Amostra.estado(), { escopo.launch { barra.currentSnackbarData?.dismiss(); barra.showSnackbar(it) } }) { Detector.doAsset(contexto) }
  }
  val voltar = { tela = "inicio" }
  Surface(Modifier.fillMaxSize()) {
    Box(Modifier.fillMaxSize()) {
      val p = vm.e.painel ?: return@Box
      CompositionLocalProvider(LocalFotos provides vm.e.fotos) {
        when (tela) {
          "inicio" -> Principal(vm.e, p, vm, { alvo = it to null; tela = "tarefa" }, { g, a -> alvo = g to a; tela = "tarefa" },
            { tela = "realizadas" }, { tela = "ajustes" })
          "realizadas" -> TelaDeRealizadas(vm.e, p, vm, voltar)
          "ajustes" -> Ajustes(vm.e, p, vm, voltar) { tela = "ranking" }
          "ranking" -> com.rikudai.karma.ui.Ranking(p) { tela = "ajustes" }
          else -> p.grupos.firstOrNull { it.id == alvo.first }?.let { g ->
            NovaTarefa(p, g, p.agendas.firstOrNull { it.id == alvo.second }, false, vm, voltar)
          }
        }
      }
      SnackbarHost(barra, Modifier.align(Alignment.BottomCenter))
    }
  }
}
