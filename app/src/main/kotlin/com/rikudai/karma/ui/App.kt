package com.rikudai.karma.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.rikudai.karma.dados.FalhaGoogle
import com.rikudai.karma.dados.LoginGoogle
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable data object TelaInicio : NavKey
@Serializable data object TelaAjustes : NavKey
@Serializable data object TelaRealizadas : NavKey
@Serializable data object TelaRanking : NavKey
@Serializable data class TelaTarefa(val grupo: String, val agenda: String? = null) : NavKey

@Composable
fun App(vm: AppVM = viewModel()) {
  val e by vm.estado.collectAsStateWithLifecycle()
  val barra = remember { SnackbarHostState() }
  val dono = LocalLifecycleOwner.current
  val teclado = LocalSoftwareKeyboardController.current
  LaunchedEffect(Unit) { vm.recados.collectLatest { barra.showSnackbar(it) } }
  LaunchedEffect(dono) { dono.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.acompanhar() } }
  LaunchedEffect(dono) { dono.repeatOnLifecycle(Lifecycle.State.RESUMED) { vm.conferirVersao() } }
  val versao by vm.atualizacao.collectAsStateWithLifecycle()
  val contexto = LocalContext.current
  Surface(Modifier.fillMaxSize()) {
    Box(Modifier.fillMaxSize()) {
      when (e.sessao) {
        Sessao.ABRINDO -> Carregando()
        Sessao.FORA -> {
          val atividade = LocalActivity.current
          val escopo = rememberCoroutineScope()
          var escolhendo by remember { mutableStateOf(false) }
          Entrada(e.ocupado || escolhendo, {
            if (atividade != null && !escolhendo) {
              escolhendo = true
              // Preso à tela: girar ou fechar cancela, e a Activity não fica viva no ViewModel.
              escopo.launch {
                try {
                  LoginGoogle.pedir(atividade)?.let(vm::entrarComGoogle)
                } catch (x: FalhaGoogle) {
                  vm.avisar(x.recado)
                } finally {
                  escolhendo = false
                }
              }
            }
          }) { EntrarDeTeste(e.ocupado || escolhendo) { email, senha -> teclado?.hide(); vm.entrar(email, senha) } }
        }
        Sessao.DENTRO -> CompositionLocalProvider(LocalFotos provides e.fotos) {
          // Um painel por vez: atualização, depois novidades, depois o valor revelado.
          Dentro(if (versao == null) e else e.copy(novidades = emptyList(), revelar = null), vm)
        }
      }
      versao?.let { a ->
        PainelDeAtualizacao(a, vm::atualizarApp, {
          runCatching { contexto.startActivity(vm.permissaoDeInstalar()) }.onFailure { vm.avisar("Abra as configurações do Android e permita instalar apps pelo Karma.") }
        }, vm::adiarAtualizacao)
      }
      SnackbarHost(barra, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().imePadding())
    }
  }
}

@Composable
private fun Dentro(e: Estado, vm: AppVM) {
  val pedir = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
  LaunchedEffect(Unit) { if (Build.VERSION.SDK_INT >= 33) pedir.launch(Manifest.permission.POST_NOTIFICATIONS) }
  val p = e.painel
  if (p == null) {
    if (e.erro != null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
      Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Vazio("Não foi possível carregar", e.erro, "Tentar de novo") { vm.tentarDeNovo() }
        TextButton({ vm.sair() }) { Text("Sair da conta") }
      }
    } else Carregando()
    return
  }
  val pilha = rememberNavBackStack(TelaInicio)
  // Toque duplo não empilha a mesma tela.
  val abrir: (NavKey) -> Unit = { if (pilha.lastOrNull() != it) pilha.add(it) }
  val voltar: () -> Unit = { if (pilha.size > 1) pilha.removeAt(pilha.lastIndex) }
  NavDisplay(
    backStack = pilha,
    onBack = { voltar() },
    entryProvider = entryProvider {
      entry<TelaInicio> {
        Principal(e, p, vm, novaTarefa = { abrir(TelaTarefa(it)) }, editarAgenda = { g, a -> abrir(TelaTarefa(g, a)) },
          abrirRealizadas = { abrir(TelaRealizadas) }, abrirAjustes = { abrir(TelaAjustes) })
      }
      entry<TelaAjustes> { Ajustes(e, p, vm, voltar) { abrir(TelaRanking) } }
      entry<TelaRanking> { Ranking(p, voltar) }
      entry<TelaRealizadas> { TelaDeRealizadas(e, p, vm, voltar) }
      entry<TelaTarefa> { k ->
        val g = p.grupos.firstOrNull { it.id == k.grupo }
        val agenda = k.agenda?.let { id -> p.agendas.firstOrNull { it.id == id } }
        // Se o agendamento sumiu durante a edição, fecha em vez de virar uma tarefa nova.
        if (g == null || (k.agenda != null && agenda == null)) LaunchedEffect(k) { pilha.remove(k) }
        else NovaTarefa(p, g, agenda, e.ocupado, vm, voltar)
      }
    },
  )
}
