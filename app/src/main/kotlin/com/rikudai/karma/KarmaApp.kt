package com.rikudai.karma

import android.app.Application
import android.content.Context
import androidx.work.Configuration
import com.rikudai.karma.avisos.Avisos
import com.rikudai.karma.avisos.AvisosWorker
import com.rikudai.karma.avisos.Resumo
import com.rikudai.karma.dados.Atualizador
import com.rikudai.karma.dados.Cache
import com.rikudai.karma.dados.Fotos
import com.rikudai.karma.dados.KarmaRepo
import com.rikudai.karma.dados.Preferencias
import com.rikudai.karma.palavras.Detector
import java.io.File
import com.russhwolf.settings.SharedPreferencesSettings
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.SettingsCodeVerifierCache
import io.github.jan.supabase.auth.SettingsSessionManager
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.serializer.KotlinXSerializer
import kotlinx.serialization.json.Json

/** Dependências do app, montadas uma vez. */
class Grafo(context: Context) {
  private val supabase = createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_KEY) {
    defaultSerializer = KotlinXSerializer(Json { ignoreUnknownKeys = true; explicitNulls = true })
    install(Auth) {
      // Explícito: não depende do inicializador automático da biblioteca. Privado do app e fora do backup.
      val guarda = SharedPreferencesSettings(context.getSharedPreferences("sessao", Context.MODE_PRIVATE))
      sessionManager = SettingsSessionManager(guarda)
      codeVerifierCache = SettingsCodeVerifierCache(guarda)
      // Sem isto a sessão só carrega com uma tela visível, e o AvisosWorker rodaria sempre deslogado.
      enableLifecycleCallbacks = false
    }
    install(Postgrest)
  }
  val repo = KarmaRepo(supabase)
  val cache = Cache(context.filesDir)
  val fotos = Fotos(context.filesDir, repo::fotos)
  val preferencias = Preferencias(context)
  /** O dicionário de palavras. Carrega na primeira tarefa nova, fora da tela de abertura. */
  val detector by lazy { Detector.doAsset(context) }
  val avisos = Avisos(context, repo, preferencias, fotos)
  val atualizador = Atualizador(context)
}

class KarmaApp : Application(), Configuration.Provider {
  override val workManagerConfiguration = Configuration.Builder().build()
  val grafo by lazy { Grafo(this) }

  override fun onCreate() {
    super.onCreate()
    grafo.avisos.criarCanais()
    apagarIaAntiga()
    AvisosWorker.agendar(this)
    Resumo.agendar(this)
  }
}

/** Até a 0.5.0 o app baixava o Gemma 4 (2,6 GB) para avaliar tarefas. A IA saiu: o arquivo vai junto. */
private fun Context.apagarIaAntiga() {
  Thread {
    listOfNotNull(getExternalFilesDir("modelos"), File(filesDir, "modelos")).forEach { pasta ->
      pasta.listFiles()?.filter { it.name.startsWith("gemma") }?.forEach { it.delete() }
    }
    listOf("gemma.parcial").forEach { File(filesDir, it).delete() }
  }.start()
}

val Context.grafo: Grafo get() = (applicationContext as KarmaApp).grafo
