package com.rikudai.karma

import android.app.AlarmManager
import android.app.Notification
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.rikudai.karma.avisos.Avisos
import com.rikudai.karma.avisos.EscolhasAviso
import com.rikudai.karma.avisos.Periodo
import com.rikudai.karma.avisos.Resumo
import com.rikudai.karma.avisos.TipoAviso
import com.rikudai.karma.avisos.paraMostrar
import com.rikudai.karma.avisos.proximaVez
import com.rikudai.karma.avisos.resumoDe
import com.rikudai.karma.avisos.textoDe
import com.rikudai.karma.avisos.tipoDe
import com.rikudai.karma.dados.Atualizacao
import com.rikudai.karma.dados.Atualizador
import com.rikudai.karma.dados.Conclusao
import com.rikudai.karma.dados.Aviso
import com.rikudai.karma.dados.Fotos
import com.rikudai.karma.dados.Grupo
import com.rikudai.karma.dados.InfoTarefa
import com.rikudai.karma.dados.KarmaRepo
import com.rikudai.karma.dados.Painel
import com.rikudai.karma.dados.Perfil
import com.rikudai.karma.dados.Preferencias
import com.rikudai.karma.dados.Tarefa
import com.rikudai.karma.dados.Titulo
import com.rikudai.karma.dados.Versao
import com.rikudai.karma.dominio.Categoria
import com.rikudai.karma.dominio.Regras
import com.rikudai.karma.dominio.decimal
import com.rikudai.karma.ui.EscolhaDeAvisos
import com.rikudai.karma.ui.Estado
import com.rikudai.karma.ui.LocalFotos
import com.rikudai.karma.ui.Medalha
import com.rikudai.karma.ui.NOVIDADES
import com.rikudai.karma.ui.PainelDeAtualizacao
import com.rikudai.karma.ui.PainelDeNovidades
import com.rikudai.karma.ui.Ranking
import com.rikudai.karma.ui.faixa
import com.rikudai.karma.ui.faltaParaSubir
import com.rikudai.karma.ui.ganho
import com.rikudai.karma.ui.Principal
import com.rikudai.karma.ui.TemaKarma
import com.rikudai.karma.ui.iconeDoTitulo
import com.rikudai.karma.ui.novidadesDesde
import com.sun.net.httpserver.HttpServer
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.MemoryCodeVerifierCache
import io.github.jan.supabase.auth.MemorySessionManager
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Versão 0.4.0: rostos, medalhas, notificações, resumo, escolhas, novidades e atualização pelo GitHub. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xhdpi", application = android.app.Application::class)
class Versao4Test {
  @get:Rule val tela = createAndroidComposeRule<ComponentActivity>()
  @get:Rule val pasta = TemporaryFolder()
  private val app get() = RuntimeEnvironment.getApplication()
  private val sp = ZoneId.of("America/Sao_Paulo")
  private val agora = Instant.parse("2026-12-01T12:00:00Z") // 9h em São Paulo

  private fun mostrar(escuro: Boolean = true, fonte: Float = 1f, c: @Composable () -> Unit) = tela.setContent {
    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fonte)) {
      TemaKarma(escuro) { Surface(Modifier.fillMaxSize()) { c() } }
    }
  }
  private fun salvar(nome: String, b: Bitmap) {
    File("build/capturas").mkdirs()
    File("build/capturas/$nome.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }
  private fun foto(nome: String) { tela.waitForIdle(); salvar(nome, tela.onAllNodes(androidx.compose.ui.test.isRoot()).onFirst().captureToImage().asAndroidBitmap()) }
  private lateinit var vm: AcoesDemo
  private fun principal(e: Estado = Amostra.estado(), fonte: Float = 1f) {
    vm = AcoesDemo(e)
    mostrar(fonte = fonte) { CompositionLocalProvider(LocalFotos provides vm.e.fotos) { Principal(vm.e, vm.e.painel!!, vm, {}, { _, _ -> }, {}, {}) } }
  }

  // Rostos e medalhas

  @Test fun rostosEscuro() { mostrar { Rostos() }; foto("rostos") }
  @Test fun rostosClaro() { mostrar(escuro = false) { Rostos() }; foto("rostos-claro") }

  @Test fun cadaCategoriaTemDesenhoProprio() {
    mostrar { Rostos() }
    val f = com.rikudai.karma.avisos.Figuras(app)
    val pontos = Categoria.entries.map { c -> f.rosto(c).let { b -> IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
      .map { p -> if (p == 0) 0 else if (p ushr 24 < 200) 1 else 2 }.hashCode() } }
    assertEquals("a silhueta, sem a cor, é diferente", Categoria.entries.size, pontos.toSet().size)
  }

  /** O catálogo real, lido das migrações: um título novo sem desenho ou sem texto quebra aqui. */
  private val catalogo: List<Titulo> by lazy {
    val sql = listOf("01_tabelas", "12_titulos").joinToString("\n") { File("../supabase/migrations/202611290000$it.sql").readText() }
    Regex("""\((\d+),\s+'(\w+)',\s+'([^']+)',\s*(null|'[^']+'),\s*'(\w+)',\s*(null|'\w+'),\s*(\d+)(?:,\s*'(\w+)',\s*'([^']+)')?\)""").findAll(sql).map { m ->
      val v = m.groupValues
      fun n(i: Int) = v[i].takeIf { it != "null" }?.trim('\'')
      Titulo(v[2], v[3], n(4), v[5], n(6), v[7].toInt(), v[1].toInt(), v[8].ifEmpty { if (v[2] == "lenda") "lendario" else "comum" }, v[9].ifEmpty { null })
    }.toList()
  }

  @Test fun cadaTituloDoServidorTemDesenhoProprioECondicao() {
    assertEquals(47, catalogo.size)
    val icones = catalogo.map { iconeDoTitulo(it.slug) }
    assertFalse(icones.contains(R.drawable.ui_titulo))
    assertEquals(47, icones.toSet().size)
    catalogo.forEach { assertTrue(it.slug, it.condicao.isNotBlank()) }
    assertEquals(R.drawable.ui_titulo, iconeDoTitulo("inventado_depois"))
  }

  @OptIn(ExperimentalLayoutApi::class)
  @Composable private fun Medalhas(ganhas: Boolean) = Column(Modifier.padding(12.dp)) {
    listOf("comum", "zoeiro", "lendario").forEach { n ->
      FlowRow(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        catalogo.filter { it.nivel == n }.forEach { Medalha(it, ganhas, 56.dp) }
        catalogo.filter { it.nivel == n }.take(4).forEach { Medalha(it, ganhas, 22.dp) }
      }
    }
  }
  @Test fun medalhas() { mostrar { Medalhas(true) }; foto("medalhas") }
  @Test fun medalhasClaro() { mostrar(escuro = false) { Medalhas(true) }; foto("medalhas-claro") }
  @Test fun medalhasBloqueadas() { mostrar { Medalhas(false) }; foto("medalhas-bloqueadas") }

  // Título ao lado do nome

  @Test fun tituloAoLadoDoNomeNaListaDeTarefas() {
    principal()
    tela.onNodeWithText("Mestre da limpeza", substring = true).assertIsDisplayed()
    tela.onNodeWithText("Sócio do sofá", substring = true).assertIsDisplayed()
  }
  @Test fun semTituloMostraACategoria() {
    principal(Amostra.estado().let { e -> e.copy(painel = e.painel!!.copy(perfis = listOf(Perfil("a", "Marina"), Perfil("b", "Beto")))) })
    tela.onNodeWithText("Amador", substring = true).assertIsDisplayed()
  }
  @Test @Config(qualifiers = "w320dp-h640dp-xhdpi") fun nomeETituloLongosNaoEscondemOSaldo() {
    val p = Amostra.painel().copy(perfis = listOf(Perfil("a", "Maximilianoooooooooooooooo", titulo = "divindade"), Perfil("b", "Beto", titulo = "socio_sofa", tituloAlt = true)))
    principal(Amostra.estado().copy(painel = p), fonte = 1.5f)
    foto("placa-longa")
    tela.onNodeWithText("+1130", substring = true).assertIsDisplayed()
    tela.onNodeWithText("Sócia do sofá", substring = true).assertExists()
  }
  @Test fun grupoGrandeUsaFichasQueRolam() {
    val extra = ('d'..'h').map { Perfil("$it", "Pessoa $it") }
    val p = Amostra.painel().let { it.copy(perfis = it.perfis + extra, membros = it.membros + extra.map { x -> com.rikudai.karma.dados.Membro("g", x.id) }) }
    principal(Amostra.estado().copy(painel = p))
    foto("placa-grupo-grande")
    tela.onNodeWithText("Tirar o lixo").assertIsDisplayed()
  }

  // Nomes

  @Test fun perfilDeixaMudarONomeESoOsGruposProprios() {
    principal()
    tela.onNodeWithText("Perfil").performClick()
    tela.onNodeWithContentDescription("Mudar o meu nome").assertExists()
    tela.onNodeWithContentDescription("Mudar o nome de Nossa casa").assertExists()
    tela.onNodeWithContentDescription("Mudar o nome de Família Souza").assertDoesNotExist()
  }
  @Test fun pessoasDeixaRenomearSoQuemCriou() {
    principal(Amostra.estado().copy(grupoPadrao = "f"))
    tela.onNodeWithText("Pessoas").performClick()
    tela.onNodeWithContentDescription("Mudar o nome do grupo").assertDoesNotExist()
  }
  @Test fun renomearMudaNaTela() {
    principal()
    tela.runOnIdle { vm.renomearGrupo("g", "Ninho"); vm.salvarPerfil("Mari", "America/Sao_Paulo", "22:00", "07:00") }
    tela.onNodeWithText("Ninho").assertIsDisplayed()
    tela.onNodeWithText("Mari", substring = true).assertExists()
  }
  @Test fun verTodasAsMedalhas() {
    principal()
    tela.onNodeWithText("Perfil").performClick()
    val lista = tela.onAllNodes(hasScrollAction()).onFirst()
    lista.performScrollToNode(hasText("Ver as 9 medalhas"))
    tela.onNodeWithText("Divindade do lar").assertDoesNotExist()
    tela.onNodeWithText("Ver as 9 medalhas").performClick()
    lista.performScrollToNode(hasText("Divindade do lar"))
    lista.performScrollToNode(hasText("Lendários: 1 de 2"))
    foto("app-titulos")
  }

  // Escolhas de notificação

  private fun aviso(id: Long, kind: String, tarefa: String? = "t", silent: Boolean = false, json: String = "{}") =
    Aviso(id, kind, tarefa, Json.parseToJsonElement(json).jsonObject, silent)
  private fun info(criador: String? = "b", responsavel: String? = null) = mapOf("t" to InfoTarefa("t", "cozinha", "g", 20, criador, "b", responsavel))
  private val tudo = EscolhasAviso(TipoAviso.entries.toSet() - TipoAviso.SO_MEUS)

  @Test fun cadaAvisoDoServidorTemUmaEscolha() {
    val casos = mapOf(aviso(1, "tarefa_nova") to TipoAviso.NOVA, aviso(2, "tarefa_nova", json = """{"yours":true}""") to TipoAviso.MINHA,
      aviso(3, "tarefa_atribuida") to TipoAviso.MINHA, aviso(4, "tarefa_concluida") to TipoAviso.CONCLUIDA, aviso(5, "tarefa_perdida") to TipoAviso.PERDIDA,
      aviso(6, "prazo") to TipoAviso.PRAZO, aviso(7, "prazo", silent = true) to TipoAviso.ANDAMENTO, aviso(8, "categoria") to TipoAviso.KARMA,
      aviso(9, "titulo") to TipoAviso.TITULO, aviso(10, "convite") to TipoAviso.CONVITE)
    casos.forEach { (a, t) ->
      assertEquals(t, tipoDe(a))
      assertEquals("$t ligado", 1, paraMostrar(listOf(a), tudo, info(), "a").size)
      assertEquals("$t desligado", 0, paraMostrar(listOf(a), tudo.copy(ligados = tudo.ligados - t), info(), "a").size)
      (TipoAviso.entries - t - TipoAviso.SO_MEUS).forEach { outro ->
        assertEquals("desligar $outro não mexe em $t", 1, paraMostrar(listOf(a), tudo.copy(ligados = tudo.ligados - outro), info(), "a").size)
      }
    }
    assertEquals(0, paraMostrar(listOf(aviso(1, "inventado")), tudo, info(), "a").size)
  }

  @Test fun oQueEuCrieiNaoMeAvisaNemComServidorAntigo() {
    val a = aviso(1, "tarefa_nova", json = """{"yours":true}""")
    assertEquals(0, paraMostrar(listOf(a), tudo, info(criador = "a"), "a").size)
    assertEquals(1, paraMostrar(listOf(a), tudo, info(criador = "b"), "a").size)
    assertEquals("sem a informação, mostra", 1, paraMostrar(listOf(a), tudo, emptyMap(), "a").size)
  }

  @Test fun prazosSoDasQuePossoFazer() {
    val so = tudo.copy(ligados = tudo.ligados + TipoAviso.SO_MEUS)
    val a = listOf(aviso(1, "prazo"))
    assertEquals(listOf(0, 1, 1), listOf("b", "a", null).map { paraMostrar(a, so, info(responsavel = it), "a").size })
    assertEquals(1, paraMostrar(a, tudo, info(responsavel = "b"), "a").size)
  }

  @Test fun andamentoDesligadoNaoEngoleOLembreteComSom() {
    val lote = listOf(aviso(1, "prazo"), aviso(2, "prazo", silent = true))
    assertEquals(listOf(2L), paraMostrar(lote, tudo, info(), "a").map { it.id })
    assertEquals(listOf(1L), paraMostrar(lote, tudo.copy(ligados = tudo.ligados - TipoAviso.ANDAMENTO), info(), "a").map { it.id })
  }

  @Test fun tarefaQueAcabouNaoMostraPrazoMesmoComConclusaoDesligada() {
    val lote = listOf(aviso(1, "prazo"), aviso(2, "tarefa_concluida"))
    assertEquals(listOf(2L), paraMostrar(lote, tudo, info(), "a").map { it.id })
    assertEquals(0, paraMostrar(lote, tudo.copy(ligados = tudo.ligados - TipoAviso.CONCLUIDA), info(), "a").size)
  }

  @Test fun escolhasFicamGuardadas() {
    val p = Preferencias(app)
    assertEquals(EscolhasAviso(), p.avisos)
    p.definirAviso(TipoAviso.NOVA, false)
    p.definirAviso(TipoAviso.SO_MEUS, true)
    p.definirHora(Periodo.TARDE, LocalTime.of(17, 30))
    val e = Preferencias(app).avisos
    assertFalse(e.quer(TipoAviso.NOVA))
    assertTrue(e.quer(TipoAviso.SO_MEUS) && e.quer(TipoAviso.CONCLUIDA))
    assertEquals(listOf(LocalTime.of(8, 0), LocalTime.of(17, 30)), Periodo.entries.map { e.hora(it) })
  }

  @Test fun telaDeEscolhas() {
    val demo = AcoesDemo(Amostra.estado())
    mostrar { Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) { EscolhaDeAvisos(demo.e.avisos, demo::definirAviso, demo::definirHora) } }
    foto("ajustes-avisos")
    TipoAviso.entries.forEach { t -> tela.onNodeWithText(t.nome).performScrollTo().let { if (t.padrao) it.assertIsOn() else it.assertIsOff() } }
    tela.onNodeWithText("Concluídas").performScrollTo().performClick()
    tela.onNodeWithText("Concluídas").assertIsOff()
    assertFalse(demo.e.avisos.quer(TipoAviso.CONCLUIDA))
    tela.onNodeWithText("08:00").performScrollTo().assertIsDisplayed()
    tela.onNodeWithText("De manhã").performScrollTo().performClick()
    tela.onNodeWithText("08:00").assertDoesNotExist()
    foto("ajustes-avisos-fim")
  }

  // Resumo do dia

  private fun t(id: String, prazo: String?, quem: String? = null, pontos: Int = 10, grupo: String = "g") =
    Tarefa(id, "l", grupo, "b", "Tarefa $id", "cozinha", pontos, "regras", "2026-12-01T11:00:00Z", prazo, responsavel = quem)
  private fun painel(vararg ts: Tarefa) = Painel("a", grupos = listOf(Grupo("g", "Casa", "a")), tarefas = ts.toList(),
    perfis = listOf(Perfil("a", "Ana Maria"), Perfil("b", "Beto")))

  @Test fun resumoSeparaMinhasEDosOutros() {
    val p = painel(t("sem", null), t("depois", "2026-12-05T12:00:00Z", "a"), t("hoje", "2026-12-01T23:00:00Z"), t("dele", null, "b"))
    val r = resumoDe(p, Periodo.MANHA, agora, sp)!!
    assertEquals("Bom dia, Ana! 3 tarefas abertas", r.titulo)
    assertEquals("1 vence hoje · 30 pontos em jogo · 1 com outra pessoa", r.corpo)
    assertEquals(listOf("Tarefa hoje · zera em 11h", "Tarefa depois · zera em 4 dias", "Tarefa sem"), r.linhas)
    assertEquals("Ainda dá tempo, Ana: 3 tarefas abertas", resumoDe(p, Periodo.TARDE, agora, sp)!!.titulo)
  }
  @Test fun resumoNaoIncomodaSemTarefas() {
    assertNull(resumoDe(painel(), Periodo.MANHA, agora, sp))
    assertNull("vencida não conta", resumoDe(painel(t("x", "2026-12-01T11:59:00Z")), Periodo.MANHA, agora, sp))
    assertNull("grupo de que saí não conta", resumoDe(painel(t("x", null, grupo = "outro")), Periodo.MANHA, agora, sp))
  }
  @Test fun resumoCortaListaGrandeEContaOResto() {
    val r = resumoDe(painel(*(1..9).map { t("$it", null) }.toTypedArray()), Periodo.TARDE, agora, sp)!!
    assertEquals(6, r.linhas.size)
    assertEquals("e mais 4", r.linhas.last())
    assertEquals(6, resumoDe(painel(*(1..6).map { t("$it", null) }.toTypedArray()), Periodo.TARDE, agora, sp)!!.linhas.size)
  }
  @Test fun resumoSoComTarefasDeOutraPessoa() =
    assertEquals("Bom dia, Ana! Nada com você hoje" to "1 com outra pessoa", resumoDe(painel(t("x", null, "b")), Periodo.MANHA, agora, sp)!!.let { it.titulo to it.corpo })
  @Test fun resumoUsaODiaDaPessoa() {
    val tarde = Instant.parse("2026-12-02T01:00:00Z") // 22h do dia 1 em São Paulo
    assertEquals("1 vence hoje", resumoDe(painel(t("x", "2026-12-02T02:30:00Z")), Periodo.TARDE, tarde, sp)!!.corpo.substringBefore(" ·"))
    assertTrue(!resumoDe(painel(t("x", "2026-12-02T12:00:00Z")), Periodo.TARDE, tarde, sp)!!.corpo.contains("vence"))
  }
  @Test fun proximaVezHojeOuAmanha() {
    val z = ZonedDateTime.ofInstant(agora, sp) // 9h
    assertEquals("2026-12-01T18:00", proximaVez(z, LocalTime.of(18, 0)).toLocalDateTime().toString())
    assertEquals("2026-12-02T08:00", proximaVez(z, LocalTime.of(8, 0)).toLocalDateTime().toString())
    assertEquals("na hora exata, fica para amanhã", "2026-12-02T09:00", proximaVez(z, LocalTime.of(9, 0)).toLocalDateTime().toString())
  }
  @Test fun despertadoresSeguemAsEscolhas() {
    val am = shadowOf(app.getSystemService(AlarmManager::class.java))
    val z = ZonedDateTime.ofInstant(agora, sp)
    Resumo.agendar(app, EscolhasAviso(), z)
    Resumo.agendar(app, EscolhasAviso(), z)
    assertEquals("rearmar não duplica", listOf("2026-12-01T21:00:00Z", "2026-12-02T11:00:00Z"),
      am.scheduledAlarms.map { Instant.ofEpochMilli(it.triggerAtMs).toString() }.sorted())
    Resumo.agendar(app, EscolhasAviso(TipoAviso.entries.toSet() - TipoAviso.RESUMO_MANHA, mapOf(Periodo.TARDE to LocalTime.of(17, 0))), z)
    assertEquals(listOf("2026-12-01T20:00:00Z"), am.scheduledAlarms.map { Instant.ofEpochMilli(it.triggerAtMs).toString() })
    Resumo.agendar(app, EscolhasAviso(emptySet()), z)
    assertEquals(0, am.scheduledAlarms.size)
  }
  @Test fun horarioDeSilencio() {
    fun s(h: String, de: String = "22:00:00", ate: String = "07:00:00") = Avisos.emSilencio(de, ate, LocalTime.parse(h))
    assertEquals(listOf(true, true, false, false), listOf("22:00", "06:59", "07:00", "21:59").map { s(it) })
    assertEquals(listOf(true, false), listOf("13:00", "12:59").map { s(it, "13:00:00", "14:00:00") })
    assertFalse(s("12:00", "09:00:00", "09:00:00"))
    assertFalse(s("12:00", "lixo", "x"))
  }

  // Notificações

  private val repo by lazy {
    KarmaRepo(createSupabaseClient("http://127.0.0.1:1", "x") {
      install(Auth) { sessionManager = MemorySessionManager(); codeVerifierCache = MemoryCodeVerifierCache(); enableLifecycleCallbacks = false; alwaysAutoRefresh = false }
      install(Postgrest)
    })
  }
  private val avisos by lazy { Avisos(app, repo, Preferencias(app), Fotos(pasta.root) { emptyList() }).also { it.criarCanais() } }
  private fun Notification.titulo() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
  private fun Icon.imagem(): Bitmap = (loadDrawable(app) as android.graphics.drawable.BitmapDrawable).bitmap

  @Test fun notificacaoDePrazoTemBarraContagemESome() {
    val a = aviso(1, "prazo", json = """{"title":"Louça","value":9,"n":3,"deadline_at":"2026-12-01T14:00:00Z"}""")
    val n = avisos.montar(a, info()["t"], agora)!!
    assertEquals("Louça", n.titulo())
    assertEquals("Agora vale 9 pontos · zera em 2h", n.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    assertEquals("Prazo correndo", n.extras.getCharSequence(Notification.EXTRA_SUB_TEXT).toString())
    assertEquals(20 to 9, n.extras.getInt(Notification.EXTRA_PROGRESS_MAX) to n.extras.getInt(Notification.EXTRA_PROGRESS))
    assertTrue(n.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN))
    assertEquals(2 * 3600_000L, n.timeoutAfter)
    assertEquals("prazo", n.channelId)
    assertEquals("silencio", avisos.montar(a.copy(silent = true), info()["t"], agora)!!.channelId)
  }
  @Test fun prazoLongeNaoMostraCronometro() {
    val n = avisos.montar(aviso(1, "prazo", json = """{"title":"x","value":9,"deadline_at":"2026-12-05T14:00:00Z"}"""), info()["t"], agora)!!
    assertFalse(n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
  }
  @Test fun notificacaoTemFigura() {
    val casos = listOf("tarefa_nova" to """{"title":"x","points":20,"group":"Casa"}""", "titulo" to """{"slug":"fenix","name":"Fênix","tier":"lendario"}""",
      "categoria" to """{"from":"indiferente","to":"desleixado"}""", "tarefa_concluida" to """{"title":"x","by":"Beto","awarded":20}""")
    casos.forEach { (k, j) ->
      val n = avisos.montar(aviso(1, k, if (k.startsWith("tarefa")) "t" else null, json = j), if (k.startsWith("tarefa")) info()["t"] else null, agora)!!
      val b = n.getLargeIcon().imagem()
      salvar("aviso-$k", b)
      assertTrue(k, (0 until b.width).count { b.getPixel(it, b.height / 2) != 0 } > b.width / 3)
    }
    assertNull("convite não finge ser tarefa", avisos.montar(aviso(1, "convite", null, json = """{"group":"Casa","from":"Beto"}"""), null, agora)!!.getLargeIcon())
  }
  @Test fun conclusaoUsaAFotoDeQuemFez() {
    val f = Fotos(pasta.root) { emptyList() }
    val verde = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.GREEN) }
    File(pasta.root, "foto-b-1.jpg").outputStream().use { verde.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val n = Avisos(app, repo, Preferencias(app), f).montar(aviso(1, "tarefa_concluida", json = """{"title":"x","by":"Beto","awarded":20}"""), info()["t"], agora)!!
    val b = n.getLargeIcon().imagem()
    assertEquals(android.graphics.Color.GREEN, b.getPixel(b.width / 2, b.height / 2))
    assertEquals("recortada em círculo", 0, b.getPixel(2, 2))
  }
  @Test fun tocarAbreATarefaCerta() {
    fun destino(a: Aviso) = shadowOf(avisos.montar(a, info()["t"], agora)!!.contentIntent).savedIntent
    val i = destino(aviso(1, "tarefa_nova", "t1", json = """{"title":"x","points":1}"""))
    assertEquals("t1", i.getStringExtra(MainActivity.TAREFA))
    assertEquals(MainActivity::class.java.name, i.component!!.className)
    assertEquals("t2", destino(aviso(2, "prazo", "t2")).getStringExtra(MainActivity.TAREFA))
    assertNull("a concluída já saiu da lista", destino(aviso(3, "tarefa_concluida", "t3")).getStringExtra(MainActivity.TAREFA))
    assertTrue(avisos.montar(aviso(1, "prazo", "t2"), null, agora)!!.contentIntent.isImmutable)
  }
  @Test fun resumoViraNotificacao() {
    val r = resumoDe(Amostra.painel(), Periodo.MANHA, Instant.now(), sp)!!
    val n = avisos.montarResumo(r, Periodo.MANHA, false)
    assertEquals("resumo", n.channelId)
    assertTrue(n.titulo().startsWith("Bom dia, Marina!"))
    assertEquals(r.linhas, n.extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)!!.map { it.toString() })
    assertEquals("silencio", avisos.montarResumo(r, Periodo.TARDE, true).channelId)
    salvar("aviso-resumo", n.getLargeIcon().imagem())
  }
  @Test fun dadosEstranhosNaoDerrubam() {
    listOf("tarefa_nova", "prazo", "tarefa_concluida", "tarefa_atribuida", "tarefa_perdida", "categoria", "titulo", "convite").forEach { k ->
      listOf("{}", """{"deadline_at":"lixo","value":"x","points":null,"to":"?","tier":7,"slug":[]}""").forEach { j ->
        assertNotNull(k, avisos.montar(aviso(1, k, json = j), null, agora))
        assertNotNull(k, avisos.montar(aviso(1, k, json = j), info()["t"], agora))
      }
    }
  }
  @Test fun karmaSobeEDesceComTextoCerto() {
    fun txt(de: String, para: String) = textoDe(aviso(1, "categoria", null, json = """{"from":"$de","to":"$para"}"""), agora)!!
    assertEquals("Karma em alta", txt("indiferente", "gente_boa").assunto)
    assertEquals("Karma em queda", txt("gente_boa", "indiferente").assunto)
  }

  @Test fun notificacaoAbreOsDetalhesNoGrupoCerto() {
    principal(Amostra.estado().copy(abrirTarefa = "9"))
    tela.waitForIdle()
    tela.onNodeWithText("Família Souza").assertExists()
    assertEquals(2, tela.onAllNodesWithText("Ligar para a vó").fetchSemanticsNodes().size)
    assertNull(vm.e.abrirTarefa)
  }
  @Test fun tarefaQueJaSaiuNaoAbreNada() {
    principal(Amostra.estado().copy(abrirTarefa = "sumiu"))
    tela.onNodeWithText("Nossa casa").assertIsDisplayed()
  }

  // Novidades

  @Test fun novidadesSoDoQueNaoViu() {
    val todas = mapOf(4 to NOVIDADES.getValue(4).take(1), 5 to NOVIDADES.getValue(4).drop(1).take(1), 9 to NOVIDADES.getValue(4))
    assertEquals(NOVIDADES.getValue(4).take(2).reversed(), novidadesDesde(0, 5, todas))
    assertEquals(1, novidadesDesde(4, 5, todas).size)
    assertEquals(0, novidadesDesde(5, 5, todas).size)
    assertTrue("a versão atual tem novidades escritas", NOVIDADES.containsKey(BuildConfig.VERSION_CODE))
  }
  @Test fun painelDeNovidadesApareceUmaVezEAntesDaIa() {
    principal(Amostra.estado().copy(novidades = novidadesDesde(3), convidarIa = true))
    foto("novidades-fundo")
    tela.onNodeWithText("O que há de novo").assertIsDisplayed()
    tela.onNodeWithText("Ligar a IA do Karma?").assertDoesNotExist()
    tela.onNodeWithText("Entendi").performClick()
    tela.onNodeWithText("O que há de novo").assertDoesNotExist()
    tela.onNodeWithText("Ligar a IA do Karma?").assertIsDisplayed()
  }
  @Test @Config(qualifiers = "w320dp-h480dp-xhdpi") fun novidadesEmTelaPequenaDeixamOBotaoVisivel() {
    mostrar(fonte = 1.5f) { PainelDeNovidades(novidadesDesde(3)) {} }
    tela.onNodeWithText("Entendi").assertIsDisplayed()
  }

  // Atualização pelo GitHub

  private val apk = ByteArray(200_000) { (it * 7).toByte() }
  private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
  private val origem = "https://github.com/Rikudai/Karma/releases/download/"
  private fun pub(tag: String = "v0.5.0", nome: String = "karma-0.5.0-teste.apk", url: String = origem + "v0.5.0/a.apk", digest: String? = "sha256:" + sha(apk),
    tamanho: Long = apk.size.toLong(), extra: String = "") =
    """{"tag_name":"$tag","body":"## Novidades\n- **Coisa** nova\n\nSHA-256: `abc`","campo_novo":1,$extra"assets":[{"name":"notas.txt","size":1,"browser_download_url":"x"},
      {"name":"$nome","size":$tamanho,"digest":${digest?.let { "\"$it\"" }},"browser_download_url":"$url"}]}"""

  @Test fun versaoMaisNova() {
    listOf("0.4.1" to "0.4.0-teste", "v0.10.0" to "0.9.9", "1.0.0" to "0.99.99", "v0.5.0-teste" to "0.4.0").forEach { (a, b) -> assertTrue("$a > $b", Atualizador.maisNova(a, b)) }
    listOf("0.4.0" to "0.4.0-teste", "0.3.9" to "0.4.0", "lixo" to "0.4.0", "0.5" to "0.4.0", "v0.5.0" to "?", "99999999999.0.0" to "0.4.0", "" to "")
      .forEach { (a, b) -> assertFalse("$a > $b", Atualizador.maisNova(a, b)) }
  }
  @Test fun leituraDaPublicacao() {
    val v = Atualizador.ler(pub(), "0.4.0-teste")!!
    assertEquals(Versao("0.5.0", origem + "v0.5.0/a.apk", sha(apk), apk.size.toLong(), "Coisa nova"), v)
    val recusadas = mapOf("mesma" to pub(tag = "v0.4.0", nome = "karma-0.4.0.apk"), "antiga" to pub(tag = "v0.3.0", nome = "karma-0.3.0.apk"),
      "rascunho" to pub(extra = "\"draft\":true,"), "pré" to pub(extra = "\"prerelease\":true,"), "sem sha" to pub(digest = null), "md5" to pub(digest = "md5:abc"),
      "sha torto" to pub(digest = "sha256:XYZ"), "outro site" to pub(url = "https://mal.com/a.apk"), "http" to pub(url = origem.replace("https", "http") + "a.apk"),
      "parecido" to pub(url = "https://github.com.mal.com/Rikudai/Karma/releases/download/a.apk"), "outro repositório" to pub(url = "https://github.com/x/Karma/releases/download/a.apk"),
      "não é apk" to pub(nome = "karma-0.5.0.zip"), "de outra versão" to pub(nome = "karma-0.50.0.apk"), "vazio" to pub(tamanho = 0), "gigante" to pub(tamanho = 900_000_000),
      "lixo" to "<html>", "nada" to "{}")
    recusadas.forEach { (nome, j) -> assertNull(nome, Atualizador.ler(j, "0.4.0")) }
  }

  private fun comGitHub(codigo: Int = 200, corpo: ByteArray, bloco: suspend (String) -> Unit) {
    val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    s.createContext("/") { x -> x.sendResponseHeaders(codigo, corpo.size.toLong()); x.responseBody.use { it.write(corpo) } }
    s.start()
    try { runBlocking { bloco("http://127.0.0.1:${s.address.port}/") } } finally { s.stop(0) }
  }
  private fun versao(base: String, b: ByteArray = apk, sha: String = sha(b)) = Versao("0.5.0", base + "a.apk", sha, b.size.toLong(), "")
  private suspend fun falha(b: suspend () -> Unit) = assertTrue(runCatching { b() }.exceptionOrNull() is IOException)
  private val guardados get() = File(app.cacheDir, "atualizacao").listFiles().orEmpty().map { it.name }

  @Test fun procuraNoServidor() {
    comGitHub(corpo = pub().toByteArray()) { assertEquals("0.5.0", Atualizador(app, it, origem, "0.4.0-teste").procurar()!!.numero) }
    comGitHub(corpo = pub().toByteArray()) { assertNull(Atualizador(app, it, origem, "0.5.0").procurar()) }
    comGitHub(404, "{}".toByteArray()) { assertNull(Atualizador(app, it).procurar()) }
    comGitHub(403, "limite".toByteArray()) { falha { Atualizador(app, it).procurar() } }
    runBlocking { falha { Atualizador(app, "http://127.0.0.1:1/").procurar() } }
  }
  @Test fun baixaConfereEReaproveita() = comGitHub(corpo = apk) { base ->
    val passos = mutableListOf<Int>()
    val a = Atualizador(app, base, base)
    val f = a.baixar(versao(base)) { passos += it }
    assertTrue(f.readBytes().contentEquals(apk))
    assertEquals(100, passos.last())
    assertEquals(passos.sorted(), passos)
    passos.clear()
    a.baixar(versao(base)) { passos += it }
    assertTrue("não baixa de novo", passos.isEmpty())
    f.writeBytes(ByteArray(apk.size))
    assertTrue("arquivo trocado no aparelho é baixado de novo", a.baixar(versao(base)) {}.readBytes().contentEquals(apk))
    assertEquals(1, guardados.size)
  }
  @Test fun arquivoDiferenteDoPublicadoEDescartado() = comGitHub(corpo = apk) { base ->
    val a = Atualizador(app, base, base)
    falha { a.baixar(versao(base, sha = "0".repeat(64))) {} }
    assertEquals(emptyList<String>(), guardados)
    falha { a.baixar(versao(base).copy(tamanho = 100)) {} }
    falha { a.baixar(versao(base).copy(tamanho = apk.size + 1L)) {} }
    falha { a.baixar(versao(base).copy(url = "http://127.0.0.1:1/a.apk")) {} }
    assertEquals(emptyList<String>(), guardados)
  }
  @Test fun erroDoServidorNaoDeixaResto() = comGitHub(500, apk) { base ->
    falha { Atualizador(app, base, base).baixar(versao(base)) {} }
    assertEquals(emptyList<String>(), guardados)
  }
  @Test fun arquivoQueNaoEApkNaoPassa() {
    val f = pasta.newFile("x.apk").apply { writeBytes(apk) }
    assertFalse(Atualizador(app).confere(f))
    assertFalse(Atualizador(app).confere(File(pasta.root, "nao-existe.apk")))
  }
  @Test fun soAVersaoDoGitHubSeAtualiza() {
    assertFalse("a depuração não", BuildConfig.ATUALIZA)
    val main = File("src/main/AndroidManifest.xml").readText()
    assertFalse(main.contains("REQUEST_INSTALL_PACKAGES"))
    assertTrue(File("src/previa/AndroidManifest.xml").readText().contains("""InstalacaoReceiver" android:exported="false""""))
  }
  @Test fun paineisDeAtualizacao() {
    val v = Versao("0.5.0", "", "", 67_604_729, "Coisa nova")
    var atualizou = 0; var adiou = 0
    mostrar { PainelDeAtualizacao(Atualizacao.Disponivel(v), { atualizou++ }, {}, { adiou++ }) }
    tela.onNodeWithText("Karma 0.5.0 disponível").assertIsDisplayed()
    tela.onNodeWithText("Download de 67 MB", substring = true).assertIsDisplayed()
    assertEquals("nada acontece sem toque", 0 to 0, atualizou to adiou)
    tela.onNodeWithText("Atualizar").performClick()
    tela.onNodeWithText("Depois").performClick()
    assertEquals(1 to 1, atualizou to adiou)
  }
  @Test fun permissaoLevaParaATelaCerta() {
    val i: Intent = Atualizador(app).telaDePermissao()
    assertEquals("android.settings.MANAGE_UNKNOWN_APP_SOURCES", i.action)
    assertEquals("package:${app.packageName}", i.dataString)
    assertNotEquals("", i.dataString)
    tela.setContent { TemaKarma { PainelDeAtualizacao(Atualizacao.Permitir(Versao("0.5.0", "", "", 1, "")), {}, {}, {}) } }
    tela.onNodeWithText("Abrir permissão").assertIsDisplayed()
    tela.onAllNodes(androidx.compose.ui.test.isRoot()).onFirst()
  }
  // Divisão dos pontos

  @Test fun semResponsavelDivideEntreOGrupo() {
    val p = Amostra.painel()
    fun x(id: String) = p.tarefas.first { it.id == id }
    assertEquals(listOf(2, 1, 1), listOf("7", "1", "2").map { p.divide(x(it)) })
    assertEquals("quem saiu não é responsável", 2, p.divide(x("1").copy(responsavel = "sumiu")))
    assertEquals("sozinho no grupo não divide", 1, p.copy(membros = p.membros.filter { it.pessoa == "a" }).divide(x("7")))
    val agora = Instant.now()
    assertEquals("11 pontos divididos entre 2 pessoas: 5,5 para cada", ganho(x("7"), p, agora))
    assertEquals("34 pontos para quem concluir", ganho(x("4").copy(prazoTexto = null), p, agora))
  }
  @Test fun parteCortadaNoCentavoComoNoServidor() {
    assertEquals(listOf("10", "6,66", "0,33", "20", "0,14", "5,5"),
      listOf(20 to 2, 20 to 3, 1 to 3, 20 to 1, 1 to 7, 11 to 2).map { (v, n) -> decimal(Regras.parte(v, n)) })
    assertEquals(0.0, Regras.parte(0, 0), 0.0)
  }
  @Test fun concluirSemResponsavelExplicaADivisaoAntes() {
    principal()
    tela.onAllNodes(hasScrollAction()).onFirst().performScrollToNode(androidx.compose.ui.test.hasContentDescription("Concluir: Organizar a despensa"))
    tela.onNodeWithContentDescription("Concluir: Estender as roupas no varal").performClick()
    foto("app-dividir")
    tela.onNodeWithText("Concluir e dividir 11 pontos?").assertIsDisplayed()
    tela.onNodeWithText("5,5 para cada", substring = true).assertIsDisplayed()
    tela.onNode(hasText("Concluir") and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isDialog())).performClick()
    assertEquals(listOf(1265.5, 45.5), listOf("a", "b").map { vm.e.painel!!.saldo(it).positive })
  }
  @Test fun respostaDoServidorNovoEDoAntigo() {
    val j = Json { ignoreUnknownKeys = true }
    val novo = j.decodeFromString<Conclusao>("""{"awarded":10,"positive":10,"negative":0,"category":"indiferente","new_titles":[],"total":20,"people":2}""")
    assertEquals(20 to 2, novo.total to novo.pessoas)
    assertEquals(1, j.decodeFromString<Conclusao>("""{"awarded":10,"positive":10,"negative":0,"category":"indiferente","new_titles":[]}""").pessoas)
  }
  @Test fun avisoDeConclusaoDividida() {
    fun c(shared: Boolean) = textoDe(aviso(1, "tarefa_concluida", json = """{"title":"Louça","by":"Beto","awarded":10,"shared":$shared}"""), agora)!!.corpo
    assertEquals("Louça · pontos divididos com você", c(true))
    assertEquals("Louça · +10 pontos", c(false))
  }

  // Ranking

  @Test fun faixasDoRankingSaoAsDaRegra() {
    val limites = mapOf(1000.01 to Categoria.PROFISSIONAL, 1000.0 to Categoria.GENTE_BOA, 300.01 to Categoria.GENTE_BOA, 300.0 to Categoria.INDIFERENTE,
      -100.0 to Categoria.INDIFERENTE, -100.01 to Categoria.AMADOR, -300.0 to Categoria.AMADOR, -300.01 to Categoria.PREGUICOSO,
      -600.0 to Categoria.PREGUICOSO, -600.01 to Categoria.DESLEIXADO)
    limites.forEach { (v, c) -> assertEquals("$v", c, Regras.categoria(v)) }
    assertEquals(listOf("Mais de 1000", "Mais de 300, até 1000", "De −100 a 300", "De −300 até menos de −100", "De −600 até menos de −300", "Menos de −600"),
      Categoria.entries.map { it.faixa })
  }
  @Test fun faltaParaSubirLevaMesmoAoNivelDeCima() {
    var v = -1500.0
    while (v <= 1500) {
      val r = faltaParaSubir(v)
      val c = Regras.categoria(v)
      if (c == Categoria.PROFISSIONAL) assertNull(r) else {
        assertTrue("$v", r!!.second >= 1)
        assertEquals("$v + ${r.second}", r.first, Regras.categoria(v + r.second))
        assertEquals("$v: um a menos não basta", c, Regras.categoria(v + r.second - 1.01))
      }
      v += 0.37
    }
  }
  @Test fun rankingFicaDentroDosAjustesDoPerfil() {
    mostrar { AppDemo() }
    tela.onNodeWithText("Ranking").assertDoesNotExist()
    tela.onNodeWithText("Perfil").performClick()
    tela.onNodeWithText("Ranking").assertDoesNotExist()
    tela.onNodeWithContentDescription("Ajustes").performClick()
    foto("app-ajustes")
    tela.onNodeWithText("Ranking").performScrollTo().performClick()
    foto("app-ranking")
    tela.onNodeWithText("Mais de 300, até 1000", substring = true).assertExists()
    tela.onAllNodesWithText("você está aqui", substring = true).fetchSemanticsNodes().let { assertEquals(1, it.size) }
    tela.onNodeWithContentDescription("Voltar").performClick()
    tela.onNodeWithText("Sair da conta").assertExists()
  }
  @Test fun rankingClaroComLetraGrande() { mostrar(escuro = false, fonte = 1.5f) { Ranking(Amostra.painel()) {} }; foto("app-ranking-claro") }
}
