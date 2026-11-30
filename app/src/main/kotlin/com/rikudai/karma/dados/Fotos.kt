package com.rikudai.karma.dados

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Fotos das pessoas: um arquivo por versão em disco, apagado ao sair da conta. */
class Fotos(private val pasta: File, private val baixar: suspend (List<String>) -> List<Foto>) {

  /** Lê do disco o que já tem e baixa só o que mudou. */
  suspend fun ler(versoes: List<VersaoFoto>, aindaVale: () -> Boolean): Map<String, ImageBitmap> = withContext(Dispatchers.IO) {
    val faltam = versoes.filter { !arquivo(it.pessoa, it.em).exists() }.map { it.pessoa }
    val novas = if (faltam.isEmpty()) emptyList() else try {
      baixar(faltam)
    } catch (e: CancellationException) {
      throw e
    } catch (_: Throwable) {
      emptyList() // sem rede: mostra as que já estão no aparelho
    }
    novas.forEach { f ->
      if (aindaVale()) runCatching {
        pasta.listFiles { a -> a.name.startsWith("$PREFIXO${f.pessoa}-") }?.forEach { it.delete() }
        arquivo(f.pessoa, f.em).writeBytes(Base64.decode(f.jpeg, Base64.DEFAULT))
      }
    }
    versoes.mapNotNull { v -> runCatching { abrir(arquivo(v.pessoa, v.em).readBytes()) }.getOrNull()?.let { v.pessoa to it } }.toMap()
  }

  /** A foto que já está no aparelho, sem ir à rede. */
  fun guardada(pessoa: String): Bitmap? = runCatching {
    val nome = "$PREFIXO${pessoa.filter { it.isLetterOrDigit() || it == '-' }}-"
    pasta.listFiles { a -> a.name.startsWith(nome) }?.firstOrNull()?.readBytes()?.let(::abrir)?.asAndroidBitmap()
  }.getOrNull()

  private fun arquivo(pessoa: String, em: String) =
    File(pasta, "$PREFIXO${pessoa.filter { it.isLetterOrDigit() || it == '-' }}-${em.filter(Char::isDigit)}.jpg")

  companion object {
    const val PREFIXO = "foto-"
    private const val LADO = 192
    private const val MAXIMO = 30_000

    /** Nunca abre imagem enorme: o servidor só aceita arquivos pequenos, mas um JPEG pequeno pode ter dimensões gigantes. */
    fun abrir(bytes: ByteArray): ImageBitmap? {
      val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
      if (o.outWidth !in 1..1024 || o.outHeight !in 1..1024) return null
      return BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }

    /** Foto da galeria, quadrada, pequena e sem os metadados do original (como o local). Nulo se não der para ler. */
    suspend fun preparar(r: ContentResolver, uri: Uri): String? = withContext(Dispatchers.IO) {
      runCatching { carregar(r, uri)?.let(::comprimir) }.getOrNull()
    }

    private fun carregar(r: ContentResolver, uri: Uri): Bitmap? =
      if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(r, uri)) { d, info, _ ->
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        val escala = LADO * 2f / min(info.size.width, info.size.height)
        if (escala < 1) d.setTargetSize(max(1, (info.size.width * escala).roundToInt()), max(1, (info.size.height * escala).roundToInt()))
      } else {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        r.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        o.inSampleSize = max(1, min(o.outWidth, o.outHeight) / (LADO * 2))
        o.inJustDecodeBounds = false
        r.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
      }

    fun comprimir(b: Bitmap): String? {
      val lado = min(b.width, b.height)
      val quadrada = Bitmap.createBitmap(b, (b.width - lado) / 2, (b.height - lado) / 2, lado, lado)
      val pequena = Bitmap.createScaledBitmap(quadrada, LADO, LADO, true)
      for (qualidade in listOf(85, 70, 55, 40)) {
        val s = ByteArrayOutputStream()
        pequena.compress(Bitmap.CompressFormat.JPEG, qualidade, s)
        if (s.size() <= MAXIMO) return Base64.encodeToString(s.toByteArray(), Base64.NO_WRAP)
      }
      return null
    }
  }
}
