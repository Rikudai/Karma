package com.rikudai.karma.ui

import android.net.Uri
import com.rikudai.karma.avisos.Periodo
import com.rikudai.karma.avisos.TipoAviso
import com.rikudai.karma.dados.Nota
import com.rikudai.karma.dados.Repeticao
import com.rikudai.karma.dados.Tarefa
import com.rikudai.karma.palavras.Detector
import java.time.Instant
import java.time.LocalTime

/** Tudo que as telas pedem. O app usa o AppVM; a demonstração do Android Studio usa dados em memória. */
interface Acoes {
  fun criarGrupo(nome: String, depois: (String) -> Unit = {})
  fun definirGrupoPadrao(id: String)
  fun criarLista(grupo: String, nome: String)
  fun convidar(grupo: String, email: String, depois: () -> Unit = {})
  fun aceitar(id: String)
  fun recusar(id: String)
  fun sairDoGrupo(id: String)
  fun excluirGrupo(id: String)
  fun renomearGrupo(id: String, nome: String, depois: () -> Unit = {})
  fun remover(grupo: String, pessoa: String)

  fun concluir(t: Tarefa, pessoas: List<String>)
  fun perder(t: Tarefa)
  fun cancelar(t: Tarefa)
  fun dispensar(t: Tarefa)
  fun atribuir(t: Tarefa, pessoa: String?)
  fun criarTarefa(lista: String, titulo: String, a: Nota, prazo: Instant?, responsavel: String?, depois: () -> Unit)
  fun agendar(lista: String, titulo: String, a: Nota, r: Repeticao, responsavel: String?, depois: () -> Unit)
  fun editarAgenda(id: String, titulo: String, a: Nota, r: Repeticao, responsavel: String?, depois: () -> Unit)
  fun pausar(id: String, pausar: Boolean, grupo: String)
  fun pular(id: String, grupo: String)
  fun excluirAgenda(id: String, grupo: String)
  fun carregarProximas(grupo: String)

  fun usarTitulo(slug: String?, alt: Boolean)
  fun salvarPerfil(nome: String, tz: String, de: String, ate: String, depois: () -> Unit = {})
  fun definirSugestoes(grupo: String, ligado: Boolean)
  fun definirAviso(t: TipoAviso, ligado: Boolean)
  fun definirHora(q: Periodo, hora: LocalTime)
  fun procurarAtualizacao()
  fun tarefaAberta()
  fun fecharNovidades()
  fun trocarFoto(uri: Uri)
  fun tirarFoto()
  fun carregarRealizadas()
  fun carregarExtrato()
  fun sair()

  /** O valor revelado de uma tarefa oculta já apareceu na tela. */
  fun revelacaoVista(tarefa: String)
  /** O dicionário de palavras, que lê o título e diz a faixa de pontos. */
  fun detector(): Detector
}
