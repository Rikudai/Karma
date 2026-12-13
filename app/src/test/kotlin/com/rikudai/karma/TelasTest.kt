package com.rikudai.karma

import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.isToggleable
import com.rikudai.karma.ui.SugestaoDeTarefas
import com.rikudai.karma.palavras.Detector
import com.rikudai.karma.dados.Nota
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rikudai.karma.ui.Ranking
import com.rikudai.karma.dados.Afetado
import com.rikudai.karma.dados.Agenda
import com.rikudai.karma.dados.Evento
import com.rikudai.karma.dados.Grupo
import com.rikudai.karma.dados.ItemHistorico
import com.rikudai.karma.dados.Lista
import com.rikudai.karma.dados.Membro
import com.rikudai.karma.dados.Painel
import com.rikudai.karma.dados.Perfil
import com.rikudai.karma.dados.Proxima
import com.rikudai.karma.dados.Realizada
import com.rikudai.karma.dados.Saldo
import com.rikudai.karma.dados.Tarefa
import com.rikudai.karma.dados.Titulo
import com.rikudai.karma.dados.TituloGanho
import com.rikudai.karma.dominio.Tipo
import com.rikudai.karma.ui.AgendaDoGrupo
import com.rikudai.karma.ui.Entrada
import com.rikudai.karma.ui.EntrarDeTeste
import com.rikudai.karma.ui.Formulario
import com.rikudai.karma.ui.FormularioTarefa
import com.rikudai.karma.ui.MeuPerfil
import com.rikudai.karma.ui.Pessoas
import com.rikudai.karma.ui.Realizadas
import com.rikudai.karma.ui.TemaKarma
import java.io.File
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xhdpi", application = android.app.Application::class)
class TelasTest {
  @get:Rule val tela = createAndroidComposeRule<ComponentActivity>()
  private val agora = Instant.now()
  private fun daqui(min: Long) = agora.plusSeconds(min * 60).toString()
  private val g = Grupo("g", "Nossa casa", "a")
  private val painel = Painel(
    eu = "a", grupos = listOf(g), membros = listOf(Membro("g", "a"), Membro("g", "b")),
    perfis = listOf(Perfil("a", "Marina", titulo = "mestre_limpeza"), Perfil("b", "Beto")),
    saldos = listOf(Saldo("a", 1260.0, 130.0, "profissional"), Saldo("b", 40.0, 190.0, "amador")),
    listas = listOf(Lista("l", "g", "Casa"), Lista("m", "g", "Mercado")),
    tarefas = listOf(
      Tarefa("1", "l", "g", "b", "Lavar a louça do jantar", "cozinha", 20, "litert", daqui(-100), daqui(80)),
      Tarefa("2", "l", "g", "a", "Trocar a lâmpada do quarto", "manutencao", 12, "regras", daqui(-5)),
      Tarefa("3", "m", "g", "a", "Tirar o lixo", "limpeza", 6, "litert", daqui(-700), daqui(40), agenda = "s")),
    agendas = listOf(Agenda("s", "l", "g", "a", "Tirar o lixo", "limpeza", 1, 1, 3, 6, "litert", "semanal", listOf(2), null,
      "2026-11-30", null, "08:00:00", "hora", "23:59:00")),
    titulos = listOf(Titulo("mestre_limpeza", "Mestre da limpeza", null, "tipo", "limpeza", 11, 1),
      Titulo("varal", "Rei do varal", "Rainha do varal", "tipo", "lavanderia", 11, 3)),
    ganhos = listOf(TituloGanho("a", "mestre_limpeza"), TituloGanho("a", "varal")))

  private fun mostrar(nome: String, escuro: Boolean = true, fonte: Float = 1f, conteudo: @Composable () -> Unit) {
    tela.setContent {
      val d = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(d.density, fonte)) {
        TemaKarma(escuro) { Surface(Modifier.fillMaxSize()) { conteudo() } }
      }
    }
    foto(nome)
  }
  private fun foto(nome: String) {
    tela.waitForIdle()
    File("build/capturas").mkdirs()
    File("build/capturas/$nome.png").outputStream().use {
      tela.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
    }
  }

  @Test fun entrar() {
    var dados: Pair<String, String>? = null
    var google = 0
    mostrar("entrar") { Entrada(false, { google++ }) { EntrarDeTeste(false) { e, s -> dados = e to s } } }
    tela.onNodeWithText("Entrar com Google").performClick()
    assertEquals(1, google)
    tela.onNodeWithText("E-mail").assertDoesNotExist()
    tela.onNodeWithText("Usar conta de teste").performClick()
    foto("entrar-teste")
    tela.onNodeWithText("Entrar com a conta de teste").assertIsNotEnabled()
    tela.onNodeWithText("E-mail").performTextInput("a@b.c")
    tela.onNodeWithText("Senha").performTextInput("segredo")
    tela.onNodeWithText("Entrar com a conta de teste").performClick()
    assertEquals("a@b.c" to "segredo", dados)
  }

  @Test fun agenda() {
    mostrar("agenda") {
      AgendaDoGrupo(painel, g, listOf(Proxima("s", "Tirar o lixo", 6, daqui(2000), daqui(2900))), false, { _, _ -> }, {}, {}, {})
    }
    tela.onNodeWithText("Toda ter, das 08:00 às 23:59").assertIsDisplayed()
    tela.onNodeWithContentDescription("Opções de Tirar o lixo").performClick()
    tela.onNodeWithText("Pular a próxima").assertIsDisplayed()
  }

  @Test fun pessoas() {
    mostrar("pessoas") { Pessoas(painel, g, false, { _, _ -> }, {}, {}, {}) }
    tela.onNodeWithText("Mestre da limpeza").assertIsDisplayed()
    tela.onNodeWithText("Convidar por e-mail").assertIsDisplayed()
  }

  @Test fun perfil() {
    var usado: Pair<String?, Boolean>? = null
    mostrar("perfil") { MeuPerfil(painel, listOf(Evento(1, "conclusao", 20.0, -6.5, daqui(-60)), Evento(2, "perda", 0.0, 45.0, daqui(-900))), false) { s, a -> usado = s to a } }
    tela.onNodeWithText("+1260 positivo").assertExists()
    tela.onNodeWithText("−130 negativo").assertExists()
    tela.onNodeWithText("Rainha").performClick()
    assertEquals("varal" to true, usado)
  }

  @Test fun avisoDeQueda() {
    mostrar("perfil-queda") { MeuPerfil(painel.copy(saldos = listOf(Saldo("a", 520.0, 0.0, "profissional"))), emptyList(), false) { _, _ -> } }
    tela.onNodeWithText("Faltam 20 pontos para você cair para Gente Boa.").assertIsDisplayed()
  }

  /** O nível na tela é o que o servidor gravou: com 520, quem já era Profissional continua, e quem não era não entra. */
  @Test fun nivelEntre500e549SegueOServidor() {
    fun com(categoria: String) = painel.copy(saldos = listOf(Saldo("a", 520.0, 0.0, categoria), Saldo("b", 520.0, 0.0, categoria)))
    fun nome(texto: String) = tela.onAllNodesWithText(texto).fetchSemanticsNodes().size

    var p by mutableStateOf(com("profissional"))
    var aba by mutableStateOf("perfil")
    mostrar("nivel-520-profissional") {
      when (aba) {
        "perfil" -> MeuPerfil(p, emptyList(), false) { _, _ -> }
        "pessoas" -> Pessoas(p, g, false, { _, _ -> }, {}, {}, {})
        else -> Ranking(p) {}
      }
    }
    assertEquals(1, nome("Profissional")); assertEquals(0, nome("Gente Boa"))
    tela.onNodeWithText("Faltam 20 pontos para você cair para Gente Boa.").assertIsDisplayed()
    aba = "pessoas"; tela.waitForIdle()
    assertEquals("Beto sem título mostra o nível", 1, nome("Profissional"))
    aba = "ranking"; tela.waitForIdle()
    tela.onNodeWithText("Seu saldo: +520. Você está no topo.").assertIsDisplayed()

    p = com("gente_boa"); aba = "perfil"; tela.waitForIdle()
    foto("nivel-520-gente-boa")
    assertEquals(0, nome("Profissional")); assertEquals(1, nome("Gente Boa"))
    tela.onNodeWithText("para você cair", substring = true).assertDoesNotExist()
    aba = "pessoas"; tela.waitForIdle()
    assertEquals(1, nome("Gente Boa"))
    aba = "ranking"; tela.waitForIdle()
    tela.onNodeWithText("Seu saldo: +520. Faltam 30 pontos para Profissional.").assertIsDisplayed()
  }

  @Test fun realizadas() {
    mostrar("realizadas", escuro = false) {
      Realizadas(painel, listOf(Realizada("1", "a", "g", "Varrer a sala", "limpeza", 11, 11, daqui(-30)), Realizada("2", "b", "g", "Fazer o almoço", "cozinha", 45, 40, daqui(-1600))))
    }
    tela.onNodeWithText("Fazer o almoço").assertDoesNotExist()
    tela.onNodeWithText("Dos grupos").performClick()
    tela.onNodeWithText("Fazer o almoço").assertIsDisplayed()
  }

  @Test fun historicoDosGrupos() {
    val minhas = listOf(Realizada("1", "a", "g", "Varrer a sala", "limpeza", 11, 11, daqui(-30), "t1"))
    val historico = listOf(
      ItemHistorico("t1", "g", "Varrer a sala", "limpeza", "concluida", daqui(-30), pessoas = listOf(Afetado("a", 11, listOf("mestre_limpeza")))),
      ItemHistorico("t2", "g", "Regar as plantas", "animais", "perdida", daqui(-60),
        pessoas = listOf(Afetado("a", 8), Afetado("b", 8, listOf("varal", "titulo_de_versao_nova")))),
      ItemHistorico("t3", "g", "Sugestão do dia", "outros", "perdida", daqui(-90), bonus = true),
      // Antigo, de quem já saiu do grupo, e sem dados de quem foi afetado: não quebra.
      ItemHistorico("t4", "g", "Lavar o carro", "outros", "concluida", daqui(-120), pessoas = listOf(Afetado("z", 15))),
      ItemHistorico("t5", "g", "Passar pano", "limpeza", "concluida", daqui(-150)))
    mostrar("historico-minhas", escuro = false) { Realizadas(painel, minhas, historico) }
    tela.onNodeWithContentDescription("Desbloqueou o título Mestre da limpeza").assertIsDisplayed()
    tela.onNodeWithText("Dos grupos").performClick()
    foto("historico-grupos")
    tela.onNodeWithText("Regar as plantas").assertIsDisplayed()
    tela.onNodeWithText("Beto").assertIsDisplayed()
    assertEquals(2, tela.onAllNodesWithText("−8").fetchSemanticsNodes().size)
    tela.onNodeWithContentDescription("Desbloqueou o título Rei do varal").assertIsDisplayed()
    tela.onNodeWithText("Bônus: ninguém perdeu pontos").assertIsDisplayed()
    tela.onNodeWithText("Quem saiu do grupo").performScrollTo().assertIsDisplayed()
    tela.onNodeWithText("+15").assertIsDisplayed()
    tela.onNodeWithText("Passar pano").performScrollTo().assertIsDisplayed()
  }

  @Test fun historicoVazio() {
    mostrar("historico-vazio") { Realizadas(painel, emptyList(), emptyList()) }
    tela.onNodeWithText("Dos grupos").performClick()
    tela.onNodeWithText("Nada no histórico ainda").assertIsDisplayed()
  }

  @Test fun historicoLidoDoServidor() {
    val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; explicitNulls = true }
    val itens = json.decodeFromString<List<ItemHistorico>>("""[
      {"task_id":"t","group_id":"g","title":"Louça","type":"cozinha","status":"perdida","closed_at":"2026-12-01T15:01:00+00:00",
       "bonus":false,"people":[{"user_id":"a","points":10,"titles":["socio_sofa"]},{"user_id":"b","points":10,"titles":[]}]},
      {"task_id":"u","group_id":"g","title":"Lixo","type":"limpeza","status":"concluida","closed_at":"2026-12-01T15:00:00+00:00",
       "bonus":false,"people":[]}]""")
    assertEquals(listOf(Afetado("a", 10, listOf("socio_sofa")), Afetado("b", 10)), itens[0].pessoas)
    assertEquals(true, itens[0].perdida)
    assertEquals(emptyList<Afetado>(), itens[1].pessoas)
  }

  private val detector by lazy { Detector(File("src/main/assets/palavras.json").readText()) }

  @Test fun novaTarefaRepetida() {
    var salvo: Pair<Formulario, Nota>? = null
    mostrar("nova-inicio") {
      FormularioTarefa(painel, g, false, false, Formulario.novo("l", LocalDate.now()), detector, voltar = {}) { f, a -> salvo = f to a }
    }
    tela.onNodeWithText("Criar tarefa").assertDoesNotExist()
    tela.onNodeWithText("O que precisa ser feito?").performTextInput("Tirar o lixo")
    tela.waitForIdle()
    tela.onNodeWithText("pontos", substring = true).assertDoesNotExist()
    foto("nova-agora")
    tela.onNodeWithText("Repetir").performScrollTo().performClick()
    tela.onNodeWithText("Agendar tarefa").performScrollTo().performClick()
    assertNull(salvo)
    tela.onNodeWithText("Escolha pelo menos um dia da semana.").assertExists()
    tela.onNodeWithText("ter").performScrollTo().performClick()
    foto("nova-repetir")
    tela.onNodeWithText("Agendar tarefa").performScrollTo().performClick()
    assertNotNull(salvo)
    assertEquals(listOf("Tirar o lixo", 2, listOf(2), "08:00", "23:59"), salvo!!.first.let { listOf(it.titulo, it.quando, it.dias, it.hora, it.horaFim) })
    assertEquals(listOf("lixo"), salvo!!.second.receita.objetos)
  }

  @Test fun valorEAdjetivosNaoAparecemAntesDeCriar() {
    var salvo: Nota? = null
    mostrar("nova-sem-valor") {
      FormularioTarefa(painel, g, false, false, Formulario.novo("l", LocalDate.now()), detector, voltar = {}) { _, a -> salvo = a }
    }
    tela.onNodeWithText("Quanto ela vale você descobre depois de criar", substring = true).assertExists()
    tela.onNodeWithText("O que precisa ser feito?").performTextInput("Levar o lixo bem pesado pra fora")
    tela.onNodeWithText("pontos", substring = true).assertDoesNotExist()
    tela.onNodeWithText("O que pesa", substring = true).assertDoesNotExist()
    tela.onNodeWithText("Pesado", substring = true).assertDoesNotExist()
    tela.onNodeWithText("Criar tarefa").performScrollTo().performClick()
    // O app leu o adjetivo sozinho e mandou para o servidor sortear.
    assertEquals(listOf("pesado"), salvo?.receita?.mods?.map { it.id })
  }

  @Test fun sugestaoDeTarefas() {
    var pedido: Pair<String, Boolean>? = null
    mostrar("sugestao") { SugestaoDeTarefas(painel, false) { g, l -> pedido = g to l } }
    // Com um grupo só, a linha do switch também se chama "Sugestão de tarefas".
    tela.onAllNodesWithText("Sugestão de tarefas").onFirst().assertIsDisplayed()
    tela.onNode(isToggleable()).performClick()
    assertEquals("g" to false, pedido)
  }
}
