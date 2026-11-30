package com.rikudai.karma.dados

import android.app.Activity
import android.content.Context
import android.graphics.BitmapFactory
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.GetCredentialInterruptedException
import androidx.credentials.exceptions.GetCredentialProviderConfigurationException
import androidx.credentials.exceptions.GetCredentialUnsupportedException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.rikudai.karma.BuildConfig
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Um por tentativa. O Google recebe só o resumo e o Supabase o original: um token roubado não serve em outra sessão. */
class Nonce(val original: String = novo()) {
  val resumo: String = MessageDigest.getInstance("SHA-256").digest(original.toByteArray()).hex()

  companion object {
    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }
    private fun novo() = ByteArray(32).also { SecureRandom().nextBytes(it) }.hex()
  }
}

class CredencialGoogle(val token: String, val nonce: String)

/** Falha que já tem um texto para a pessoa. */
class FalhaGoogle(val recado: String) : Exception(recado)

object LoginGoogle {
  /** Abre a escolha de conta do Android. Nulo se a pessoa fechou sem escolher. */
  suspend fun pedir(tela: Activity): CredencialGoogle? {
    val nonce = Nonce()
    val opcao = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_CLIENT_ID).setNonce(nonce.resumo).build()
    val c = try {
      CredentialManager.create(tela).getCredential(tela, GetCredentialRequest.Builder().addCredentialOption(opcao).build()).credential
    } catch (_: GetCredentialCancellationException) {
      return null
    } catch (e: GetCredentialException) {
      throw FalhaGoogle(recadoDe(e))
    }
    if (c !is CustomCredential || c.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) throw FalhaGoogle(GENERICO)
    return try {
      CredencialGoogle(GoogleIdTokenCredential.createFrom(c.data).idToken, nonce.original)
    } catch (_: GoogleIdTokenParsingException) {
      throw FalhaGoogle(GENERICO)
    }
  }

  private const val GENERICO = "O login do Google não respondeu como esperado. Tente de novo."

  fun recadoDe(e: GetCredentialException) = when (e) {
    is NoCredentialException -> "Nenhuma conta Google disponível. Adicione uma nas configurações do celular e tente de novo."
    is GetCredentialProviderConfigurationException, is GetCredentialUnsupportedException ->
      "Este aparelho precisa do Google Play Services atualizado para entrar com Google."
    is GetCredentialInterruptedException -> "O login foi interrompido. Tente de novo."
    else -> GENERICO
  }

  /** Ao sair, o Android deixa de considerar esta conta como a da vez. Sem Play Services não há o que limpar. */
  suspend fun esquecer(context: Context) {
    try {
      CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
    }
  }

  /** Só baixa foto do próprio Google, por HTTPS. */
  fun fotoPermitida(url: String): Boolean = runCatching {
    URI(url).let { it.scheme == "https" && it.userInfo == null && it.port == -1 && it.host.endsWith(".googleusercontent.com") }
  }.getOrDefault(false)

  /** Foto da conta Google, pronta para o servidor. Nulo se não deu: é só um enfeite. */
  suspend fun foto(url: String): String? = withContext(Dispatchers.IO) {
    if (!fotoPermitida(url)) return@withContext null
    runCatching {
      val c = URI(url).toURL().openConnection() as HttpURLConnection
      try {
        c.instanceFollowRedirects = false
        c.connectTimeout = 10_000
        c.readTimeout = 10_000
        if (c.responseCode != 200) return@runCatching null
        val bytes = c.inputStream.use { lerAte(it, 2_000_000) } ?: return@runCatching null
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        if (o.outWidth !in 1..4096 || o.outHeight !in 1..4096) return@runCatching null
        o.inSampleSize = max(1, min(o.outWidth, o.outHeight) / 384)
        o.inJustDecodeBounds = false
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)?.let(Fotos::comprimir)
      } finally {
        c.disconnect()
      }
    }.getOrNull()
  }

  fun lerAte(s: java.io.InputStream, maximo: Int): ByteArray? {
    val saida = java.io.ByteArrayOutputStream()
    val parte = ByteArray(16_384)
    while (true) {
      val n = s.read(parte)
      if (n < 0) return saida.toByteArray()
      saida.write(parte, 0, n)
      if (saida.size() > maximo) return null
    }
  }
}
