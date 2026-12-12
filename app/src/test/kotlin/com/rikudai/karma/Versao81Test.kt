package com.rikudai.karma

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import com.rikudai.karma.dados.Evento
import com.rikudai.karma.dados.TituloDeTarefa
import com.rikudai.karma.dados.TituloPorTarefa
import com.rikudai.karma.dados.comTarefas
import com.rikudai.karma.ui.LocalFotos
import com.rikudai.karma.ui.MeuPerfil
import com.rikudai.karma.ui.Principal
import com.rikudai.karma.ui.TemaKarma
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Versão 0.8.1: a tarefa no extrato de karma e as abas por arrasto. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w390dp-h844dp-xhdpi", application = android.app.Application::class)
class Versao81Test {
  @get:Rule val tela = createAndroidComposeRule<ComponentActivity>()

  private lateinit var vm: AcoesDemo
  private fun principal() {
    vm = AcoesDemo(Amostra.estado())
    tela.setContent {
      TemaKarma(true) { Surface(Modifier.fillMaxSize()) { CompositionLocalProvider(LocalFotos provides vm.e.fotos) {
        Principal(vm.e, vm.e.painel!!, vm, {}, { _, _ -> }, {}, {})
      } } }
    }
  }
  private fun aba(nome: String) = tela.onNode(isSelectable() and hasText(nome))
  private fun lista() = tela.onAllNodes(hasScrollAction() and !hasTestTag("abas")).onFirst()
  private fun rolarAte(texto: String) = lista().performScrollToNode(hasText(texto)).let { tela.onNodeWithText(texto) }
  private fun daqui(min: Long) = Instant.now().plusSeconds(min * 60).toString()

  // Extrato

  @Test fun juntaNomeGuardadoEMedalhas() {
    val eventos = listOf(
      Evento(3, "dia", 0.0, 5.0, daqui(-10)),
      Evento(2, "conclusao", 20.0, -1.0, daqui(-60), "t1", TituloDeTarefa("Lavar a louça")),
      Evento(1, "conclusao", 10.0, 0.0, daqui(-90), "t2", null),
      Evento(0, "perda", 0.0, 8.0, daqui(-120), "t3", TituloDeTarefa("  ")),
    )
    val r = comTarefas(eventos, mapOf("t2" to "Regar as plantas"),
      listOf(TituloPorTarefa("chef_casa", "t1"), TituloPorTarefa("varal", null), TituloPorTarefa("maratonista", "t9")))
    assertEquals(listOf(null, "Lavar a louça", "Regar as plantas", null), r.map { it.tarefa })
    assertEquals(listOf(emptyList(), listOf("chef_casa"), emptyList(), emptyList<String>()), r.map { it.titulos })
    assertNull("tarefa apagada fica só com o tipo", Evento(9, "perda", 0.0, 1.0, daqui(0), null, null).tarefa)
  }

  @Test fun extratoMostraATarefaEAMedalha() {
    val painel = Amostra.painel()
    tela.setContent {
      TemaKarma(true) {
        MeuPerfil(painel, listOf(
          Evento(2, "conclusao", 20.0, -6.5, daqui(-60), "1", TituloDeTarefa("Lavar a louça do jantar"), titulos = listOf("chef_casa")),
          Evento(1, "perda", 0.0, 45.0, daqui(-900), null, null),
          Evento(0, "dia", 0.0, 5.0, daqui(-2000)),
        ), false) { _, _ -> }
      }
    }
    rolarAte("Lavar a louça do jantar").assertIsDisplayed()
    tela.onNodeWithText("Tarefa concluída").assertIsDisplayed()
    tela.onNodeWithContentDescription("Desbloqueou o título Chef da casa").assertIsDisplayed()
    rolarAte("Tarefa perdida no grupo").assertIsDisplayed()
    rolarAte("Dia sem tarefas").assertIsDisplayed()
  }

  // Abas

  @Test fun arrastarParaOLadoTrocaDeAbaEAcompanhaABarra() {
    principal()
    aba("Tarefas").assertIsSelected()
    tela.onNodeWithTag("abas").performTouchInput { swipeLeft() }
    aba("Agenda").assertIsSelected()
    aba("Tarefas").assertIsNotSelected()
    tela.onNodeWithTag("abas").performTouchInput { swipeLeft() }
    aba("Pessoas").assertIsSelected()
    rolarAte("Excluir grupo").assertIsDisplayed()
    tela.onNodeWithTag("abas").performTouchInput { swipeLeft() }
    aba("Perfil").assertIsSelected()
    rolarAte("Extrato de karma").assertIsDisplayed()
    tela.onNodeWithTag("abas").performTouchInput { swipeRight() }
    aba("Pessoas").assertIsSelected()
  }

  @Test fun tocarNaBarraMoveAsPaginas() {
    principal()
    aba("Perfil").performClick()
    aba("Perfil").assertIsSelected()
    rolarAte("Extrato de karma").assertIsDisplayed()
    aba("Tarefas").performClick()
    tela.onNodeWithText("Tirar o lixo").assertIsDisplayed()
  }

  @Test fun rolarNaVerticalNaoTrocaDeAba() {
    principal()
    tela.onNodeWithTag("abas").performTouchInput { swipeUp() }
    aba("Tarefas").assertIsSelected()
  }
}
