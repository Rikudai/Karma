package com.rikudai.karma.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import kotlinx.serialization.Serializable

@Serializable data object TelaInicio : NavKey
@Serializable data object TelaAjustes : NavKey
@Serializable data class TelaGrupo(val id: String) : NavKey
@Serializable data class TelaTarefa(val grupo: String, val agenda: String? = null) : NavKey

@Composable
fun App(vm: AppVM = viewModel()) {
  val e by vm.estado.collectAsStateWithLifecycle()
  val barra = remember { SnackbarHostState() }
  val dono = LocalLifecycleOwner.current
  LaunchedEffect(Unit) { vm.recados.collect { barra.currentSnackbarData?.dismiss(); barra.showSnackbar(it) } }
  LaunchedEffect(dono) { dono.repeatOnLifecycle(Lifecycle.State.STARTED) { vm.acompanhar() } }
  Surface(Modifier.fillMaxSize()) {
    Box(Modifier.fillMaxSize()) {
      when (e.sessao) {
        Sessao.ABRINDO -> Carregando()
        Sessao.FORA -> Entrar(e.ocupado, vm::entrar)
        Sessao.DENTRO -> Dentro(e, vm)
      }
      SnackbarHost(barra, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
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
      Vazio("Não foi possível carregar", e.erro, "Tentar de novo") { vm.tentarDeNovo() }
    } else Carregando()
    return
  }
  val pilha = rememberNavBackStack(TelaInicio)
  val voltar: () -> Unit = { if (pilha.size > 1) pilha.removeAt(pilha.lastIndex) }
  NavDisplay(
    backStack = pilha,
    onBack = { voltar() },
    entryProvider = entryProvider {
      entry<TelaInicio> {
        Inicio(e, p, vm, abrirGrupo = { pilha.add(TelaGrupo(it)) }, abrirAjustes = { pilha.add(TelaAjustes) })
      }
      entry<TelaAjustes> { Ajustes(e, p, vm, voltar) }
      entry<TelaGrupo> { k ->
        // O grupo pode sumir (exclusão ou remoção) com a tela aberta.
        val g = p.grupos.firstOrNull { it.id == k.id }
        if (g == null) LaunchedEffect(k) { pilha.remove(k) }
        else GrupoAberto(e, p, g, vm, voltar,
          novaTarefa = { pilha.add(TelaTarefa(k.id)) },
          editarAgenda = { pilha.add(TelaTarefa(k.id, it)) })
      }
      entry<TelaTarefa> { k ->
        val g = p.grupos.firstOrNull { it.id == k.grupo }
        if (g == null) LaunchedEffect(k) { pilha.remove(k) }
        else NovaTarefa(p, g, k.agenda?.let { id -> p.agendas.firstOrNull { it.id == id } }, e.ocupado, vm, voltar)
      }
    },
  )
}
