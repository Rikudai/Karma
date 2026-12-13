package com.rikudai.karma

import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import android.app.Notification
import android.graphics.Bitmap
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import com.rikudai.karma.avisos.Avisos
import com.rikudai.karma.avisos.EscolhasAviso
import com.rikudai.karma.avisos.Periodo
import com.rikudai.karma.avisos.TipoAviso
import com.rikudai.karma.avisos.paraMostrar
import com.rikudai.karma.avisos.resumoDe
import com.rikudai.karma.avisos.textoDe
import com.rikudai.karma.avisos.tipoDe
import com.rikudai.karma.dados.Aviso
import com.rikudai.karma.dados.Conclusao
import com.rikudai.karma.dados.Fotos
import com.rikudai.karma.dados.KarmaRepo
import com.rikudai.karma.dados.Membro
import com.rikudai.karma.dados.Painel
import com.rikudai.karma.dados.Perfil
import com.rikudai.karma.dados.Preferencias
import com.rikudai.karma.dados.Rush
import com.rikudai.karma.dados.mensagemDe
import com.rikudai.karma.ui.Estado
import com.rikudai.karma.ui.LocalFotos
import com.rikudai.karma.ui.LocalTempoRush
import com.rikudai.karma.ui.Principal
import com.rikudai.karma.ui.TemaKarma
import com.rikudai.karma.ui.animacoesLigadas
import com.rikudai.karma.ui.contagem
import com.rikudai.karma.ui.ganho
import com.rikudai.karma.ui.novidadesDesde
import com.rikudai.karma.ui.partes
import com.rikudai.karma.ui.recadoDe
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.MemoryCodeVerifierCache
import io.github.jan.supabase.auth.MemorySessionManager
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import com.sun.net.httpserver.HttpServer
import java.io.File
import java.net.InetSocketAddress
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Versão 0.5.0: quem fez a tarefa e Bonus Rush. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xhdpi", application = android.app.Application::class)
class Versao5Test {
  @get:Rule val tela = createAndroidComposeRule<ComponentActivity>()
  @get:Rule val pasta = TemporaryFolder()
  private val app get() = RuntimeEnvironment.getApplication()
  private val agora = Instant.parse("2026-12-05T18:00:00Z")

  private fun salvar(nome: String, b: Bitmap) {
    File("build/capturas").mkdirs()
    File("build/capturas/$nome.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }
  private fun foto(nome: String): Bitmap {
    tela.waitForIdle()
    // Todas as janelas, com o diálogo por cima, como no celular.
    val global = Class.forName("android.view.WindowManagerGlobal").run { getMethod("getInstance").invoke(null) to this }
    @Suppress("UNCHECKED_CAST")
    val janelas = global.second.getDeclaredField("mViews").apply { isAccessible = true }.get(global.first) as List<android.view.View>
    val b = Bitmap.createBitmap(janelas.first().width, janelas.first().height, Bitmap.Config.ARGB_8888)
    val c = android.graphics.Canvas(b)
    tela.runOnUiThread {
      janelas.forEach { v ->
        if ((v.layoutParams as android.view.WindowManager.LayoutParams).flags and android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0) c.drawColor(android.graphics.Color.argb(150, 0, 0, 0))
        c.save(); c.translate((b.width - v.width) / 2f, (b.height - v.height) / 2f); v.draw(c); c.restore()
      }
    }
    return b.also { salvar(nome, it) }
  }
  private lateinit var vm: AcoesDemo
  private val tempo = mutableFloatStateOf(6f)
  private fun principal(e: Estado = Amostra.estado(), escuro: Boolean = true, fonte: Float = 1f) {
    vm = AcoesDemo(e)
    tela.setContent {
      CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fonte), LocalTempoRush provides tempo) {
        TemaKarma(escuro) { Surface(Modifier.fillMaxSize()) { CompositionLocalProvider(LocalFotos provides vm.e.fotos) {
          Principal(vm.e, vm.e.painel!!, vm, {}, { _, _ -> }, {}, {})
        } } }
      }
    }
  }
  private fun rush(deMin: Long = -60, ateMin: Long = 134) = Rush(Instant.now().plusSeconds(deMin * 60).toString(), Instant.now().plusSeconds(ateMin * 60 + 30).toString())
  private fun comRush(r: Rush = rush(), e: Estado = Amostra.estado()) = e.copy(painel = e.painel!!.copy(rushes = listOf(r)))
  private fun trio(p: Painel = Amostra.painel()) = p.copy(membros = p.membros + Membro("g", "c"))
  private fun rolarAte(descricao: String) = tela.onAllNodes(hasScrollAction() and !hasTestTag("abas")).onFirst().performScrollToNode(hasContentDescription(descricao))
  private fun noDialogo(texto: String) = tela.onNode(hasText(texto) and hasAnyAncestor(isDialog()))
  private fun marcar(nome: String) = tela.onNode(isToggleable() and hasText(nome) and hasAnyAncestor(isDialog()))
  private fun concluir(titulo: String) {
    rolarAte("Concluir: $titulo")
    // Pela ação de acessibilidade: o botão pode ficar sob o + depois de rolar, e o toque iria para ele.
    tela.onNodeWithContentDescription("Concluir: $titulo").performSemanticsAction(SemanticsActions.OnClick)
  }
  private fun saldos(vararg ids: String) = ids.map { vm.e.painel!!.saldo(it).positive }
  private fun aberta(id: String) = vm.e.painel!!.tarefas.any { it.id == id }
  private fun tarefa(id: String) = Amostra.painel().tarefas.first { it.id == id }

  // Quem fez

  @Test fun perguntaQuemFezENaoConcluiSemResposta() {
    principal()
    concluir("Estender as roupas no varal")
    foto("quem-fez-vazio")
    noDialogo("Quem fez?").assertIsDisplayed()
    noDialogo("Concluir").assertIsNotEnabled()
    listOf("Todos", "Marina (você)", "Beto").forEach { marcar(it).assertIsOff() }
    assertTrue(aberta("7"))
  }
  @Test fun umaPessoaGanhaTudo() {
    principal()
    concluir("Estender as roupas no varal")
    marcar("Beto").performClick()
    noDialogo("Beto ganha 11 pontos.").assertIsDisplayed()
    noDialogo("Concluir").performClick()
    assertFalse(aberta("7"))
    assertEquals(listOf(1260.0, 51.0), saldos("a", "b"))
  }
  @Test fun todosMarcaCadaUmEDivide() {
    principal()
    concluir("Estender as roupas no varal")
    marcar("Todos").performClick()
    foto("quem-fez-todos")
    listOf("Todos", "Marina (você)", "Beto").forEach { marcar(it).assertIsOn() }
    noDialogo("5,5 pontos para cada pessoa.").assertIsDisplayed()
    noDialogo("Concluir").performClick()
    assertEquals(listOf(1265.5, 45.5), saldos("a", "b"))
  }
  @Test fun todosDeNovoDesmarca() {
    principal()
    concluir("Estender as roupas no varal")
    repeat(2) { marcar("Todos").performClick() }
    marcar("Beto").assertIsOff()
    noDialogo("Concluir").assertIsNotEnabled()
  }
  @Test fun marcarUmPorUmAcendeOTodos() {
    principal()
    concluir("Estender as roupas no varal")
    marcar("Marina (você)").performClick(); marcar("Todos").assertIsOff()
    marcar("Beto").performClick(); marcar("Todos").assertIsOn()
    marcar("Beto").performClick(); marcar("Todos").assertIsOff()
    noDialogo("Você ganha 11 pontos.").assertIsDisplayed()
  }
  @Test fun responsavelJaVemMarcado() {
    principal()
    tela.onNodeWithContentDescription("Concluir: Tirar o lixo").performClick()
    marcar("Beto").assertIsOn(); marcar("Marina (você)").assertIsOff()
    noDialogo("Concluir").assertIsEnabled()
  }
  @Test fun doisDeTresDividemSoEntreEles() {
    principal(Amostra.estado().copy(painel = trio()))
    concluir("Estender as roupas no varal")
    marcar("Beto").performClick(); marcar("Clara").performClick()
    foto("quem-fez-dois")
    noDialogo("Concluir").performClick()
    assertEquals(listOf(1260.0, 45.5, 425.5), saldos("a", "b", "c"))
  }
  @Test fun sozinhoNoGrupoNaoPrecisaResponder() {
    val p = Amostra.painel()
    principal(Amostra.estado().copy(painel = p.copy(membros = p.membros.filter { it.pessoa == "a" })))
    concluir("Estender as roupas no varal")
    noDialogo("Concluir e ganhar 11 pontos?").assertIsDisplayed()
    noDialogo("Concluir").performClick()
    assertEquals(listOf(1271.0), saldos("a"))
  }
  @Test fun abrirOutraTarefaNaoHerdaAMarcacao() {
    principal()
    concluir("Estender as roupas no varal")
    marcar("Beto").performClick()
    noDialogo("Voltar").performClick()
    concluir("Organizar a despensa")
    marcar("Beto").assertIsOff()
  }
  @Test fun quemSaiDoGrupoComODialogoAbertoNaoVaiJunto() {
    principal(Amostra.estado().copy(painel = trio()))
    concluir("Estender as roupas no varal")
    marcar("Todos").performClick()
    tela.runOnIdle { vm.remover("g", "c") }
    tela.waitForIdle()
    noDialogo("Concluir").performClick()
    assertEquals(listOf(1265.5, 45.5, 420.0), saldos("a", "b", "c"))
  }
  @Test fun grupoGrandeRolaEDeixaOBotaoAVista() {
    val p = Amostra.painel()
    val novos = (1..14).map { Perfil("x$it", "Pessoa $it") }
    principal(Amostra.estado().copy(painel = p.copy(perfis = p.perfis + novos, membros = p.membros + novos.map { Membro("g", it.id) })), fonte = 1.5f)
    concluir("Organizar a despensa")
    foto("quem-fez-grande")
    noDialogo("Concluir").assertIsDisplayed()
    marcar("Pessoa 9").performScrollTo().performClick()
    noDialogo("Concluir").assertIsEnabled().performClick()
    assertFalse(aberta("8"))
  }
  @Test @Config(qualifiers = "w320dp-h480dp-xhdpi") fun telaPequenaComLetraGrande() {
    principal(fonte = 2f)
    concluir("Tirar o lixo")
    foto("quem-fez-320")
    marcar("Todos").performScrollTo().performClick()
    noDialogo("Concluir").assertIsDisplayed()
  }
  @Test fun ganhoExplicaANovaRegra() {
    assertEquals("11 pontos para quem fizer, divididos se for mais de uma pessoa", ganho(tarefa("7"), Amostra.painel(), Instant.now()))
    val so = Amostra.painel().let { p -> p.copy(membros = p.membros.filter { it.pessoa == "a" }) }
    assertEquals("11 pontos para você", ganho(tarefa("7"), so, Instant.now()))
  }
  @Test fun partesComOCentavoDoServidor() {
    assertEquals("6,66 pontos para cada pessoa.", partes(20, listOf("a", "b", "c"), Amostra.painel()))
    assertEquals("0,33 ponto para cada pessoa.", partes(1, listOf("a", "b", "c"), Amostra.painel()))
    assertEquals("1 ponto para cada pessoa.", partes(2, listOf("a", "b"), Amostra.painel()))
    assertEquals("Marque quem fez.", partes(20, emptyList(), Amostra.painel()))
  }
  @Test fun recadoDizQuemGanhou() {
    fun r(json: String, vararg quem: String) = recadoDe(Json { ignoreUnknownKeys = true }.decodeFromString<Conclusao>(json), "indiferente", quem.toList(), Amostra.painel())
    val base = """"positive":30,"negative":0,"category":"indiferente","new_titles":[]"""
    assertEquals("+20 pontos. Saldo +30.", r("""{"awarded":20,$base,"total":20,"people":1,"mine":true}""", "a"))
    assertEquals("20 pontos divididos: 10 para cada pessoa. Saldo +30.", r("""{"awarded":10,$base,"total":20,"people":2,"mine":true}""", "a", "b"))
    assertEquals("20 pontos para Beto.", r("""{"awarded":20,$base,"total":20,"people":1,"mine":false}""", "b"))
    assertEquals("20 pontos divididos entre Beto e Clara.", r("""{"awarded":10,$base,"total":20,"people":2,"mine":false}""", "b", "c"))
    assertEquals("Bonus Rush! +40 pontos. Saldo +30.", r("""{"awarded":40,$base,"total":40,"people":1,"mine":true,"bonus":true}""", "a"))
    assertEquals("+20 pontos. Saldo +30. Agora você é Gente Boa! Título novo: Maratonista!",
      r("""{"awarded":20,"positive":30,"negative":0,"category":"gente_boa","new_titles":["maratonista"],"total":20,"people":1}""", "a"))
  }
  @Test fun appMandaQuemFezParaAFuncaoNova() {
    val pedidos = mutableListOf<Pair<String, String>>()
    val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    s.createContext("/") { x ->
      pedidos += x.requestURI.path to x.requestBody.readBytes().decodeToString()
      val r = """{"awarded":10,"positive":10,"negative":0,"category":"indiferente","new_titles":[],"total":20,"people":2,"mine":true,"bonus":false}""".toByteArray()
      x.responseHeaders.add("Content-Type", "application/json"); x.sendResponseHeaders(200, r.size.toLong()); x.responseBody.use { it.write(r) }
    }
    s.start()
    try {
      val c = runBlocking { repo("http://127.0.0.1:${s.address.port}").concluir("t1", listOf("a", "b")) }
      assertEquals(2, c.pessoas)
      assertEquals("/rest/v1/rpc/complete_task_by", pedidos.single().first)
      assertEquals(Json.parseToJsonElement("""{"p_task":"t1","p_people":["a","b"]}"""), Json.parseToJsonElement(pedidos.single().second))
    } finally { s.stop(0) }
  }
  @Test fun erroDePessoaInvalidaTemTextoDeGente() {
    assertEquals("Alguém que você marcou não está mais no grupo. Marque de novo quem fez.", mensagemDe(IllegalStateException("pessoas_invalidas")))
  }

  private fun repo(url: String = "http://127.0.0.1:9") = KarmaRepo(createSupabaseClient(url, "k") {
    install(Auth) { sessionManager = MemorySessionManager(); codeVerifierCache = MemoryCodeVerifierCache(); enableLifecycleCallbacks = false; alwaysAutoRefresh = false; autoLoadFromStorage = false }
    install(Postgrest)
  })

  // Regras do rush

  @Test fun dobraSoDentroDaJanela() {
    val r = Rush("2026-12-05T17:00:00+00:00", "2026-12-05T20:00:00+00:00")
    val p = Amostra.painel().copy(rushes = listOf(r))
    val t = tarefa("7")
    fun v(s: String) = p.valor(t, Instant.parse("2026-12-05T$s:00Z"))
    assertEquals(listOf(11, 22, 22, 11), listOf("16:59", "17:00", "19:59", "20:00").map(::v))
    assertNull(p.rush(r.fim)); assertNotNull(p.rush(r.inicio))
    assertEquals("cache antigo, sem a lista", 11, Amostra.painel().valor(t, agora))
  }
  @Test fun dialogoEPlacarMostramODobro() {
    principal(comRush())
    tela.onNodeWithText("em jogo", substring = true).assertExists()
    concluir("Estender as roupas no varal")
    foto("rush-quem-fez")
    marcar("Beto").performClick()
    noDialogo("Beto ganha 22 pontos.").assertIsDisplayed()
    noDialogo("Concluir").performClick()
    assertEquals(listOf(62.0), saldos("b"))
  }
  @Test fun resumoContaODobro() {
    val p = Amostra.painel().let { it.copy(tarefas = listOf(tarefa("7")), rushes = listOf(Rush("2026-12-05T17:00:00Z", "2026-12-05T20:00:00Z"))) }
    assertTrue(resumoDe(p, Periodo.TARDE, agora, ZoneId.of("UTC"))!!.corpo.contains("22 pontos em jogo"))
  }
  @Test fun perderNaoDobra() {
    principal(comRush())
    tela.onNodeWithContentDescription("Marcar como perdida: Lavar a louça do jantar").performClick()
    tela.onNodeWithText("você recebe 20 pontos de karma negativo", substring = true).assertIsDisplayed()
  }
  @Test fun contagemEmHorasMinutosESegundos() {
    fun c(s: Long) = contagem(Duration.ofSeconds(s))
    assertEquals(listOf("11:59:59", "1:00:00", "59:59", "00:09", "00:00", "00:00"), listOf(43199L, 3600, 3599, 9, 0, -5).map(::c))
  }

  // Avisos

  private fun aviso(id: Long, kind: String, json: String, tarefa: String? = "t") = Aviso(id, kind, tarefa, Json.parseToJsonElement(json).jsonObject)
  private val avisos get() = Avisos(app, repo(), Preferencias(app), Fotos(pasta.root) { emptyList() })
  private fun fim(min: Long) = agora.plusSeconds(min * 60).toString()

  @Test fun avisoDeConclusaoDizQuemFez() {
    fun c(json: String) = textoDe(aviso(1, "tarefa_concluida", json), agora)!!.let { it.titulo to it.corpo }
    assertEquals("Beto concluiu" to "Louça · +20 pontos", c("""{"title":"Louça","by":"Beto","awarded":20,"shared":false,"mine":false,"people":1,"marker":"Beto"}"""))
    assertEquals("Beto e Clara concluíram" to "Louça · +10 pontos para cada", c("""{"title":"Louça","by":"Beto e Clara","awarded":10,"shared":false,"mine":false,"people":2,"marker":"Beto"}"""))
    assertEquals("Beto marcou que você fez" to "Louça · +20 pontos", c("""{"title":"Louça","by":"Ana","awarded":20,"shared":false,"mine":true,"people":1,"marker":"Beto"}"""))
    assertEquals("Beto marcou que você fez" to "Louça · +10 pontos para cada", c("""{"title":"Louça","by":"Ana e Beto","awarded":10,"shared":true,"mine":true,"people":2,"marker":"Beto"}"""))
    assertEquals("Beto concluiu" to "Louça · +40 pontos · Bonus Rush", c("""{"title":"Louça","by":"Beto","awarded":40,"shared":false,"mine":false,"people":1,"marker":"Beto","bonus":true}"""))
  }
  @Test fun avisoDoRush() {
    val t = textoDe(aviso(1, "rush", """{"ends_at":"${fim(180)}","hours":3}""", null), agora)!!
    assertEquals("Bonus Rush", t.assunto); assertEquals("Começou! Pontos em dobro", t.titulo)
    assertTrue(t.corpo, t.corpo.startsWith("Por 3 horas, até "))
    val n = avisos.montar(aviso(1, "rush", """{"ends_at":"${fim(180)}","hours":3}""", null), null, agora)!!
    assertEquals("rush", n.channelId)
    assertEquals("some quando acaba", 180 * 60_000L, n.timeoutAfter)
    assertTrue(n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
    assertNotNull(n.getLargeIcon())
    salvar("aviso-rush", (n.getLargeIcon().loadDrawable(app) as android.graphics.drawable.BitmapDrawable).bitmap)
  }
  @Test fun avisoDeRushQueJaAcabouNaoAparece() {
    assertNull(avisos.montar(aviso(1, "rush", """{"ends_at":"${fim(0)}","hours":3}""", null), null, agora))
    listOf("{}", """{"ends_at":"lixo","hours":null}""").forEach { assertNull(avisos.montar(aviso(1, "rush", it, null), null, agora)) }
  }
  @Test fun rushTemChaveNosAjustes() {
    val a = aviso(1, "rush", """{"ends_at":"${fim(180)}","hours":3}""", null)
    assertEquals(TipoAviso.RUSH, tipoDe(a)); assertTrue(TipoAviso.RUSH.padrao)
    val e = EscolhasAviso()
    assertEquals(1, paraMostrar(listOf(a), e, emptyMap(), "a").size)
    assertEquals(0, paraMostrar(listOf(a), e.copy(ligados = e.ligados - TipoAviso.RUSH), emptyMap(), "a").size)
  }

  // Efeitos

  @Test fun cartaoMostraOValorJaDobrado() {
    principal(comRush())
    rolarAte("Concluir: Estender as roupas no varal")
    tela.onNodeWithText("22").assertExists()
    assertEquals("o riscado não é lido", 0, tela.onAllNodes(hasText("11")).fetchSemanticsNodes().size)
  }
  private fun diferenca(a: Bitmap, b: Bitmap): Double {
    var n = 0; var total = 0
    for (y in 0 until minOf(a.height, b.height) step 4) for (x in 0 until minOf(a.width, b.width) step 4) { total++; if (a.getPixel(x, y) != b.getPixel(x, y)) n++ }
    return n.toDouble() / total
  }
  private fun brilho(b: Bitmap): Double {
    var s = 0.0; var n = 0
    for (y in 0 until b.height step 4) for (x in 0 until b.width step 4) { n++; s += android.graphics.Color.luminance(b.getPixel(x, y)) }
    return s / n
  }
  private val faixa get() = tela.onAllNodesWithContentDescription("Bonus Rush: pontos em dobro", substring = true)

  @Test fun semRushNadaMuda() { principal(); foto("rush-desligado"); assertEquals(0, faixa.fetchSemanticsNodes().size) }
  @Test fun faixaLidaPeloLeitorDeTela() {
    principal(comRush())
    tela.onNodeWithContentDescription("Bonus Rush: pontos em dobro. Faltam 2 horas e 14 minutos.").assertIsDisplayed()
  }
  @Test fun rushQueAcabouNaoDesenha() { principal(comRush(rush(-300, -10))); assertEquals(0, faixa.fetchSemanticsNodes().size) }
  @Test fun animaATelaDeVerdade() {
    principal(comRush())
    val quadros = (0..7).map { i -> tempo.floatValue = 6f + i * 0.11f; foto("rush-quadro-$i") }
    quadros.zipWithNext().forEachIndexed { i, (a, b) -> assertTrue("quadro $i parado", diferenca(a, b) > 0.02) }
  }
  @Test fun naoPiscaATela() {
    principal(comRush())
    // Fotossensibilidade: a claridade geral não pode oscilar como um estrobo, em nenhum dos dois temas.
    val l = (0 until 30).map { i -> tempo.floatValue = 6f + i / 30f; tela.waitForIdle(); brilho(tela.onAllNodes(isRoot()).onLast().captureToImage().asAndroidBitmap()) }
    assertTrue("oscila ${l.max() - l.min()}", l.max() - l.min() < 0.05)
  }
  @Test fun entradaNaoPiscaETermina() {
    tempo.floatValue = 0f
    principal(comRush())
    val l = (0..24).map { i -> tempo.floatValue = i / 12f; if (i % 4 == 0) foto("rush-entrada-$i"); brilho(foto("rush-entrada")) }
    val sobe = l.zipWithNext().count { (a, b) -> b - a > 0.08 }
    assertTrue("$sobe clarões na entrada", sobe <= 1)
  }
  @Test fun efeitosNaoRoubamOToque() {
    principal(comRush())
    rolarAte("Concluir: Estender as roupas no varal")
    tela.onNodeWithContentDescription("Concluir: Estender as roupas no varal").performClick()
    noDialogo("Quem fez?").assertIsDisplayed()
  }
  @Test fun capturasClaro() { principal(comRush(), escuro = false); foto("rush-claro") }
  @Test fun capturasFonteGrande() {
    principal(comRush(), fonte = 2f); foto("rush-fonte200")
    assertEquals(1, faixa.fetchSemanticsNodes().size)
  }
  @Test @Config(qualifiers = "w320dp-h640dp-xhdpi") fun capturasTelaPequena() { principal(comRush()); foto("rush-320") }
  @Test fun capturasReta() { principal(comRush(rush(-170, 6))); foto("rush-reta-final") }
  @Test fun concluirNoRushSoltaAFesta() {
    principal(comRush())
    concluir("Estender as roupas no varal")
    marcar("Marina (você)").performClick()
    noDialogo("Concluir").performClick()
    tela.onNodeWithContentDescription("Mais 22 pontos em dobro").assertExists()
    tempo.floatValue += 0.35f; foto("rush-festa")
    tempo.floatValue += 3f; tela.waitForIdle()
    assertEquals("a festa termina", 0, tela.onAllNodesWithContentDescription("Mais 22 pontos em dobro").fetchSemanticsNodes().size)
  }
  @Test fun concluirForaDoRushNaoTemFesta() {
    principal()
    concluir("Estender as roupas no varal")
    marcar("Beto").performClick()
    noDialogo("Concluir").performClick()
    assertEquals(0, tela.onAllNodesWithContentDescription("em dobro", substring = true).fetchSemanticsNodes().size)
  }
  @Test fun animacoesDesligadasNoAndroidSaoRespeitadas() {
    assertTrue(animacoesLigadas(app))
    Settings.Global.putFloat(app.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
    assertFalse(animacoesLigadas(app))
  }
  @Test fun novidadesDaVersao() {
    assertEquals(listOf("Quem fez?", "Bonus Rush"), novidadesDesde(4, 5).map { it.titulo })
    assertEquals(listOf("Pontos sorteados", "Multiplicadores e valor oculto", "Tarefas Bônus", "Temporadas", "Sem IA no aparelho"),
      novidadesDesde(5, 6).map { it.titulo })
    assertEquals(listOf("Prejuízo dividido", "Valor surpresa"), novidadesDesde(6, 7).map { it.titulo })
    assertEquals(listOf("Histórico do grupo", "Medalha na tarefa"), novidadesDesde(8, 9).map { it.titulo })
    assertEquals(listOf("Tarefa no extrato", "Arraste entre as abas"), novidadesDesde(9, 10).map { it.titulo })
    assertEquals(listOf("Profissional a partir de 550"), novidadesDesde(10, 11).map { it.titulo })
    assertEquals(11, BuildConfig.VERSION_CODE); assertEquals("0.8.2", BuildConfig.VERSION_NAME.substringBefore('-'))
  }
}
