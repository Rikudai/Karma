package com.rikudai.karma.ui

import android.net.Uri
import com.rikudai.karma.avisos.Periodo
import com.rikudai.karma.avisos.TipoAviso
import com.rikudai.karma.dados.Repeticao
import com.rikudai.karma.dados.Tarefa
import com.rikudai.karma.ia.Avaliacao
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
  fun atribuir(t: Tarefa, pessoa: String?)
  fun criarTarefa(lista: String, titulo: String, a: Avaliacao, prazo: Instant?, responsavel: String?, depois: () -> Unit)
  fun agendar(lista: String, titulo: String, a: Avaliacao, r: Repeticao, responsavel: String?, depois: () -> Unit)
  fun editarAgenda(id: String, titulo: String, a: Avaliacao, r: Repeticao, responsavel: String?, depois: () -> Unit)
  fun pausar(id: String, pausar: Boolean, grupo: String)
  fun pular(id: String, grupo: String)
  fun excluirAgenda(id: String, grupo: String)
  fun carregarProximas(grupo: String)

  fun usarTitulo(slug: String?, alt: Boolean)
  fun salvarPerfil(nome: String, tz: String, de: String, ate: String, depois: () -> Unit = {})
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

  suspend fun avaliar(titulo: String): Avaliacao
  fun prepararIa()
  fun soltarIa()
  suspend fun acompanharModelo()
  fun baixarModelo(soWifi: Boolean)
  fun apagarModelo()
  fun baixarNano()
  fun adiarIa(nuncaMais: Boolean)
}
