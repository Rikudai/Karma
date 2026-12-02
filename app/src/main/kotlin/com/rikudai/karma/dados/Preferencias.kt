package com.rikudai.karma.dados

import android.content.Context
import androidx.core.content.edit
import com.rikudai.karma.avisos.EscolhasAviso
import com.rikudai.karma.avisos.Periodo
import com.rikudai.karma.avisos.TipoAviso
import java.time.LocalTime

/** Escolhas deste aparelho. O grupo padrão é de cada conta. */
class Preferencias(context: Context) {
  private val p = context.getSharedPreferences("preferencias", Context.MODE_PRIVATE)

  fun grupoPadrao(eu: String): String? = p.getString("grupo-$eu", null)
  fun definirGrupoPadrao(eu: String, grupo: String) = p.edit { putString("grupo-$eu", grupo) }

  /** A foto do Google é copiada uma vez só: quem tirar a foto não a vê voltar. */
  fun fotoGoogleJaUsada(eu: String) = p.getBoolean("foto-google-$eu", false)
  fun marcarFotoGoogle(eu: String) = p.edit { putBoolean("foto-google-$eu", true) }

  /** Tarefas ocultas cujo valor revelado a pessoa já viu na tela. */
  fun revelacaoVista(tarefa: String) = tarefa in p.getStringSet("reveladas", emptySet()).orEmpty()
  fun marcarRevelacao(tarefa: String) = p.edit {
    // Guarda só as mais recentes: o servidor só manda as dos últimos 3 dias.
    putStringSet("reveladas", (p.getStringSet("reveladas", emptySet()).orEmpty().toList().takeLast(99) + tarefa).toSet())
  }

  /** Última versão cujas novidades a pessoa já viu. Zero antes da 0.4.0. */
  var versaoVista: Int
    get() = p.getInt("versao-vista", 0)
    set(v) = p.edit { putInt("versao-vista", v) }

  val avisos: EscolhasAviso
    get() = EscolhasAviso(TipoAviso.entries.filter { p.getBoolean("aviso-${it.chave}", it.padrao) }.toSet(),
      Periodo.entries.associateWith { q ->
        p.getString("hora-${q.chave}", null)?.let { runCatching { LocalTime.parse(it) }.getOrNull() } ?: q.padrao
      })
  fun definirAviso(t: TipoAviso, ligado: Boolean) = p.edit { putBoolean("aviso-${t.chave}", ligado) }
  fun definirHora(q: Periodo, hora: LocalTime) = p.edit { putString("hora-${q.chave}", hora.toString()) }
  fun resumoMostrado(q: Periodo, dia: String): Boolean = p.getString("resumo-${q.chave}", null) == dia
  fun marcarResumo(q: Periodo, dia: String) = p.edit { putString("resumo-${q.chave}", dia) }
}
