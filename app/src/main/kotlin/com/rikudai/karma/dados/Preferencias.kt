package com.rikudai.karma.dados

import android.content.Context

/** Escolhas deste aparelho. O grupo padrão é de cada conta. */
class Preferencias(context: Context) {
  private val p = context.getSharedPreferences("preferencias", Context.MODE_PRIVATE)

  fun grupoPadrao(eu: String): String? = p.getString("grupo-$eu", null)
  fun definirGrupoPadrao(eu: String, grupo: String) = p.edit().putString("grupo-$eu", grupo).apply()

  /** A foto do Google é copiada uma vez só: quem tirar a foto não a vê voltar. */
  fun fotoGoogleJaUsada(eu: String) = p.getBoolean("foto-google-$eu", false)
  fun marcarFotoGoogle(eu: String) = p.edit().putBoolean("foto-google-$eu", true).apply()

  var convidarIa: Boolean
    get() = p.getBoolean("convidar-ia", true)
    set(v) = p.edit().putBoolean("convidar-ia", v).apply()
}
