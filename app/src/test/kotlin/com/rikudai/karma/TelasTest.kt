package com.rikudai.karma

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
import com.rikudai.karma.dados.Agenda
import com.rikudai.karma.dados.Convite
import com.rikudai.karma.dados.Evento
import com.rikudai.karma.dados.Grupo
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
import com.rikudai.karma.dominio.Motor
import com.rikudai.karma.dominio.Tipo
import com.rikudai.karma.ia.Avaliacao
import com.rikudai.karma.ia.EstadoModelo
import com.rikudai.karma.ia.EstadoNano
import com.rikudai.karma.ui.AgendaDoGrupo
import com.rikudai.karma.ui.CartaoIa
import com.rikudai.karma.ui.Entrar
import com.rikudai.karma.ui.Formulario
import com.rikudai.karma.ui.FormularioTarefa
import com.rikudai.karma.ui.Grupos
import com.rikudai.karma.ui.MeuPerfil
import com.rikudai.karma.ui.Pessoas
import com.rikudai.karma.ui.Realizadas
import com.rikudai.karma.ui.Tarefas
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
    ganhos = listOf(TituloGanho("a", "mestre_limpeza"), TituloGanho("a", "varal")),
    convites = listOf(Convite("c", "Família", "Clara")))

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
    mostrar("entrar") { Entrar(false) { e, s -> dados = e to s } }
    tela.onNodeWithText("Entrar").assertIsNotEnabled()
    tela.onNodeWithText("E-mail").performTextInput("a@b.c")
    tela.onNodeWithText("Senha").performTextInput("segredo")
    tela.onNodeWithText("Entrar").performClick()
    assertEquals("a@b.c" to "segredo", dados)
  }

  @Test fun grupos() {
    var aceito: String? = null
    mostrar("grupos") { Grupos(painel, false, {}, {}, { aceito = it }, {}) }
    tela.onNodeWithText("Convite para Família").assertIsDisplayed()
    tela.onNodeWithText("Entrar no grupo").performClick()
    assertEquals("c", aceito)
    tela.onNodeWithContentDescription("Profissional", useUnmergedTree = true).assertExists()
  }

  @Test fun gruposVazio() = mostrar("grupos-vazio", escuro = false) { Grupos(Painel("a"), false, {}, {}, {}, {}) }

  @Test fun tarefasPedemConfirmacao() {
    var feita: Tarefa? = null
    mostrar("tarefas") { Tarefas(painel, g, false, agora, { feita = it }, {}, {}) }
    tela.onAllNodesWithText("Concluir")[1].performClick()
    assertNull(feita)
    foto("tarefas-confirmar")
    tela.onNodeWithText("Concluir e ganhar 9 pontos?").assertIsDisplayed()
    tela.onAllNodesWithText("Concluir").let { it[it.fetchSemanticsNodes().lastIndex].performClick() }
    assertEquals("1", feita?.id)
  }

  @Test fun tarefasClaro() = mostrar("tarefas-claro", escuro = false) { Tarefas(painel, g, false, agora, {}, {}, {}) }
  @Test fun tarefasFonteGrande() = mostrar("tarefas-fonte200", fonte = 2f) { Tarefas(painel, g, false, agora, {}, {}, {}) }

  @Test fun soCancelaAPropriaENoPrazo() {
    mostrar("tarefas-cancelar") { Tarefas(painel, g, false, agora, {}, {}, {}) }
    assertEquals(1, tela.onAllNodesWithText("Cancelar").fetchSemanticsNodes().size) // só a 2: minha e sem prazo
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
    mostrar("perfil-queda") { MeuPerfil(painel.copy(saldos = listOf(Saldo("a", 1020.0, 0.0, "profissional"))), emptyList(), false) { _, _ -> } }
    tela.onNodeWithText("Faltam 20 pontos para você cair para Gente Boa.").assertIsDisplayed()
  }

  @Test fun realizadas() {
    mostrar("realizadas", escuro = false) {
      Realizadas(painel, listOf(Realizada("1", "a", "g", "Varrer a sala", "limpeza", 11, 11, daqui(-30)), Realizada("2", "b", "g", "Fazer o almoço", "cozinha", 45, 40, daqui(-1600))))
    }
    tela.onNodeWithText("Fazer o almoço").assertDoesNotExist()
    tela.onNodeWithText("Dos grupos").performClick()
    tela.onNodeWithText("Fazer o almoço").assertIsDisplayed()
  }

  @Test fun novaTarefaRepetida() {
    var salvo: Pair<Formulario, Avaliacao>? = null
    mostrar("nova-inicio") {
      FormularioTarefa(painel, g, false, false, Formulario.novo("l", LocalDate.now()), null,
        { Avaliacao(Tipo.LIMPEZA, 1, 1, 3, Motor.GEMMA) }, {}) { f, a -> salvo = f to a }
    }
    tela.onNodeWithText("Avaliar tarefa").assertIsNotEnabled()
    tela.onNodeWithText("O que precisa ser feito?").performTextInput("Tirar o lixo")
    tela.onNodeWithText("Avaliar tarefa").performClick()
    tela.waitForIdle()
    tela.onNodeWithText("6 pontos").assertIsDisplayed()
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
  }

  @Test fun mudarOTituloPedeNovaAvaliacao() {
    mostrar("nova-reavaliar") {
      FormularioTarefa(painel, g, false, false, Formulario.novo("l", LocalDate.now()), null, { Avaliacao(Tipo.LIMPEZA, 5, 5, 5, Motor.GEMMA) }, {}) { _, _ -> }
    }
    tela.onNodeWithText("O que precisa ser feito?").performTextInput("Faxina")
    tela.onNodeWithText("Avaliar tarefa").performClick()
    tela.onNodeWithText("Criar tarefa").assertExists()
    tela.onNode(hasText("Faxina")).performTextInput("x")
    tela.onNodeWithText("Criar tarefa").assertDoesNotExist()
    tela.onNodeWithText("Avaliar tarefa").assertExists()
  }

  @Test fun ia() = mostrar("ia") { CartaoIa(EstadoModelo.Ausente, EstadoNano.BAIXAVEL, {}, {}, {}) }
  @Test fun iaBaixando() = mostrar("ia-baixando", escuro = false) { CartaoIa(EstadoModelo.Baixando(42), EstadoNano.INCOMPATIVEL, {}, {}, {}) }
}
