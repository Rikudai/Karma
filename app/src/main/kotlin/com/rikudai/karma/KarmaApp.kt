package com.rikudai.karma

import android.app.Application
import android.content.Context
import com.rikudai.karma.avisos.Avisos
import com.rikudai.karma.avisos.AvisosWorker
import com.rikudai.karma.dados.Cache
import com.rikudai.karma.dados.KarmaRepo
import com.rikudai.karma.ia.AvaliadorEmOrdem
import com.rikudai.karma.ia.Gemma
import com.rikudai.karma.ia.ModeloLocal
import com.rikudai.karma.ia.Nano
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.serializer.KotlinXSerializer
import kotlinx.serialization.json.Json

/** Dependências do app, montadas uma vez. */
class Grafo(context: Context) {
  private val supabase = createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_KEY) {
    defaultSerializer = KotlinXSerializer(Json { ignoreUnknownKeys = true; explicitNulls = true })
    install(Auth)
    install(Postgrest)
  }
  val repo = KarmaRepo(supabase)
  val cache = Cache(context.filesDir)
  val modelo = ModeloLocal(context)
  val gemma = Gemma(context, modelo)
  val nano = Nano()
  val avaliador = AvaliadorEmOrdem(listOf(nano, gemma))
  val avisos = Avisos(context, repo)
}

class KarmaApp : Application() {
  val grafo by lazy { Grafo(this) }

  override fun onCreate() {
    super.onCreate()
    grafo.avisos.criarCanais()
    AvisosWorker.agendar(this)
  }
}

val Context.grafo: Grafo get() = (applicationContext as KarmaApp).grafo
