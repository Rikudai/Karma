package com.rikudai.karma.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rikudai.karma.dados.Conclusao
import com.rikudai.karma.dados.Evento
import com.rikudai.karma.dados.Painel
import com.rikudai.karma.dados.Proxima
import com.rikudai.karma.dados.Realizada
import com.rikudai.karma.dados.Repeticao
import com.rikudai.karma.dados.Tarefa
import com.rikudai.karma.dados.mensagemDe
import com.rikudai.karma.dados.semInternet
import com.rikudai.karma.dominio.comSinal
import com.rikudai.karma.grafo
import com.rikudai.karma.ia.Avaliacao
import com.rikudai.karma.ia.EstadoModelo
import com.rikudai.karma.ia.EstadoNano
import io.github.jan.supabase.auth.status.SessionStatus
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class Sessao { ABRINDO, FORA, DENTRO }

data class Estado(
  val sessao: Sessao = Sessao.ABRINDO,
  val painel: Painel? = null,
  val erro: String? = null,
  val semInternet: Boolean = false,
  val ocupado: Boolean = false,
  val realizadas: List<Realizada>? = null,
  val erroRealizadas: String? = null,
  val extrato: List<Evento>? = null,
  val proximas: Map<String, List<Proxima>> = emptyMap(),
  val modelo: EstadoModelo = EstadoModelo.Ausente,
  val nano: EstadoNano = EstadoNano.INCOMPATIVEL,
)

class AppVM(app: Application) : AndroidViewModel(app) {
  private val g = app.grafo
  private val _estado = MutableStateFlow(Estado())
  val estado = _estado.asStateFlow()
  private val _recados = Channel<String>(Channel.BUFFERED)
  val recados = _recados.receiveAsFlow()

  init {
    viewModelScope.launch {
      g.repo.sessao.collect { s ->
        when (s) {
          is SessionStatus.Authenticated -> abrir()
          is SessionStatus.NotAuthenticated -> fechar()
          // Sem rede para renovar: segue com o que está em cache.
          is SessionStatus.RefreshFailure -> if (g.repo.eu != null) abrir() else abrirDoCache()
          SessionStatus.Initializing -> Unit
        }
      }
    }
  }

  private suspend fun abrir() {
    val eu = g.repo.eu ?: return
    if (_estado.value.painel?.eu == eu) {
      _estado.update { it.copy(sessao = Sessao.DENTRO) }
      return
    }
    _estado.update { Estado(sessao = Sessao.DENTRO, painel = g.cache.ler(eu)) }
    atualizar()
  }

  private suspend fun abrirDoCache() {
    if (_estado.value.sessao == Sessao.DENTRO) return
    val p = g.cache.ultima()?.let { g.cache.ler(it) }
    _estado.value = Estado(sessao = Sessao.DENTRO, painel = p, semInternet = true,
      erro = if (p == null) "Sem internet para renovar a sua sessão." else null)
  }

  private suspend fun fechar() {
    g.cache.limpar()
    g.avisos.limpar()
    _estado.value = Estado(sessao = Sessao.FORA)
  }

  /** Enquanto a tela está visível: lê os avisos e o painel a cada 20 s. */
  suspend fun acompanhar() {
    while (true) {
      if (_estado.value.sessao == Sessao.DENTRO) {
        atualizar()
        runCatching { g.avisos.buscar() }.onFailure { if (it is CancellationException) throw it }
        // Download que terminou fora dos Ajustes: confere e passa a usar.
        if (g.modelo.pendente) viewModelScope.launch { lerModelo() }
      }
      delay(20_000)
    }
  }

  suspend fun atualizar() {
    val eu = g.repo.eu ?: return
    try {
      val p = g.repo.painel(eu)
      if (g.repo.eu != eu) return
      _estado.update { it.copy(painel = p, erro = null, semInternet = false) }
      g.cache.gravar(p) { g.repo.eu == eu }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Throwable) {
      _estado.update { it.copy(semInternet = semInternet(e), erro = if (it.painel == null) mensagemDe(e) else null) }
    }
  }

  fun tentarDeNovo() = viewModelScope.launch {
    if (g.repo.eu == null) {
      _recados.send("Ainda sem internet. Se preferir, saia da conta.")
      return@launch
    }
    _estado.update { it.copy(erro = null) }
    atualizar()
  }

  fun entrar(email: String, senha: String) = agir { g.repo.entrar(email, senha) }
  fun sair() = agir { g.repo.sair() }

  fun criarGrupo(nome: String, depois: () -> Unit = {}) = agir(depois) { g.repo.criarGrupo(nome) }
  fun criarLista(grupo: String, nome: String) = agir { g.repo.criarLista(grupo, nome) }
  fun convidar(grupo: String, email: String, depois: () -> Unit = {}) = agir(depois) {
    g.repo.convidar(grupo, email)
    _recados.send("Convite criado. A pessoa aceita ao abrir o Karma com esse e-mail.")
  }
  fun aceitar(id: String) = agir { g.repo.aceitar(id) }
  fun recusar(id: String) = agir { g.repo.recusar(id) }
  fun sairDoGrupo(id: String, depois: () -> Unit) = agir(depois) { g.repo.sairDoGrupo(id) }
  fun excluirGrupo(id: String, depois: () -> Unit) = agir(depois) { g.repo.excluirGrupo(id) }
  fun remover(grupo: String, pessoa: String) = agir { g.repo.remover(grupo, pessoa) }

  fun concluir(t: Tarefa) = agir {
    val antes = _estado.value.painel?.let { it.saldo(it.eu).categoria }
    val c = g.repo.concluir(t.id)
    g.avisos.tirarDaBarra(t.id)
    _estado.update { e -> e.copy(painel = e.painel?.let { p -> p.copy(tarefas = p.tarefas.filter { it.id != t.id }) }, realizadas = null, extrato = null) }
    _recados.send(recadoDe(c, antes?.slug))
  }

  fun cancelar(t: Tarefa) = agir { g.repo.cancelar(t.id); g.avisos.tirarDaBarra(t.id) }

  fun criarTarefa(lista: String, titulo: String, a: Avaliacao, prazo: Instant?, depois: () -> Unit) =
    agir(depois) { g.repo.criarTarefa(lista, titulo, a, prazo) }

  fun agendar(lista: String, titulo: String, a: Avaliacao, r: Repeticao, depois: () -> Unit) =
    agir(depois) { g.repo.agendar(lista, titulo, a, r) }

  fun editarAgenda(id: String, titulo: String, a: Avaliacao, r: Repeticao, depois: () -> Unit) =
    agir(depois) { g.repo.editarAgenda(id, titulo, a, r) }

  fun pausar(id: String, pausar: Boolean, grupo: String) = agir { g.repo.pausarAgenda(id, pausar); lerProximas(grupo) }
  fun pular(id: String, grupo: String) = agir { g.repo.pularProxima(id); lerProximas(grupo) }
  fun excluirAgenda(id: String, grupo: String) = agir { g.repo.excluirAgenda(id); lerProximas(grupo) }

  fun usarTitulo(slug: String?, alt: Boolean) = agir { g.repo.usarTitulo(slug, alt) }
  fun salvarPerfil(nome: String, tz: String, de: String, ate: String) = agir {
    g.repo.salvarPerfil(nome, tz, de, ate)
    _recados.send("Perfil salvo.")
  }

  fun carregarRealizadas() = viewModelScope.launch {
    val eu = g.repo.eu
    _estado.update { it.copy(erroRealizadas = null) }
    try {
      val r = g.repo.realizadas()
      if (g.repo.eu == eu) _estado.update { it.copy(realizadas = r) }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Throwable) {
      _estado.update { it.copy(erroRealizadas = mensagemDe(e)) }
    }
  }
  fun carregarExtrato() = ler {
    val eu = g.repo.eu
    val r = g.repo.extrato()
    if (g.repo.eu == eu) _estado.update { it.copy(extrato = r) }
  }
  fun carregarProximas(grupo: String) = ler { lerProximas(grupo) }
  private suspend fun lerProximas(grupo: String) {
    val eu = g.repo.eu
    val r = g.repo.proximas(grupo)
    if (g.repo.eu == eu) _estado.update { it.copy(proximas = it.proximas + (grupo to r)) }
  }

  suspend fun avaliar(titulo: String) = g.avaliador.avaliar(titulo)
  fun prepararIa() = g.gemma.preparar()
  fun soltarIa() = g.gemma.soltar()

  suspend fun acompanharModelo() {
    while (true) {
      lerModelo()
      val n = g.nano.estado()
      _estado.update { it.copy(nano = n) }
      delay(if (_estado.value.modelo is EstadoModelo.Baixando) 1_000 else 4_000)
    }
  }
  fun baixarModelo(soWifi: Boolean) = viewModelScope.launch(Dispatchers.IO) {
    try {
      g.modelo.baixar(soWifi)
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      _recados.send("Este aparelho não conseguiu iniciar o download.")
    }
    lerModelo()
  }
  fun apagarModelo() = viewModelScope.launch(Dispatchers.IO) {
    g.gemma.fecharAgora() // o arquivo não pode sumir com o motor nativo lendo
    g.modelo.apagar()
    lerModelo()
  }
  fun baixarNano() = viewModelScope.launch { if (!g.nano.baixar()) _recados.send("O Android não conseguiu ativar o Gemini Nano agora.") }
  private suspend fun lerModelo() {
    val m = g.modelo.estado { _estado.update { it.copy(modelo = EstadoModelo.Conferindo) } }
    _estado.update { it.copy(modelo = m) }
  }

  private fun ler(bloco: suspend () -> Unit) = viewModelScope.launch {
    try { bloco() } catch (e: CancellationException) { throw e } catch (e: Throwable) { _recados.send(mensagemDe(e)) }
  }

  /** Uma ação por vez: evita toque duplo criar duas tarefas. */
  private fun agir(depois: () -> Unit = {}, bloco: suspend () -> Unit) {
    if (_estado.value.ocupado) return
    _estado.update { it.copy(ocupado = true) }
    viewModelScope.launch {
      try {
        bloco()
        depois()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Throwable) {
        _recados.send(mensagemDe(e))
      } finally {
        _estado.update { it.copy(ocupado = false) }
      }
      atualizar()
    }
  }

  private fun recadoDe(c: Conclusao, antes: String?): String = buildString {
    append("+${c.awarded} pontos. Saldo ${comSinal(c.positive - c.negative)}.")
    if (antes != null && antes != c.category) append(" Agora você é ${com.rikudai.karma.dominio.Categoria.de(c.category).nome}!")
    if (c.titulos.isNotEmpty()) append(" Título novo desbloqueado!")
  }
}
