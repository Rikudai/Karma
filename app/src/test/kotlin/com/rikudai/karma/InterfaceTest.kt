package com.rikudai.karma

import androidx.compose.ui.test.SemanticsMatcher
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color as Cor
import android.util.Base64
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import com.rikudai.karma.avisos.textoDe
import com.rikudai.karma.dados.Aviso
import com.rikudai.karma.dados.Cache
import com.rikudai.karma.dados.Foto
import com.rikudai.karma.dados.Fotos
import com.rikudai.karma.dados.Preferencias
import com.rikudai.karma.dados.VersaoFoto
import com.rikudai.karma.dominio.Tipo
import com.rikudai.karma.ui.CoresKarma
import com.rikudai.karma.ui.Estado
import com.rikudai.karma.ui.Revelacao
import com.rikudai.karma.ui.Formulario
import com.rikudai.karma.ui.LocalFotos
import com.rikudai.karma.ui.LocalKarma
import com.rikudai.karma.ui.Principal
import com.rikudai.karma.ui.TemaKarma
import com.rikudai.karma.ui.icone
import com.rikudai.karma.ui.porUrgencia
import com.rikudai.karma.ui.criada
import com.rikudai.karma.ui.prejuizo
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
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

/** Interface 0.2: grupo padrão, lista de tarefas, responsável, perdida, IA ao abrir, cores e ícones. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xhdpi", application = android.app.Application::class)
class InterfaceTest {
  @get:Rule val tela = createAndroidComposeRule<ComponentActivity>()
  @get:Rule val pasta = TemporaryFolder()

  /** Desenha todas as janelas abertas, com menus e diálogos por cima, como no celular. */
  private fun foto(nome: String) {
    tela.waitForIdle()
    File("build/capturas").mkdirs()
    val global = Class.forName("android.view.WindowManagerGlobal").run { getMethod("getInstance").invoke(null) to this }
    @Suppress("UNCHECKED_CAST")
    val janelas = global.second.getDeclaredField("mViews").apply { isAccessible = true }.get(global.first) as List<View>
    val base = janelas.first()
    val b = Bitmap.createBitmap(base.width, base.height, Bitmap.Config.ARGB_8888)
    val c = Canvas(b)
    tela.runOnUiThread {
      janelas.forEach { v ->
        val lp = v.layoutParams as WindowManager.LayoutParams
        if (lp.flags and WindowManager.LayoutParams.FLAG_DIM_BEHIND != 0) c.drawColor(Cor.argb(150, 0, 0, 0))
        val centro = lp.gravity and Gravity.HORIZONTAL_GRAVITY_MASK == Gravity.CENTER_HORIZONTAL
        c.save()
        c.translate(if (centro) (b.width - v.width) / 2f else lp.x.toFloat(),
          if (lp.gravity and Gravity.VERTICAL_GRAVITY_MASK == Gravity.CENTER_VERTICAL) (b.height - v.height) / 2f else lp.y.toFloat())
        v.draw(c)
        c.restore()
      }
    }
    File("build/capturas/$nome.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
  }
  private fun mostrar(escuro: Boolean = true, fonte: Float = 1f, c: @Composable () -> Unit) = tela.setContent {
    CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fonte)) { TemaKarma(escuro) { c() } }
  }
  private fun app(e: Estado = Amostra.estado(), escuro: Boolean = true, fonte: Float = 1f) = mostrar(escuro, fonte) { AppDemo(e) }
  private lateinit var vm: AcoesDemo
  private fun principal(e: Estado = Amostra.estado()) {
    vm = AcoesDemo(e)
    mostrar { Surface(Modifier.fillMaxSize()) { CompositionLocalProvider(LocalFotos provides vm.e.fotos) { Principal(vm.e, vm.e.painel!!, vm, {}, { _, _ -> }, {}, {}) } } }
  }
  private fun tarefa(id: String) = vm.e.painel!!.tarefas.firstOrNull { it.id == id }
  private fun rolarAte(descricao: String) = tela.onAllNodes(hasScrollAction() and !hasTestTag("abas")).onFirst().performScrollToNode(hasContentDescription(descricao))
  private fun noDialogo(texto: String) = tela.onNode(hasText(texto) and hasAnyAncestor(isDialog()))

  // Grupo

  @Test fun abreDentroDoGrupoPadrao() {
    app(Amostra.estado().copy(grupoPadrao = "f"))
    tela.onNodeWithText("Família Souza").assertIsDisplayed()
    tela.onNodeWithText("Ligar para a vó").assertIsDisplayed()
    tela.onNodeWithText("Tirar o lixo").assertDoesNotExist()
  }

  @Test fun semPadraoAbreNoPrimeiroGrupo() {
    app(Amostra.estado().copy(grupoPadrao = null))
    tela.onNodeWithText("Nossa casa").assertIsDisplayed()
  }

  @Test fun padraoQueSumiuNaoDeixaTelaVazia() {
    app(Amostra.estado().copy(grupoPadrao = "excluido"))
    tela.onNodeWithText("Nossa casa").assertIsDisplayed()
  }

  @Test fun trocaDeGrupoPelaListaNoTopoSemMudarOPadrao() {
    principal()
    tela.onNodeWithText("Nossa casa").performClick()
    foto("menu-grupos")
    tela.onNodeWithText("Família Souza").performClick()
    tela.onNodeWithText("Ligar para a vó").assertIsDisplayed()
    assertEquals("g", vm.e.grupoPadrao)
  }

  @Test fun aEstrelaDefineOPadraoSemTrocarOGrupoAberto() {
    principal()
    tela.onNodeWithText("Nossa casa").performClick()
    tela.onNodeWithContentDescription("Nossa casa é o grupo padrão").assertExists()
    tela.onNodeWithContentDescription("Abrir o app em Família Souza").performClick()
    assertEquals("f", vm.e.grupoPadrao)
    tela.onNodeWithText("Tirar o lixo").assertExists()
  }

  // Sem teste para criar grupo pelo diálogo: no Robolectric, qualquer campo de texto dentro de Dialog nunca fica ocioso.

  @Test fun sairDoGrupoAbertoVoltaParaOutro() {
    principal()
    tela.onNodeWithText("Pessoas").performClick()
    tela.onNodeWithText("Excluir grupo").performScrollTo().performClick()
    noDialogo("Excluir").performClick()
    tela.onNodeWithText("Nossa casa").assertDoesNotExist()
    tela.onAllNodes(hasText("Família Souza")).onFirst().assertIsDisplayed()
  }

  @Test fun semGrupoMostraConviteECriacao() {
    principal(Estado(painel = Amostra.painel().copy(grupos = emptyList(), convites = listOf(Amostra.convite))))
    foto("sem-grupo")
    tela.onNodeWithText("Convite para Vizinhos").assertIsDisplayed()
    tela.onNodeWithText("Criar grupo").assertIsDisplayed()
  }

  @Test fun conviteApareceEmCimaDasTarefas() {
    principal(Amostra.estado().let { it.copy(painel = it.painel!!.copy(convites = listOf(Amostra.convite))) })
    tela.onNodeWithText("Convite para Vizinhos").assertIsDisplayed()
  }

  @Test fun preferenciaDeGrupoEPorConta() {
    val p = Preferencias(RuntimeEnvironment.getApplication())
    p.definirGrupoPadrao("a", "g")
    assertEquals("g", Preferencias(RuntimeEnvironment.getApplication()).grupoPadrao("a"))
    assertNull(p.grupoPadrao("b"))
  }

  // Lista de tarefas

  @Test fun capturas() { app(); foto("app-tarefas") }
  @Test fun capturasClaro() { app(escuro = false); foto("app-tarefas-claro") }
  @Test fun capturasFonteGrande() {
    app(fonte = 2f)
    foto("app-tarefas-fonte200")
    tela.onNodeWithContentDescription("Concluir: Tirar o lixo").assertExists()
  }
  @Test @Config(qualifiers = "w320dp-h640dp-xhdpi") fun capturasTelaPequena() { app(); foto("app-tarefas-320") }

  @Test fun concluirPedeConfirmacaoESoDepoisConclui() {
    principal()
    tela.onNodeWithContentDescription("Concluir: Lavar a louça do jantar").performClick()
    foto("app-concluir")
    assertNotNull(tarefa("1"))
    noDialogo("Concluir").performClick()
    assertNull(tarefa("1"))
  }

  @Test fun perdidaAvisaDoPrejuizoAntes() {
    principal()
    tela.onNodeWithContentDescription("Marcar como perdida: Lavar a louça do jantar").performClick()
    foto("app-perder")
    tela.onNodeWithText("você recebe 20 pontos de karma negativo, o valor cheio", substring = true).assertIsDisplayed()
    assertNotNull(tarefa("1"))
    noDialogo("Voltar").performClick()
    assertNotNull(tarefa("1"))
    tela.onNodeWithContentDescription("Marcar como perdida: Lavar a louça do jantar").performClick()
    noDialogo("Perder").performClick()
    assertNull(tarefa("1"))
    assertEquals(150.0, vm.e.painel!!.saldo("a").negative, 0.0)
    assertEquals("só quem ficou com a tarefa perde", 190.0, vm.e.painel!!.saldo("b").negative, 0.0)
  }

  @Test fun semResponsavelOGrupoTodoPerde() {
    val p = Amostra.painel()
    fun t(id: String) = p.tarefas.first { it.id == id }
    // 45 / 2 = 22,5: o aviso arredonda como o servidor, para 23.
    assertEquals("os 45 pontos viram karma negativo dividido entre as 2 pessoas do grupo, 23 pontos para cada", prejuizo(t("3"), p))
    assertEquals("só Beto recebe 6 pontos de karma negativo", prejuizo(t("2"), p))
    assertEquals("você recebe 20 pontos de karma negativo", prejuizo(t("1"), p))
    assertEquals("quem saiu não é mais responsável", "os 20 pontos viram karma negativo dividido entre as 2 pessoas do grupo, 10 pontos para cada",
      prejuizo(t("1").copy(responsavel = "x"), p))
    val sozinho = p.copy(membros = p.membros.filter { it.grupo != "g" || it.pessoa == "a" })
    assertEquals("sozinho no grupo, fica tudo com você", "você recebe 45 pontos de karma negativo", prejuizo(t("3"), sozinho))
  }

  @Test fun valorAparecePrimeiroDepoisDeCriar() {
    val p = Amostra.painel()
    val dobrada = p.tarefas.first { it.id == "3" } // 45 com x2
    assertEquals("Tarefa criada: vale 90 pontos, com x2!", criada(dobrada))
    assertEquals("Tarefa criada: vale 20 pontos.", criada(p.tarefas.first { it.id == "1" }))
    assertEquals("Tarefa criada. O valor fica escondido até ela fechar.", criada(dobrada.copy(oculta = true)))
    assertEquals("sem rede para ler a tarefa, só confirma", "Tarefa criada.", criada(null))
  }

  @Test fun botoesPequenosContinuamFaceisDeTocar() {
    principal()
    // O desenho é baixo; a área de toque é ampliada pelo Material para 48 dp.
    val n = tela.onNodeWithContentDescription("Concluir: Tirar o lixo").fetchSemanticsNode()
    val d = tela.activity.resources.displayMetrics.density
    assertTrue("desenho ${n.size.height / d} dp", n.size.height / d <= 40)
    assertTrue("toque ${n.touchBoundsInRoot.height / d} dp", n.touchBoundsInRoot.height / d >= 47.5)
  }

  @Test fun atribuirPeloCirculoMostraAFotoNaTarefa() {
    principal()
    rolarAte("Concluir: Organizar a despensa")
    rolarAte("Escolher quem faz: Compras do mês")
    tela.onNodeWithContentDescription("Escolher quem faz: Compras do mês").performClick()
    foto("app-atribuir")
    tela.onNode(hasText("Beto") and hasClickAction()).performClick()
    assertEquals("b", tarefa("3")!!.responsavel)
    tela.onNodeWithContentDescription("Beto faz: Compras do mês. Trocar").performClick()
    tela.onNodeWithText("Qualquer pessoa").performClick()
    assertNull(tarefa("3")!!.responsavel)
  }

  @Test fun minhasMostraSoAsMinhas() {
    principal()
    tela.onNodeWithText("Minhas (2)").performClick()
    foto("app-minhas")
    tela.onNodeWithText("Lavar a louça do jantar").assertIsDisplayed()
    tela.onNodeWithText("Pagar o condomínio").assertIsDisplayed()
    tela.onNodeWithText("Tirar o lixo").assertDoesNotExist()
  }

  @Test fun detalhesTrazemCancelarSoQuandoPode() {
    principal()
    tela.onNodeWithText("Tirar o lixo").performClick()
    foto("app-detalhes")
    tela.onNodeWithText("Cancelar sem prejuízo").assertDoesNotExist()
    tela.onNodeWithContentDescription("Concluir").performClick()
    noDialogo("Voltar").performClick()
  }

  @Test fun tarefaMinhaSemPrazoPodeCancelar() {
    principal()
    rolarAte("Concluir: Trocar a lâmpada do quarto")
    tela.onNodeWithText("Trocar a lâmpada do quarto").performClick()
    tela.onNodeWithText("Cancelar sem prejuízo").performClick()
    noDialogo("Cancelar tarefa").performClick()
    assertNull(tarefa("5"))
  }

  @Test fun prazoVencidoTravaOsBotoes() {
    val p = Amostra.painel().let { it.copy(tarefas = it.tarefas.take(1).map { t -> t.copy(prazoTexto = Instant.now().minusSeconds(30).toString()) }) }
    principal(Amostra.estado().copy(painel = p))
    tela.onNodeWithContentDescription("Concluir: Lavar a louça do jantar").assertIsNotEnabled()
    tela.onNodeWithContentDescription("Marcar como perdida: Lavar a louça do jantar").assertIsNotEnabled()
    tela.onNodeWithContentDescription("Marina faz: Lavar a louça do jantar. Trocar").assertIsNotEnabled()
  }

  @Test fun semInternetOuOcupadoNaoDuplica() {
    principal(Amostra.estado().copy(ocupado = true))
    tela.onNodeWithContentDescription("Concluir: Tirar o lixo").assertIsNotEnabled()
    tela.onNodeWithContentDescription("Marcar como perdida: Tirar o lixo").assertIsNotEnabled()
  }

  @Test fun ordemPorUrgencia() {
    val agora = Instant.parse("2026-12-01T12:00:00Z")
    val base = Amostra.painel().tarefas.first()
    fun t(id: String, prazo: String?) = base.copy(id = id, inicioTexto = "2026-12-01T00:00:00Z", prazoTexto = prazo)
    val r = porUrgencia(listOf(t("s", null), t("a", "2026-12-02T00:00:00Z"), t("h", "2026-12-01T23:59:59Z"), t("v", "2026-11-30T00:00:00Z")), agora, ZoneOffset.UTC)
    assertEquals(listOf("Vence hoje" to listOf("h", "v"), "Próximos dias" to listOf("a"), "Sem prazo" to listOf("s")),
      r.map { it.first to it.second.map { x -> x.id } })
  }

  // Perfil

  @Test fun realizadasFicamDentroDoPerfil() {
    app()
    tela.onNodeWithText("Realizadas").assertDoesNotExist()
    tela.onNodeWithText("Perfil").performClick()
    foto("app-perfil")
    tela.onNodeWithText("Tarefas realizadas").performClick()
    foto("app-realizadas")
    tela.onNodeWithText("Varrer a sala").assertIsDisplayed()
    tela.onNodeWithContentDescription("Voltar").performClick()
    tela.onNodeWithText("Nossa casa").assertExists()
  }

  @Test fun outrasAbas() {
    app()
    tela.onNodeWithText("Agenda").performClick(); foto("app-agenda")
    tela.onNodeWithText("com Beto", substring = true).assertExists()
    tela.onNodeWithText("Pessoas").performClick(); foto("app-pessoas")
  }

  @Test fun novaTarefaComResponsavel() {
    app()
    tela.onNodeWithContentDescription("Nova tarefa").performClick()
    tela.onNodeWithText("O que precisa ser feito?").performTextInput("Regar as plantas")
    tela.onNodeWithText("Beto").performScrollTo().performClick()
    foto("app-nova")
    tela.onNodeWithText("Criar tarefa").performScrollTo().performClick()
    rolarAte("Beto faz: Regar as plantas. Trocar")
  }

  @Test fun editarAgendaLevaOResponsavel() =
    assertEquals("b", Formulario.de(Amostra.painel().agendas.first(), LocalDate.of(2026, 12, 1)).responsavel)

  // 0.6: valor oculto, multiplicador, Bônus e temporada

  @Test fun valorOcultoMultiplicadorEBonusNaLista() {
    app()
    foto("app-06-lista")
    // A lista é preguiçosa: só existe o que está na tela, então rola até cada cartão.
    fun rolar(m: SemanticsMatcher) = tela.onAllNodes(hasScrollAction() and !hasTestTag("abas")).onFirst().performScrollToNode(m)
    rolar(hasContentDescription("Dispensar: Lavar a louça"))
    tela.onNodeWithContentDescription("Dispensar: Lavar a louça").assertExists()
    tela.onAllNodesWithText("Bônus").onFirst().assertExists()
    rolar(hasContentDescription("Concluir: Compras do mês"))
    tela.onNodeWithContentDescription("Pontos multiplicados por x2", useUnmergedTree = true).assertExists()
    rolar(hasContentDescription("Concluir: Organizar a despensa"))
    tela.onAllNodesWithContentDescription("Valor oculto", useUnmergedTree = true).onFirst().assertExists()
  }

  @Test fun placarDaTemporadaComCoroaEChifres() {
    app()
    tela.onNodeWithText("Temporada de Dezembro").assertIsDisplayed()
    tela.onNodeWithContentDescription("Marina, coroa da temporada", substring = true).assertExists()
    tela.onNodeWithContentDescription("Beto, chifres da temporada", substring = true).assertExists()
  }

  @Test fun revelacaoApareceEFecha() {
    app(Amostra.estado().copy(revelar = Revelacao("8", "Organizar a despensa", 37, perdida = false, ganho = 37)))
    foto("app-06-revelacao")
    tela.onNodeWithText("Valor revelado!").assertIsDisplayed()
    tela.onNodeWithText("Legal").performClick()
    tela.onNodeWithText("Valor revelado!").assertDoesNotExist()
  }

  @Test fun revelacaoVistaFicaGuardada() {
    val p = Preferencias(RuntimeEnvironment.getApplication())
    assertTrue(!p.revelacaoVista("x"))
    p.marcarRevelacao("x")
    assertTrue(Preferencias(RuntimeEnvironment.getApplication()).revelacaoVista("x"))
  }

  // Cores e ícones

  @Test fun cadaTipoTemIconeECorProprios() {
    assertEquals(Tipo.entries.size, Tipo.entries.map { it.icone }.toSet().size)
    lateinit var escuro: CoresKarma
    lateinit var claro: CoresKarma
    lateinit var texto: List<Color>
    tela.setContent {
      TemaKarma(true) { escuro = LocalKarma.current; texto = listOf(androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant) }
      TemaKarma(false) { claro = LocalKarma.current; texto = texto + androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant }
    }
    tela.waitForIdle()
    listOf(escuro to texto[0], claro to texto[1]).forEach { (k, secundaria) ->
      assertEquals(Tipo.entries.size, Tipo.entries.map { k.de(it) }.toSet().size)
      Tipo.entries.forEach { t ->
        val fundo = k.cartao(t)
        fun exige(nome: String, c: Color, sobre: Color, minimo: Double) =
          assertTrue("$t $nome ${contraste(c, sobre)}", contraste(c, sobre) >= minimo)
        exige("ícone no selo", k.sobreTipo, k.de(t), 4.5)
        exige("pontos no cartão", k.de(t), fundo, 4.5)
        exige("texto secundário", secundaria, fundo, 4.5)
        exige("perdida", k.negativo, fundo, 4.5)
        exige("urgente", k.urgente, fundo, 4.5)
      }
    }
  }
  private fun contraste(a: Color, b: Color): Double {
    val (x, y) = listOf(a.luminance(), b.luminance()).sortedDescending()
    return (x + 0.05) / (y + 0.05)
  }

  @Test fun pacoteDeIcones() { mostrar { Pacote() }; foto("icones") }
  @Test fun pacoteDeIconesClaro() { mostrar(escuro = false) { Pacote() }; foto("icones-claro") }

  // Fotos

  private fun imagem(w: Int, h: Int) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
    for (x in 0 until w) for (y in 0 until h) setPixel(x, y, Cor.rgb(x * 7 % 256, y * 13 % 256, (x * y) % 256))
  }

  @Test fun fotoSaiQuadradaPequenaEEmJpeg() {
    val b = Base64.decode(Fotos.comprimir(imagem(640, 360))!!, Base64.DEFAULT)
    assertTrue("${b.size}", b.size in 100..30_000)
    assertEquals(listOf(0xFF, 0xD8, 0xFF), b.take(3).map { it.toInt() and 0xFF })
    val lida = BitmapFactory.decodeByteArray(b, 0, b.size)
    assertEquals(192 to 192, lida.width to lida.height)
  }

  @Test fun imagemEstranhaNaoAbre() {
    assertNull(Fotos.abrir(byteArrayOf(1, 2, 3)))
    val s = java.io.ByteArrayOutputStream()
    Bitmap.createBitmap(2000, 10, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 50, s)
    assertNull(Fotos.abrir(s.toByteArray()))
  }

  @Test fun fotoSoBaixaQuandoMudaEFuncionaSemRede() = runBlocking {
    var pedidos = 0
    var rede = true
    val jpeg = Fotos.comprimir(imagem(200, 200))!!
    var em = "2026-11-29T10:00:00.1+00:00"
    val f = Fotos(pasta.root) { quem -> pedidos++; if (!rede) throw IOException(); quem.map { Foto(it, jpeg, em) } }
    assertEquals(setOf("b"), f.ler(listOf(VersaoFoto("b", em))) { true }.keys)
    assertEquals(setOf("b"), f.ler(listOf(VersaoFoto("b", em))) { true }.keys)
    assertEquals(1, pedidos)
    em = "2026-11-29T11:00:00.2+00:00"
    f.ler(listOf(VersaoFoto("b", em))) { true }
    assertEquals(2, pedidos)
    assertEquals(1, pasta.root.listFiles()!!.size)
    rede = false
    assertEquals(setOf("b"), f.ler(listOf(VersaoFoto("b", em), VersaoFoto("c", em))) { true }.keys)
  }

  @Test fun sairApagaAsFotosENaoGravaDepois() = runBlocking {
    val f = Fotos(pasta.root) { listOf(Foto("b", Fotos.comprimir(imagem(200, 200))!!, "1")) }
    f.ler(listOf(VersaoFoto("b", "1"))) { true }
    Cache(pasta.root).limpar()
    assertEquals(0, pasta.root.listFiles()!!.size)
    f.ler(listOf(VersaoFoto("b", "1"))) { false }
    assertEquals(0, pasta.root.listFiles()!!.size)
  }

  // Avisos

  private fun aviso(kind: String, json: String) = textoDe(Aviso(1, kind, "t", Json.parseToJsonElement(json).jsonObject), Instant.now())!!

  @Test fun textosDosAvisosNovos() {
    fun t(k: String, j: String) = aviso(k, j).let { listOf(it.assunto, it.titulo, it.corpo) }
    assertEquals(listOf("Nova para você", "Louça", "20 pontos · Casa"), t("tarefa_nova", """{"title":"Louça","points":20,"group":"Casa","deadline_at":null,"yours":true}"""))
    assertEquals(listOf("Nova tarefa", "Louça", "20 pontos · Casa"), t("tarefa_nova", """{"title":"Louça","points":20,"group":"Casa"}"""))
    assertEquals(listOf("Ana deixou com você", "Louça", "1 ponto"), t("tarefa_atribuida", """{"by":"Ana","title":"Louça","points":1,"deadline_at":null}"""))
    assertEquals(listOf("Tarefa concluída", "Ana concluiu", "Louça · +20 pontos"), t("tarefa_concluida", """{"by":"Ana","title":"Louça","awarded":20}"""))
    fun perda(j: String) = t("tarefa_perdida", j)[2]
    assertEquals("Ana marcou como perdida. Todos do grupo receberam 20 pontos de karma negativo.", perda("""{"by":"Ana","title":"Louça","points":20}"""))
    assertEquals("O prazo acabou. Todos do grupo receberam 20 pontos de karma negativo.", perda("""{"by":null,"who":null,"mine":true,"title":"Louça","points":20}"""))
    assertEquals("O prazo acabou. O grupo dividiu 20 pontos: 10 pontos de karma negativo para cada.",
      perda("""{"by":null,"who":null,"mine":true,"title":"Louça","points":10,"total":20,"people":2}"""))
    assertEquals("O prazo acabou. Você recebeu 20 pontos de karma negativo.", perda("""{"by":null,"who":"Beto","mine":true,"title":"Louça","points":20}"""))
    assertEquals("Ana marcou como perdida. Beto recebeu 20 pontos de karma negativo.", perda("""{"by":"Ana","who":"Beto","mine":false,"title":"Louça","points":20}"""))
    assertEquals(listOf("Título lendário desbloqueado", "Fênix"), t("titulo", """{"slug":"fenix","name":"Fênix","tier":"lendario"}""").take(2))
  }
}
