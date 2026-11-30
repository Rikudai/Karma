package com.rikudai.karma.dados

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import com.rikudai.karma.BuildConfig
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class Versao(val numero: String, val url: String, val sha256: String, val tamanho: Long, val notas: String)

sealed interface Atualizacao {
  val versao: Versao

  data class Disponivel(override val versao: Versao) : Atualizacao
  data class Baixando(override val versao: Versao, val porcento: Int) : Atualizacao
  data class Permitir(override val versao: Versao) : Atualizacao
  data class Instalando(override val versao: Versao) : Atualizacao
  data class Falhou(override val versao: Versao, val recado: String) : Atualizacao
}

@Serializable
private data class Publicacao(
  @SerialName("tag_name") val tag: String,
  val draft: Boolean = false,
  val prerelease: Boolean = false,
  val body: String? = null,
  val assets: List<Anexo> = emptyList(),
)

@Serializable
private data class Anexo(
  val name: String,
  val size: Long,
  val digest: String? = null,
  @SerialName("browser_download_url") val url: String,
)

/**
 * Procura a versão nova nas publicações do GitHub. O arquivo só é instalado se o SHA-256 publicado, o pacote, a assinatura
 * e o número da versão conferirem; o Android confere a assinatura de novo antes de instalar.
 */
class Atualizador(private val context: Context, private val api: String = API, private val origem: String = ORIGEM,
  private val atual: String = BuildConfig.VERSION_NAME) {
  private val pasta get() = File(context.cacheDir, "atualizacao")

  /** Nulo quando não há versão mais nova. Lança IOException sem rede ou com o GitHub fora. */
  suspend fun procurar(): Versao? = withContext(Dispatchers.IO) {
    val c = abrir(api)
    try {
      when (c.responseCode) {
        200 -> ler(c.inputStream.use { LoginGoogle.lerAte(it, 1_000_000) }?.decodeToString() ?: throw IOException("grande demais"), atual, origem)
        404 -> null
        else -> throw IOException("GitHub ${c.responseCode}")
      }
    } finally {
      c.disconnect()
    }
  }

  suspend fun baixar(v: Versao, aoAndar: (Int) -> Unit): File = withContext(Dispatchers.IO) {
    if (!v.url.startsWith(origem) || v.tamanho !in 1..MAXIMO) throw IOException("endereço")
    pasta.mkdirs()
    val pronto = File(pasta, "${v.sha256}.apk")
    if (pronto.length() == v.tamanho && sha256(pronto) == v.sha256) return@withContext pronto
    pasta.listFiles()?.forEach { it.delete() }
    val parcial = File(pasta, "parcial")
    val c = abrir(v.url)
    try {
      if (c.responseCode != 200) throw IOException("GitHub ${c.responseCode}")
      c.inputStream.use { de ->
        parcial.outputStream().use { para ->
          val parte = ByteArray(64 * 1024)
          var total = 0L
          var ultimo = -1
          while (true) {
            currentCoroutineContext().ensureActive()
            val n = de.read(parte)
            if (n < 0) break
            total += n
            if (total > v.tamanho) throw IOException("maior que o publicado")
            para.write(parte, 0, n)
            val p = (total * 100 / v.tamanho).toInt()
            if (p != ultimo) { ultimo = p; aoAndar(p) }
          }
        }
      }
      if (parcial.length() != v.tamanho || sha256(parcial) != v.sha256) throw IOException("arquivo diferente do publicado")
      if (!parcial.renameTo(pronto)) throw IOException("sem espaço")
      pronto
    } finally {
      c.disconnect()
      parcial.delete()
    }
  }

  /** O arquivo é mesmo uma versão mais nova deste app, com a mesma assinatura? */
  fun confere(apk: File): Boolean {
    val pm = context.packageManager
    val novo = pm.getPackageArchiveInfo(apk.path, ASSINATURAS) ?: return false
    val este = pm.getPackageInfo(context.packageName, ASSINATURAS)
    return novo.packageName == este.packageName &&
      PackageInfoCompat.getLongVersionCode(novo) > PackageInfoCompat.getLongVersionCode(este) &&
      assinaturas(este).let { it.isNotEmpty() && it == assinaturas(novo) }
  }

  fun podeInstalar(): Boolean = context.packageManager.canRequestPackageInstalls()

  fun telaDePermissao(): Intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))

  /** Entrega ao instalador do Android, que pede a confirmação da pessoa. */
  suspend fun instalar(apk: File) = withContext(Dispatchers.IO) {
    val instalador = context.packageManager.packageInstaller
    instalador.mySessions.forEach { runCatching { instalador.abandonSession(it.sessionId) } }
    val p = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
    p.setAppPackageName(context.packageName)
    p.setSize(apk.length())
    val id = instalador.createSession(p)
    instalador.openSession(id).use { s ->
      s.openWrite("karma.apk", 0, apk.length()).use { para ->
        apk.inputStream().use { it.copyTo(para) }
        s.fsync(para)
      }
      // Mutável porque o sistema escreve o resultado nele. Explícito e para um receptor não exportado: só o sistema o usa.
      val aviso = PendingIntent.getBroadcast(context, id, Intent(context, InstalacaoReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
      s.commit(aviso.intentSender)
    }
  }

  private fun abrir(url: String) = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
    connectTimeout = 10_000
    readTimeout = 30_000
    setRequestProperty("Accept", "application/vnd.github+json, application/octet-stream")
    setRequestProperty("User-Agent", "app")
  }

  companion object {
    private const val API = "https://api.github.com/repos/Rikudai/Karma/releases/latest"
    private const val ORIGEM = "https://github.com/Rikudai/Karma/releases/download/"
    private const val MAXIMO = 400_000_000L
    private val json = Json { ignoreUnknownKeys = true }

    /** Resultado do instalador, para a tela. Nulo enquanto não há. */
    val resultado = MutableStateFlow<String?>(null)

    // No Android 9, o certificado de um arquivo ainda não instalado vem vazio pela forma nova.
    @Suppress("DEPRECATION")
    private val ASSINATURAS = if (Build.VERSION.SDK_INT >= 29) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    @Suppress("DEPRECATION")
    private fun assinaturas(p: PackageInfo): Set<String> =
      ((if (Build.VERSION.SDK_INT >= 29) p.signingInfo?.apkContentsSigners else p.signatures) ?: emptyArray())
        .map { s -> MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).hex() }.toSet()

    private fun ByteArray.hex() = joinToString("") { "%02x".format(it) }

    private fun sha256(f: File): String {
      val d = MessageDigest.getInstance("SHA-256")
      f.inputStream().use { de ->
        val parte = ByteArray(64 * 1024)
        while (true) {
          val n = de.read(parte)
          if (n < 0) break
          d.update(parte, 0, n)
        }
      }
      return d.digest().hex()
    }

    private fun numero(s: String): List<Int>? = Regex("""^v?(\d{1,5})\.(\d{1,5})\.(\d{1,5})(?:-.*)?$""").find(s)
      ?.groupValues?.drop(1)?.map { it.toInt() }

    fun maisNova(a: String, b: String): Boolean {
      val x = numero(a) ?: return false
      val y = numero(b) ?: return false
      return x.zip(y).firstOrNull { (i, j) -> i != j }?.let { (i, j) -> i > j } ?: false
    }

    fun ler(texto: String, atual: String, origem: String = ORIGEM): Versao? {
      val p = runCatching { json.decodeFromString<Publicacao>(texto) }.getOrNull() ?: return null
      if (p.draft || p.prerelease || !maisNova(p.tag, atual)) return null
      val n = numero(p.tag)!!.joinToString(".")
      val a = p.assets.firstOrNull { (it.name.startsWith("karma-$n-") || it.name == "karma-$n.apk") && it.name.endsWith(".apk") } ?: return null
      // Sem o SHA-256 publicado não há como conferir: não oferece.
      val sha = a.digest?.removePrefix("sha256:")?.takeIf { Regex("[0-9a-f]{64}").matches(it) } ?: return null
      if (!a.url.startsWith(origem) || a.size !in 1..MAXIMO) return null
      return Versao(n, a.url, sha, a.size, p.body.orEmpty().lineSequence()
        .map { it.trim().removePrefix("- ").removePrefix("* ").replace("**", "").replace("`", "") }
        .filter { it.isNotEmpty() && !it.startsWith("#") && "SHA-256" !in it }.take(8).joinToString("\n").take(700))
    }
  }
}

/** Recebe do sistema o andamento da instalação. Não exportado. */
class InstalacaoReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
      PackageInstaller.STATUS_PENDING_USER_ACTION -> {
        val tela = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
        runCatching { context.startActivity(tela.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
          .onFailure { Atualizador.resultado.value = "O Android não abriu a instalação. Tente de novo." }
      }
      PackageInstaller.STATUS_SUCCESS -> Unit
      PackageInstaller.STATUS_FAILURE_ABORTED -> Atualizador.resultado.value = "A instalação foi cancelada."
      PackageInstaller.STATUS_FAILURE_STORAGE -> Atualizador.resultado.value = "Falta espaço para instalar."
      PackageInstaller.STATUS_FAILURE_BLOCKED -> Atualizador.resultado.value = "O Android ou a proteção do aparelho bloqueou a instalação."
      PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
        Atualizador.resultado.value = "Esta versão não pode ser instalada por cima da atual."
      else -> Atualizador.resultado.value = "O Android não conseguiu instalar. Tente de novo."
    }
  }
}
