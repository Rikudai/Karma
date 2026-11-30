package com.rikudai.karma.ui

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.rikudai.karma.BuildConfig
import com.rikudai.karma.avisos.EscolhasAviso
import com.rikudai.karma.avisos.Periodo
import com.rikudai.karma.avisos.Resumo
import com.rikudai.karma.avisos.TipoAviso
import com.rikudai.karma.dados.Atualizacao
import com.rikudai.karma.dados.Atualizador
import com.rikudai.karma.dados.Conclusao
import com.rikudai.karma.dados.CredencialGoogle
import com.rikudai.karma.dados.Evento
import com.rikudai.karma.dados.Fotos
import com.rikudai.karma.dados.LoginGoogle
import com.rikudai.karma.dados.Painel
import com.rikudai.karma.dados.Proxima
import com.rikudai.karma.dados.Realizada
import com.rikudai.karma.dados.Repeticao
import com.rikudai.karma.dados.Tarefa
import com.rikudai.karma.dados.Versao
import com.rikudai.karma.dados.mensagemDe
import com.rikudai.karma.dados.semInternet
import com.rikudai.karma.dominio.Regras
import com.rikudai.karma.dominio.comSinal
import com.rikudai.karma.dominio.decimal
import com.rikudai.karma.grafo
import com.rikudai.karma.ia.Avaliacao
import com.rikudai.karma.ia.EstadoModelo
import com.rikudai.karma.ia.EstadoNano
import io.github.jan.supabase.auth.status.SessionStatus
import java.time.Instant
import java.time.LocalTime
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
  /** O aparelho já respondeu quais IAs oferece. */
  val iaLida: Boolean = false,
  val convidarIa: Boolean = false,
  val grupoPadrao: String? = null,
  val fotos: Map<String, ImageBitmap> = emptyMap(),
  val avisos: EscolhasAviso = EscolhasAviso(),
  /** Tarefa tocada em uma notificação. */
  val abrirTarefa: String? = null,
  val novidades: List<Novidade> = emptyList(),
) {
  /** Só convida quando há algo que a pessoa pode ligar agora e nenhuma IA está pronta ou a caminho. */
  val pedirIa: Boolean get() = iaLida && convidarIa && novidades.isEmpty() && nano != EstadoNano.PRONTO && nano != EstadoNano.BAIXANDO &&
    modelo != EstadoModelo.Pronto && modelo !is EstadoModelo.Baixando && modelo != EstadoModelo.Conferindo &&
    (nano == EstadoNano.BAIXAVEL || modelo == EstadoModelo.Ausente || modelo == EstadoModelo.Falhou)

  /** Grupo que abre: o padrão escolhido ou, sem escolha, o mais antigo. */
  fun grupoInicial(): String? = painel?.let { p -> (p.grupos.firstOrNull { it.id == grupoPadrao } ?: p.grupos.firstOrNull())?.id }
}

class AppVM(app: Application) : AndroidViewModel(app), Acoes {
  private val g = app.grafo
  private val _estado = MutableStateFlow(Estado())
  val estado = _estado.asStateFlow()
  private var tentouFotoGoogle = false
  private var tarefaPedida: String? = null
  private var novidades = novidadesNaAbertura()

  private val _atualizacao = MutableStateFlow<Atualizacao?>(null)
  /** Vale também na tela de entrada, por isso fica fora do Estado da conta. */
  val atualizacao = _atualizacao.asStateFlow()
  private var baixa: Job? = null
  private var ultimaProcura = 0L
  private var adiada: String? = null
  private val _recados = Channel<String>(Channel.BUFFERED)
  val recados = _recados.receiveAsFlow()

  init {
    viewModelScope.launch {
      Atualizador.resultado.collect { r ->
        if (r != null) _atualizacao.update { a -> a?.let { Atualizacao.Falhou(it.versao, r) } }
      }
    }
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
    _estado.value = dentro(eu, g.cache.ler(eu))
    prepararEntrada()
    atualizar()
  }

  private fun dentro(eu: String?, p: Painel?) = Estado(sessao = Sessao.DENTRO, painel = p,
    grupoPadrao = eu?.let(g.preferencias::grupoPadrao), convidarIa = g.preferencias.convidarIa,
    avisos = g.preferencias.avisos, abrirTarefa = tarefaPedida, novidades = novidades)

  /** Quem instala pela primeira vez não precisa de um resumo do que mudou. */
  private fun novidadesNaAbertura(): List<Novidade> {
    val vista = g.preferencias.versaoVista
    if (vista >= BuildConfig.VERSION_CODE) return emptyList()
    val app = getApplication<Application>()
    val i = app.packageManager.getPackageInfo(app.packageName, 0)
    val lista = if (vista == 0 && i.firstInstallTime == i.lastUpdateTime) emptyList() else novidadesDesde(vista)
    if (lista.isEmpty()) g.preferencias.versaoVista = BuildConfig.VERSION_CODE
    return lista
  }
  override fun fecharNovidades() {
    g.preferencias.versaoVista = BuildConfig.VERSION_CODE
    novidades = emptyList()
    _estado.update { it.copy(novidades = emptyList()) }
  }

  fun abrirTarefa(id: String) {
    tarefaPedida = id
    _estado.update { it.copy(abrirTarefa = id) }
    // A tarefa pode ser mais nova que a última leitura.
    viewModelScope.launch { atualizar() }
  }
  override fun tarefaAberta() {
    tarefaPedida = null
    _estado.update { it.copy(abrirTarefa = null) }
  }

  override fun definirAviso(t: TipoAviso, ligado: Boolean) {
    g.preferencias.definirAviso(t, ligado)
    avisosMudaram()
  }
  override fun definirHora(q: Periodo, hora: LocalTime) {
    g.preferencias.definirHora(q, hora)
    avisosMudaram()
  }
  private fun avisosMudaram() {
    val e = g.preferencias.avisos
    _estado.update { it.copy(avisos = e) }
    Resumo.agendar(getApplication(), e)
  }

  /** Ao abrir ou voltar ao app, no máximo a cada 15 minutos. Sem rede, fica para a próxima. */
  fun conferirVersao() {
    if (!BuildConfig.ATUALIZA) return
    val a = _atualizacao.value
    if (a is Atualizacao.Permitir && g.atualizador.podeInstalar()) _atualizacao.value = Atualizacao.Disponivel(a.versao)
    if (a != null || SystemClock.elapsedRealtime() - ultimaProcura < 15 * 60_000 && ultimaProcura > 0) return
    ultimaProcura = SystemClock.elapsedRealtime()
    lancar {
      try {
        oferecer(g.atualizador.procurar()?.takeIf { it.numero != adiada })
      } catch (e: CancellationException) {
        throw e
      } catch (_: Throwable) {
        ultimaProcura = 0
      }
    }
  }
  private fun oferecer(v: Versao?) {
    if (v != null && _atualizacao.value == null) _atualizacao.value = Atualizacao.Disponivel(v)
  }
  override fun procurarAtualizacao() = lancar {
    try {
      val v = g.atualizador.procurar()
      if (v == null) _recados.send("Você já tem a versão mais nova.") else oferecer(v)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Throwable) {
      _recados.send(if (semInternet(e)) "Não foi possível falar com o GitHub agora." else "Não foi possível procurar a atualização.")
    }
  }

  fun atualizarApp() {
    val v = _atualizacao.value?.versao ?: return
    if (baixa?.isActive == true) return
    Atualizador.resultado.value = null
    if (!g.atualizador.podeInstalar()) {
      _atualizacao.value = Atualizacao.Permitir(v)
      return
    }
    _atualizacao.value = Atualizacao.Baixando(v, 0)
    baixa = viewModelScope.launch {
      try {
        val apk = g.atualizador.baixar(v) { p -> _atualizacao.update { if (it is Atualizacao.Baixando) Atualizacao.Baixando(v, p) else it } }
        if (!withContext(Dispatchers.IO) { g.atualizador.confere(apk) }) {
          apk.delete()
          _atualizacao.value = Atualizacao.Falhou(v, "O arquivo não é uma versão mais nova e assinada deste app. Nada foi instalado.")
          return@launch
        }
        _atualizacao.value = Atualizacao.Instalando(v)
        g.atualizador.instalar(apk)
      } catch (e: CancellationException) {
        throw e
      } catch (_: Throwable) {
        _atualizacao.value = Atualizacao.Falhou(v, "Não foi possível baixar e conferir a atualização. Nada foi instalado.")
      }
    }
  }
  fun permissaoDeInstalar() = g.atualizador.telaDePermissao()
  fun adiarAtualizacao() {
    baixa?.cancel()
    adiada = _atualizacao.value?.versao?.numero
    _atualizacao.value = null
  }

  /** Ao abrir: descobre as IAs do aparelho, para poder convidar a ligá-las, e mostra as fotos já guardadas. */
  private fun prepararEntrada() {
    viewModelScope.launch {
      lerIa()
      _estado.update { it.copy(iaLida = true) }
    }
    viewModelScope.launch { lerFotos() }
  }

  private suspend fun lerFotos() {
    val p = _estado.value.painel ?: return
    val f = g.fotos.ler(p.fotos) { g.repo.eu == p.eu }
    _estado.update { if (it.painel?.eu == p.eu) it.copy(fotos = f) else it }
  }

  private suspend fun abrirDoCache() {
    if (_estado.value.sessao == Sessao.DENTRO) return
    val p = g.cache.ultima()?.let { g.cache.ler(it) }
    _estado.value = dentro(p?.eu, p).copy(semInternet = true,
      erro = if (p == null) "Sem internet para renovar a sua sessão." else null)
    prepararEntrada()
  }

  private suspend fun fechar() {
    g.cache.limpar()
    g.avisos.limpar()
    tentouFotoGoogle = false
    tarefaPedida = null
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
      val fotosMudaram = _estado.value.let { it.painel?.fotos != p.fotos || it.fotos.keys != p.fotos.map { f -> f.pessoa }.toSet() }
      _estado.update { it.copy(painel = p, erro = null, semInternet = false) }
      g.cache.gravar(p) { g.repo.eu == eu }
      if (fotosMudaram) viewModelScope.launch { lerFotos() }
      if (!tentouFotoGoogle) {
        tentouFotoGoogle = true
        viewModelScope.launch { usarFotoDoGoogle(p) }
      }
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
  fun entrarComGoogle(c: CredencialGoogle) = agir { g.repo.entrarComGoogle(c) }
  fun avisar(texto: String) { _recados.trySend(texto) }
  override fun sair() = agir {
    g.repo.sair()
    LoginGoogle.esquecer(getApplication())
  }

  /** No primeiro acesso com Google, usa a foto da conta. */
  private suspend fun usarFotoDoGoogle(p: Painel) {
    val url = p.perfil(p.eu)?.fotoGoogle ?: return
    if (g.preferencias.fotoGoogleJaUsada(p.eu)) return
    if (p.fotos.none { it.pessoa == p.eu }) {
      val jpeg = LoginGoogle.foto(url) ?: return
      if (g.repo.eu != p.eu) return
      try { g.repo.salvarFoto(jpeg) } catch (e: CancellationException) { throw e } catch (_: Throwable) { return }
      g.preferencias.marcarFotoGoogle(p.eu)
      atualizar()
    } else g.preferencias.marcarFotoGoogle(p.eu)
  }

  override fun criarGrupo(nome: String, depois: (String) -> Unit) {
    var id = ""
    agir({ depois(id) }) { id = g.repo.criarGrupo(nome) }
  }
  override fun definirGrupoPadrao(id: String) {
    val eu = _estado.value.painel?.eu ?: return
    g.preferencias.definirGrupoPadrao(eu, id)
    _estado.update { it.copy(grupoPadrao = id) }
    _estado.value.painel?.grupos?.firstOrNull { it.id == id }?.let { _recados.trySend("O Karma vai abrir em ${it.name}.") }
  }
  override fun criarLista(grupo: String, nome: String) = agir { g.repo.criarLista(grupo, nome) }
  override fun convidar(grupo: String, email: String, depois: () -> Unit) = agir(depois) {
    g.repo.convidar(grupo, email)
    _recados.send("Convite criado. A pessoa aceita ao abrir o Karma com esse e-mail.")
  }
  override fun aceitar(id: String) = agir { g.repo.aceitar(id) }
  override fun recusar(id: String) = agir { g.repo.recusar(id) }
  override fun sairDoGrupo(id: String) = agir { g.repo.sairDoGrupo(id) }
  override fun excluirGrupo(id: String) = agir { g.repo.excluirGrupo(id) }
  override fun renomearGrupo(id: String, nome: String, depois: () -> Unit) = agir(depois) { g.repo.renomearGrupo(id, nome) }
  override fun remover(grupo: String, pessoa: String) = agir { g.repo.remover(grupo, pessoa) }

  override fun concluir(t: Tarefa) = agir {
    val antes = _estado.value.painel?.let { it.saldo(it.eu).categoria }
    val c = g.repo.concluir(t.id)
    g.avisos.tirarDaBarra(t.id)
    _estado.update { e -> e.copy(painel = e.painel?.let { p -> p.copy(tarefas = p.tarefas.filter { it.id != t.id }) }, realizadas = null, extrato = null) }
    _recados.send(recadoDe(c, antes?.slug))
  }

  override fun cancelar(t: Tarefa) = agir { g.repo.cancelar(t.id); g.avisos.tirarDaBarra(t.id) }

  override fun perder(t: Tarefa) = agir {
    val aviso = _estado.value.painel?.let { prejuizo(t, it) }
    g.repo.perder(t.id)
    g.avisos.tirarDaBarra(t.id)
    _estado.update { e -> e.copy(painel = e.painel?.let { p -> p.copy(tarefas = p.tarefas.filter { it.id != t.id }) }, extrato = null) }
    _recados.send(if (aviso == null) "Tarefa perdida." else "Tarefa perdida: $aviso.")
  }

  override fun atribuir(t: Tarefa, pessoa: String?) = agir {
    g.repo.atribuir(t.id, pessoa)
    _estado.update { e ->
      e.copy(painel = e.painel?.let { p -> p.copy(tarefas = p.tarefas.map { if (it.id == t.id) it.copy(responsavel = pessoa) else it }) })
    }
  }

  override fun criarTarefa(lista: String, titulo: String, a: Avaliacao, prazo: Instant?, responsavel: String?, depois: () -> Unit) =
    agir(depois) { g.repo.criarTarefa(lista, titulo, a, prazo, responsavel) }

  override fun agendar(lista: String, titulo: String, a: Avaliacao, r: Repeticao, responsavel: String?, depois: () -> Unit) =
    agir(depois) { g.repo.agendar(lista, titulo, a, r, responsavel) }

  override fun editarAgenda(id: String, titulo: String, a: Avaliacao, r: Repeticao, responsavel: String?, depois: () -> Unit) =
    agir(depois) { g.repo.editarAgenda(id, titulo, a, r, responsavel) }

  override fun pausar(id: String, pausar: Boolean, grupo: String) = agir { g.repo.pausarAgenda(id, pausar); lerProximas(grupo) }
  override fun pular(id: String, grupo: String) = agir { g.repo.pularProxima(id); lerProximas(grupo) }
  override fun excluirAgenda(id: String, grupo: String) = agir { g.repo.excluirAgenda(id); lerProximas(grupo) }

  override fun usarTitulo(slug: String?, alt: Boolean) = agir { g.repo.usarTitulo(slug, alt) }
  override fun salvarPerfil(nome: String, tz: String, de: String, ate: String, depois: () -> Unit) = agir(depois) {
    g.repo.salvarPerfil(nome, tz, de, ate)
    _recados.send("Perfil salvo.")
  }

  override fun trocarFoto(uri: Uri) = agir {
    val jpeg = Fotos.preparar(getApplication<Application>().contentResolver, uri)
    if (jpeg == null) _recados.send("Não foi possível usar essa foto. Tente outra.") else g.repo.salvarFoto(jpeg)
  }
  override fun tirarFoto() = agir { g.repo.salvarFoto(null) }

  override fun carregarRealizadas() = lancar {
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
  override fun carregarExtrato() = ler {
    val eu = g.repo.eu
    val r = g.repo.extrato()
    if (g.repo.eu == eu) _estado.update { it.copy(extrato = r) }
  }
  override fun carregarProximas(grupo: String) = ler { lerProximas(grupo) }
  private suspend fun lerProximas(grupo: String) {
    val eu = g.repo.eu
    val r = g.repo.proximas(grupo)
    if (g.repo.eu == eu) _estado.update { it.copy(proximas = it.proximas + (grupo to r)) }
  }

  override suspend fun avaliar(titulo: String) = g.avaliador.avaliar(titulo)
  override fun prepararIa() = g.gemma.preparar()
  override fun soltarIa() = g.gemma.soltar()

  private suspend fun lerIa() {
    lerModelo()
    val n = g.nano.estado()
    _estado.update { it.copy(nano = n) }
  }
  override fun adiarIa(nuncaMais: Boolean) {
    if (nuncaMais) g.preferencias.convidarIa = false
    _estado.update { it.copy(convidarIa = false) }
  }
  override suspend fun acompanharModelo() {
    while (true) {
      lerIa()
      delay(if (_estado.value.modelo is EstadoModelo.Baixando) 1_000 else 4_000)
    }
  }
  override fun baixarModelo(soWifi: Boolean) = lancar(Dispatchers.IO) {
    try {
      g.modelo.baixar(soWifi)
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      _recados.send("Este aparelho não conseguiu iniciar o download.")
    }
    lerModelo()
  }
  override fun apagarModelo() = lancar(Dispatchers.IO) {
    g.gemma.fecharAgora() // o arquivo não pode sumir com o motor nativo lendo
    g.modelo.apagar()
    lerModelo()
  }
  override fun baixarNano() = lancar {
    _estado.update { it.copy(nano = EstadoNano.BAIXANDO) }
    if (!g.nano.baixar()) _recados.send("O Android não conseguiu ativar o Gemini Nano agora.")
    lerIa()
  }
  private suspend fun lerModelo() {
    val m = g.modelo.estado { _estado.update { it.copy(modelo = EstadoModelo.Conferindo) } }
    _estado.update { it.copy(modelo = m) }
  }

  private fun lancar(onde: CoroutineContext = EmptyCoroutineContext, bloco: suspend () -> Unit) {
    viewModelScope.launch(onde) { bloco() }
  }

  private fun ler(bloco: suspend () -> Unit) = lancar {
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
    if (c.pessoas > 1) append("${pontos(c.total)} divididos: ${decimal(Regras.parte(c.total, c.pessoas))} para cada pessoa. Saldo ${comSinal(c.positive - c.negative)}.")
    else append("+${pontos(c.awarded)}. Saldo ${comSinal(c.positive - c.negative)}.")
    if (antes != null && antes != c.category) append(" Agora você é ${com.rikudai.karma.dominio.Categoria.de(c.category).nome}!")
    val ganhos = c.titulos.mapNotNull { s -> _estado.value.painel?.titulos?.firstOrNull { it.slug == s }?.name }
    if (ganhos.size == 1) append(" Título novo: ${ganhos.first()}!")
    else if (c.titulos.isNotEmpty()) append(" Títulos novos desbloqueados!")
  }
}
