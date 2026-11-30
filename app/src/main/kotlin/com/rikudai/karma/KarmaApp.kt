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
import com.rikudai.karma.ia.AvaliadorEmOrdem
import com.rikudai.karma.ia.Gemma
import com.rikudai.karma.ia.ModeloLocal
import com.rikudai.karma.ia.Nano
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
  val modelo = ModeloLocal(context)
  val gemma = Gemma(context, modelo)
  val nano = Nano()
  val avaliador = AvaliadorEmOrdem(listOf(nano, gemma))
  val avisos = Avisos(context, repo, preferencias, fotos)
  val atualizador = Atualizador(context)
}

class KarmaApp : Application(), Configuration.Provider {
  override val workManagerConfiguration = Configuration.Builder().build()
  val grafo by lazy { Grafo(this) }

  override fun onCreate() {
    super.onCreate()
    grafo.avisos.criarCanais()
    AvisosWorker.agendar(this)
    Resumo.agendar(this)
  }
}

val Context.grafo: Grafo get() = (applicationContext as KarmaApp).grafo
