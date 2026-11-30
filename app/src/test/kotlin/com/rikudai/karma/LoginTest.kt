package com.rikudai.karma

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnknownException
import androidx.credentials.exceptions.NoCredentialException
import com.rikudai.karma.dados.CredencialGoogle
import com.rikudai.karma.dados.FalhaGoogle
import com.rikudai.karma.dados.KarmaRepo
import com.rikudai.karma.dados.LoginGoogle
import com.rikudai.karma.dados.Nonce
import com.rikudai.karma.dados.Preferencias
import com.rikudai.karma.dados.mensagemDe
import com.rikudai.karma.ui.Entrada
import com.rikudai.karma.ui.TemaKarma
import com.sun.net.httpserver.HttpServer
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.MemoryCodeVerifierCache
import io.github.jan.supabase.auth.MemorySessionManager
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import java.io.ByteArrayInputStream
import java.net.InetSocketAddress
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w390dp-h844dp-xhdpi", application = android.app.Application::class)
class LoginTest {
  @get:Rule val tela = createAndroidComposeRule<ComponentActivity>()

  @Test fun nonceUsaSha256EmHexadecimal() =
    assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Nonce("abc").resumo)

  @Test fun nonceNuncaRepeteEOGoogleNaoRecebeOOriginal() {
    val n = List(200) { Nonce() }
    assertEquals(200, n.map { it.original }.toSet().size)
    n.forEach { assertTrue(it.original.length == 64 && it.resumo != it.original) }
  }

  @Test fun idDoGoogleEDeClienteWebENaoTemSegredo() {
    assertTrue(Regex("\\d+-[a-z0-9]+\\.apps\\.googleusercontent\\.com").matches(BuildConfig.GOOGLE_CLIENT_ID))
    assertFalse(BuildConfig.GOOGLE_CLIENT_ID.contains("GOCSPX"))
  }

  @Test fun recadosDoAparelho() {
    assertTrue(LoginGoogle.recadoDe(NoCredentialException()).contains("Adicione uma"))
    assertTrue(LoginGoogle.recadoDe(GetCredentialProviderConfigurationException()).contains("Play Services"))
    assertTrue(LoginGoogle.recadoDe(GetCredentialInterruptedException()).contains("interrompido"))
    assertTrue(LoginGoogle.recadoDe(GetCredentialUnknownException("[16] erro interno")).startsWith("O login do Google"))
    assertEquals("x", mensagemDe(FalhaGoogle("x")))
  }

  @Test fun ocupadoNaoDeixaTocarDeNovo() {
    tela.setContent { TemaKarma { Entrada(true, {}) {} } }
    tela.onNodeWithText("Entrando…").assertIsNotEnabled()
  }

  /** Servidor falso: confere o que o app manda e como trata cada resposta. */
  private fun comServidor(codigo: Int, resposta: String, bloco: suspend (KarmaRepo, () -> Triple<String, String, String>) -> Unit) {
    var visto = Triple("", "", "")
    val s = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
    s.createContext("/") { x ->
      visto = Triple(x.requestURI.path, x.requestURI.query.orEmpty(), x.requestBody.readBytes().decodeToString())
      val b = resposta.toByteArray()
      x.responseHeaders.add("Content-Type", "application/json")
      x.sendResponseHeaders(codigo, b.size.toLong())
      x.responseBody.use { it.write(b) }
    }
    s.start()
    try {
      val sb = createSupabaseClient("http://127.0.0.1:${s.address.port}", "chave") {
        install(Auth) {
          sessionManager = MemorySessionManager()
          codeVerifierCache = MemoryCodeVerifierCache()
          enableLifecycleCallbacks = false
          alwaysAutoRefresh = false
        }
        install(Postgrest)
      }
      runBlocking { bloco(KarmaRepo(sb)) { visto } }
    } finally {
      s.stop(0)
    }
  }

  private val sessao = """{"access_token":"a","refresh_token":"r","expires_in":3600,"token_type":"bearer","user":{"id":"u1","aud":"authenticated",
    "email":"a@b.c","app_metadata":{"provider":"google","providers":["google"]},"user_metadata":{}}}"""

  @Test fun mandaOTokenEONonceOriginal() = comServidor(200, sessao) { repo, visto ->
    val n = Nonce()
    repo.entrarComGoogle(CredencialGoogle("token-do-google", n.original))
    val (caminho, consulta, corpo) = visto()
    assertEquals("/auth/v1/token", caminho)
    assertEquals("grant_type=id_token", consulta)
    val j = Json.parseToJsonElement(corpo).jsonObject
    assertEquals(listOf("google", "token-do-google", n.original), listOf("provider", "id_token", "nonce").map { j[it]?.jsonPrimitive?.content })
    assertFalse(corpo.contains(n.resumo))
    assertEquals("u1", repo.eu)
  }

  private fun recado(codigo: Int, resposta: String): String {
    var r = ""
    comServidor(codigo, resposta) { repo, _ ->
      r = mensagemDe(runCatching { repo.entrarComGoogle(CredencialGoogle("t", "n")) }.exceptionOrNull()!!)
      assertNull(repo.eu)
    }
    return r
  }

  @Test fun recusasDoServidorViramRecadosClaros() {
    assertEquals("O Google não confirmou o login. Tente de novo.", recado(400, """{"error":"invalid request","error_description":"Bad ID token"}"""))
    assertEquals("O Google não confirmou o login. Tente de novo.", recado(400, """{"error":"invalid nonce","error_description":"Nonces mismatch"}"""))
    assertTrue(recado(400, """{"error":"invalid request","error_description":"Unacceptable audience in id_token: [x]"}""").startsWith("Esta versão"))
    assertEquals("Novas contas entram só com Google.", recado(403, """{"code":403,"error_code":"unknown","msg":"cadastro_so_google"}"""))
    assertTrue(recado(500, """{"code":500,"msg":"select * from segredo"}""").startsWith("Algo deu errado"))
  }

  @Test fun soBaixaFotoDoGoogle() {
    assertTrue(LoginGoogle.fotoPermitida("https://lh3.googleusercontent.com/a/abc=s96-c"))
    listOf("http://lh3.googleusercontent.com/a", "https://googleusercontent.com.mal.com/a", "https://malgoogleusercontent.com/a",
      "https://lh3.googleusercontent.com@mal.com/a", "https://x@lh3.googleusercontent.com/a", "https://lh3.googleusercontent.com:8443/a",
      "file:///data/x", "content://x", "", "não é url", "https://127.0.0.1/a").forEach { assertFalse(it, LoginGoogle.fotoPermitida(it)) }
    assertNull(runBlocking { LoginGoogle.foto("https://mal.com/x.jpg") })
  }

  @Test fun fotoGrandeDemaisEInterrompida() {
    assertNull(LoginGoogle.lerAte(ByteArrayInputStream(ByteArray(50_000)), 20_000))
    assertEquals(20_000, LoginGoogle.lerAte(ByteArrayInputStream(ByteArray(20_000)), 20_000)!!.size)
  }

  @Test fun fotoDoGoogleSoUmaVezPorConta() {
    val p = Preferencias(RuntimeEnvironment.getApplication())
    assertFalse(p.fotoGoogleJaUsada("a"))
    p.marcarFotoGoogle("a")
    assertTrue(p.fotoGoogleJaUsada("a"))
    assertFalse(p.fotoGoogleJaUsada("b"))
  }
}
