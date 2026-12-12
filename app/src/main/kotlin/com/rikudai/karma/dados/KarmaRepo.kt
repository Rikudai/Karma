package com.rikudai.karma.dados

import com.rikudai.karma.dominio.Tipo
import com.rikudai.karma.palavras.Receita
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.auth.providers.Google
import io.github.jan.supabase.auth.providers.builtin.Email
import io.github.jan.supabase.auth.providers.builtin.IDToken
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Columns
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.postgrest.query.PostgrestQueryBuilder
import java.io.IOException
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Regra de repetição escolhida na tela. Datas ISO, horas HH:mm. */
data class Repeticao(
  val tipo: String,
  val dias: List<Int> = emptyList(),
  val diaDoMes: Int? = null,
  val inicio: String,
  val ate: String? = null,
  val hora: String,
  val fim: String,
  val horaFim: String? = null,
  val horas: Int? = null,
)

/** O que a tela de nova tarefa decidiu: a categoria e as palavras reconhecidas. O servidor calcula e sorteia o valor. */
@kotlinx.serialization.Serializable
data class Nota(val tipo: Tipo, val receita: Receita)

/** Leitura por tabela (RLS filtra), escrita só por função do banco. */
class KarmaRepo(private val sb: SupabaseClient) {
  val sessao get() = sb.auth.sessionStatus
  val eu: String? get() = sb.auth.currentUserOrNull()?.id

  suspend fun entrar(email: String, senha: String) = sb.auth.signInWith(Email) {
    this.email = email.trim()
    password = senha
  }

  suspend fun entrarComGoogle(c: CredencialGoogle) = sb.auth.signInWith(IDToken) {
    idToken = c.token
    provider = Google
    nonce = c.nonce
  }

  /** Sai mesmo sem internet: se o servidor não responder, apaga a sessão deste aparelho. */
  suspend fun sair() {
    try {
      sb.auth.signOut()
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      sb.auth.clearSession()
    }
  }

  suspend fun painel(eu: String): Painel = coroutineScope {
    val grupos = async { tabela("groups").select(Columns.raw("id,name,owner_id,suggestions")) { order("created_at", Order.ASCENDING) }.decodeList<Grupo>() }
    val membros = async { tabela("group_members").select(Columns.raw("group_id,user_id")).decodeList<Membro>() }
    val perfis = async { tabela("profiles").select(Columns.raw(Perfil.COLUNAS)).decodeList<Perfil>() }
    val saldos = async { tabela("karma_balances").select(Columns.raw("user_id,positive,negative,category")).decodeList<Saldo>() }
    val listas = async { tabela("task_lists").select(Columns.raw("id,group_id,name")) { order("created_at", Order.ASCENDING) }.decodeList<Lista>() }
    val tarefas = async { tabela("tasks").select(Columns.raw(Tarefa.COLUNAS)) { filter { eq("status", "aberta") } }.decodeList<Tarefa>() }
    val agendas = async { tabela("task_schedules").select(Columns.raw(Agenda.COLUNAS)) { order("created_at", Order.ASCENDING) }.decodeList<Agenda>() }
    val titulos = async { tabela("titles").select(Columns.raw("slug,name,name_alt,rule,type,threshold,sort,tier,hint")) { order("sort", Order.ASCENDING) }.decodeList<Titulo>() }
    val ganhos = async { tabela("user_titles").select(Columns.raw("user_id,slug")).decodeList<TituloGanho>() }
    // Servidor sem a migração 19 só deixa as medalhas sem anel.
    val progresso = async { opcional { sb.postgrest.rpc("my_title_progress").decodeList<ProgressoTitulo>() } }
    val convites = async { sb.postgrest.rpc("my_invites").decodeList<Convite>() }
    val enviados = async { tabela("group_invites").select(Columns.raw("id,group_id,email,status")) { filter { eq("status", "pendente") } }.decodeList<ConviteEnviado>() }
    val fotos = async { tabela("member_photos").select(Columns.raw("user_id,updated_at")).decodeList<VersaoFoto>() }
    val rushes = async { tabela("bonus_rushes").select(Columns.raw("starts_at,ends_at")) { order("ends_at", Order.DESCENDING); limit(1) }.decodeList<Rush>() }
    // Ocultas que fecharam nos últimos 3 dias: o app mostra o valor revelado uma vez.
    val reveladas = async {
      tabela("tasks").select(Columns.raw(Tarefa.COLUNAS)) {
        filter { eq("hidden", true); neq("status", "aberta"); neq("status", "cancelada"); gt("closed_at", Instant.now().minusSeconds(3 * 86_400).toString()) }
      }.decodeList<Tarefa>()
    }
    val temporadas = grupos.await().map { g -> g.id to async { temporada(g.id) } }
    Painel(eu, grupos.await(), membros.await(), perfis.await(), saldos.await(), listas.await(), tarefas.await(),
      agendas.await(), titulos.await(), ganhos.await(), progresso.await(), convites.await(), enviados.await(), fotos.await(), rushes.await(),
      temporadas.associate { (g, t) -> g to t.await() }, reveladas.await())
  }

  suspend fun temporada(grupo: String): Temporada = rpc("season_board") { put("p_group", grupo); put("p_month", null as String?) }.decodeAs()

  suspend fun realizadas(): List<Realizada> =
    tabela("completions").select(Columns.raw("id,user_id,group_id,title,type,points,awarded,completed_at,task_id")) {
      order("completed_at", Order.DESCENDING)
      limit(200)
    }.decodeList()

  /** Concluídas e perdidas dos meus grupos, com quem foi afetado. Nulo se o servidor ainda não tem a migração 20. */
  suspend fun historico(): List<ItemHistorico>? = try {
    sb.postgrest.rpc("group_history").decodeList<ItemHistorico>()
  } catch (e: CancellationException) {
    throw e
  } catch (_: Exception) {
    null
  }

  /**
   * Meus últimos movimentos de karma, cada um com a tarefa que o gerou e os títulos que ela me desbloqueou. O nome vem
   * da tarefa; se ela não estiver mais visível (saí do grupo), do que ficou na minha realizada. Sem nome, sem tarefa.
   */
  suspend fun extrato(): List<Evento> = coroutineScope {
    val eu = eu
    val medalhas = async {
      if (eu == null) emptyList()
      else opcional { tabela("user_titles").select(Columns.raw("slug,task_id")) { filter { eq("user_id", eu) } }.decodeList<TituloPorTarefa>() }
    }
    val eventos = try {
      tabela("karma_events").select(Columns.raw("id,kind,delta_positive,delta_negative,at,task_id,tasks(title)")) {
        order("id", Order.DESCENDING)
        limit(60)
      }.decodeList<Evento>()
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      // O nome é um extra: sem ele, o extrato continua como era.
      tabela("karma_events").select(Columns.raw("id,kind,delta_positive,delta_negative,at,task_id")) {
        order("id", Order.DESCENDING)
        limit(60)
      }.decodeList<Evento>()
    }
    val semNome = eventos.filter { it.idTarefa != null && it.tarefa == null }.mapNotNull { it.idTarefa }.distinct()
    val guardados = if (semNome.isEmpty() || eu == null) emptyMap() else opcional {
      tabela("completions").select(Columns.raw("task_id,title")) { filter { eq("user_id", eu); isIn("task_id", semNome) } }
        .decodeList<NomeRealizada>()
    }.mapNotNull { r -> r.tarefa?.let { it to r.title } }.toMap()
    comTarefas(eventos, guardados, medalhas.await())
  }

  suspend fun proximas(grupo: String): List<Proxima> = sb.postgrest.rpc("upcoming", json {
    put("p_group", grupo)
    put("p_days", 14)
  }).decodeList()

  /** Avisos depois de [depois]. Com [depois] nulo, só o mais recente, para marcar onde a leitura começa. */
  suspend fun avisos(depois: Long?): List<Aviso> =
    tabela("notification_outbox").select(Columns.raw("id,kind,task_id,payload,silent")) {
      if (depois != null) filter { gt("id", depois) }
      order("id", if (depois == null) Order.DESCENDING else Order.ASCENDING)
      limit(if (depois == null) 1 else 100)
    }.decodeList()

  suspend fun infoDe(tarefas: List<String>): List<InfoTarefa> = if (tarefas.isEmpty()) emptyList() else
    tabela("tasks").select(Columns.raw(InfoTarefa.COLUNAS)) { filter { isIn("id", tarefas) } }.decodeList()

  suspend fun criarGrupo(nome: String): String = rpc("create_group") { put("p_name", nome) }.decodeAs()
  suspend fun criarLista(grupo: String, nome: String): String =
    rpc("create_list") { put("p_group", grupo); put("p_name", nome) }.decodeAs()
  suspend fun convidar(grupo: String, email: String) { rpc("invite_member") { put("p_group", grupo); put("p_email", email) } }
  suspend fun aceitar(convite: String) { rpc("accept_invite") { put("p_invite", convite) } }
  suspend fun recusar(convite: String) { rpc("decline_invite") { put("p_invite", convite) } }
  suspend fun sairDoGrupo(grupo: String) { rpc("leave_group") { put("p_group", grupo) } }
  suspend fun remover(grupo: String, pessoa: String) { rpc("remove_member") { put("p_group", grupo); put("p_user", pessoa) } }
  suspend fun renomearGrupo(grupo: String, nome: String) { rpc("rename_group") { put("p_group", grupo); put("p_name", nome) } }
  suspend fun excluirGrupo(grupo: String) { rpc("delete_group") { put("p_group", grupo) } }

  suspend fun criarTarefa(lista: String, titulo: String, a: Nota, prazo: Instant?, responsavel: String? = null): String =
    rpc("create_task") {
      put("p_list", lista)
      notas(titulo, a)
      put("p_deadline", prazo?.toString())
      put("p_assignee", responsavel)
    }.decodeAs()

  /** Uma tarefa, para mostrar quanto valeu o sorteio logo depois de criar. */
  suspend fun tarefa(id: String): Tarefa? =
    tabela("tasks").select(Columns.raw(Tarefa.COLUNAS)) { filter { eq("id", id) } }.decodeList<Tarefa>().firstOrNull()

  /** [pessoas] é quem fez a tarefa, e pode não incluir quem apertou o botão. */
  suspend fun concluir(tarefa: String, pessoas: List<String>): Conclusao = rpc("complete_task_by") {
    put("p_task", tarefa)
    put("p_people", buildJsonArray { pessoas.forEach { add(it) } })
  }.decodeAs()
  suspend fun cancelar(tarefa: String) { rpc("cancel_task") { put("p_task", tarefa) } }
  /** Bônus: qualquer membro dispensa, a qualquer hora. */
  suspend fun dispensar(tarefa: String) { rpc("dismiss_bonus") { put("p_task", tarefa) } }
  /** Desligar cancela as Bônus abertas do grupo. */
  suspend fun sugestoes(grupo: String, ligado: Boolean) { rpc("set_suggestions") { put("p_group", grupo); put("p_on", ligado) } }

  suspend fun perder(tarefa: String) { rpc("lose_task") { put("p_task", tarefa) } }
  suspend fun atribuir(tarefa: String, pessoa: String?) { rpc("assign_task") { put("p_task", tarefa); put("p_assignee", pessoa) } }

  suspend fun fotos(pessoas: List<String>): List<Foto> =
    tabela("member_photos").select(Columns.raw("user_id,jpeg,updated_at")) { filter { isIn("user_id", pessoas) } }.decodeList()
  suspend fun salvarFoto(jpeg: String?) { rpc("set_photo") { put("p_jpeg", jpeg) } }

  suspend fun agendar(lista: String, titulo: String, a: Nota, r: Repeticao, responsavel: String? = null) {
    rpc("create_schedule") { put("p_list", lista); notas(titulo, a); regra(r); put("p_assignee", responsavel) }
  }
  suspend fun editarAgenda(id: String, titulo: String, a: Nota, r: Repeticao, responsavel: String? = null) {
    rpc("update_schedule") { put("p_id", id); notas(titulo, a); regra(r); put("p_assignee", responsavel) }
  }
  suspend fun pausarAgenda(id: String, pausar: Boolean) { rpc("set_schedule_paused") { put("p_id", id); put("p_paused", pausar) } }
  suspend fun pularProxima(id: String) { rpc("skip_next") { put("p_id", id) } }
  suspend fun excluirAgenda(id: String) { rpc("delete_schedule") { put("p_id", id) } }

  suspend fun usarTitulo(slug: String?, alt: Boolean) { rpc("set_active_title") { put("p_slug", slug); put("p_alt", alt) } }
  suspend fun salvarPerfil(nome: String, tz: String, de: String, ate: String) {
    rpc("update_profile") { put("p_name", nome); put("p_tz", tz); put("p_quiet_start", de); put("p_quiet_end", ate) }
  }

  private fun tabela(nome: String): PostgrestQueryBuilder = sb.from(nome)
  private suspend fun <T> opcional(f: suspend () -> List<T>): List<T> = try {
    f()
  } catch (e: CancellationException) {
    throw e
  } catch (_: Exception) {
    emptyList()
  }

  private suspend fun rpc(nome: String, corpo: JsonObjectBuilder.() -> Unit) = sb.postgrest.rpc(nome, json(corpo))
  private fun json(corpo: JsonObjectBuilder.() -> Unit): JsonObject = buildJsonObject(corpo)

  /** Esforço, duração e desagrado só existem para o app antigo: com a receita, o servidor ignora e calcula. */
  private fun JsonObjectBuilder.notas(titulo: String, a: Nota) {
    put("p_title", titulo)
    put("p_type", a.tipo.slug)
    put("p_effort", 3)
    put("p_duration", 3)
    put("p_unpleasant", 3)
    put("p_engine", "palavras")
    put("p_words", Json.encodeToJsonElement(Receita.serializer(), a.receita))
  }

  private fun JsonObjectBuilder.regra(r: Repeticao) {
    put("p_repeat", r.tipo)
    if (r.tipo == "semanal") put("p_weekdays", buildJsonArray { r.dias.sorted().forEach { add(it) } })
    else put("p_weekdays", null as String?)
    put("p_month_day", if (r.tipo == "mensal") r.diaDoMes else null)
    put("p_start_date", r.inicio)
    put("p_until_date", r.ate)
    put("p_start_time", r.hora)
    put("p_end_kind", r.fim)
    put("p_end_time", if (r.fim == "hora") r.horaFim else null)
    put("p_end_hours", if (r.fim == "duracao") r.horas else null)
  }
}

private val MENSAGENS = mapOf(
  "nao_membro" to "Você não faz parte deste grupo.",
  "nao_dono" to "Só quem criou pode fazer isso.",
  "tarefa_indisponivel" to "Esta tarefa já foi concluída, cancelada ou venceu.",
  "prazo_invalido" to "O prazo precisa ser de 1 hora a 30 dias.",
  "notas_invalidas" to "Não foi possível avaliar a tarefa. Tente de novo.",
  "palavras_invalidas" to "O dicionário do app está desatualizado. Atualize o Karma e tente de novo.",
  "titulo_invalido" to "Escreva um título de até 120 caracteres.",
  "nome_invalido" to "Escreva um nome de até 60 caracteres.",
  "perfil_invalido" to "Confira o nome e os horários.",
  "convite_invalido" to "Convite inválido. Confira o e-mail ou peça um novo convite.",
  "limite_convites" to "Você já enviou 20 convites nas últimas 24 horas.",
  "cancelamento_expirado" to "Tarefa com prazo só pode ser cancelada nos primeiros 10 minutos.",
  "titulo_bloqueado" to "Você ainda não desbloqueou este título.",
  "agenda_invalida" to "Confira os dias e horários: a janela precisa ter pelo menos 1 hora.",
  "pessoas_invalidas" to "Alguém que você marcou não está mais no grupo. Marque de novo quem fez.",
  "responsavel_invalido" to "Essa pessoa não está mais no grupo.",
  "foto_invalida" to "Não foi possível usar essa foto. Tente outra.",
  "nao_autenticado" to "Sua sessão expirou. Entre de novo.",
  "cadastro_so_google" to "Novas contas entram só com Google.",
  "Bad ID token" to "O Google não confirmou o login. Tente de novo.",
  "Nonces mismatch" to "O Google não confirmou o login. Tente de novo.",
  "Passed nonce" to "O Google não confirmou o login. Tente de novo.",
  "Unacceptable audience" to "Esta versão do app não está liberada para entrar com Google.",
  "invalid_credentials" to "E-mail ou senha incorretos.",
  "Invalid login credentials" to "E-mail ou senha incorretos.",
)

fun semInternet(e: Throwable): Boolean =
  generateSequence(e) { it.cause }.any { it is IOException || it::class.simpleName?.startsWith("HttpRequest") == true }

/** Mensagem para a pessoa. Nunca mostra texto técnico. */
fun mensagemDe(e: Throwable): String {
  if (e is FalhaGoogle) return e.recado
  val texto = generateSequence(e) { it.cause }.joinToString(" ") { it.message.orEmpty() + " " + it.toString() }
  return MENSAGENS.entries.firstOrNull { texto.contains(it.key) }?.value
    ?: if (semInternet(e)) "Sem internet. Tente de novo quando a conexão voltar." else "Algo deu errado. Tente de novo."
}

/**
 * Junta ao extrato o nome guardado das tarefas que o select embutido não trouxe e os títulos que cada tarefa me
 * desbloqueou. Se a mesma tarefa aparece mais de uma vez, a medalha fica no movimento mais recente.
 */
fun comTarefas(eventos: List<Evento>, guardados: Map<String, String?>, medalhas: List<TituloPorTarefa>): List<Evento> {
  val porTarefa = medalhas.filter { it.tarefa != null }.groupBy({ it.tarefa!! }, { it.slug })
  val usadas = mutableSetOf<String>()
  return eventos.map { ev ->
    val id = ev.idTarefa ?: return@map ev
    ev.copy(nomeGuardado = if (ev.daTarefa?.title.isNullOrBlank()) guardados[id] else null,
      titulos = if (usadas.add(id)) porTarefa[id].orEmpty() else emptyList())
  }
}
