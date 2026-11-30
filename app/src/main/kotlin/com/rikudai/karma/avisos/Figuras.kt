package com.rikudai.karma.avisos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import androidx.annotation.DrawableRes
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import com.rikudai.karma.R
import com.rikudai.karma.dominio.Categoria
import com.rikudai.karma.dominio.Tipo
import com.rikudai.karma.ui.CORES_AVISO
import com.rikudai.karma.ui.CORES_RUSH
import com.rikudai.karma.ui.Nivel
import com.rikudai.karma.ui.icone
import com.rikudai.karma.ui.iconeDoTitulo
import com.rikudai.karma.ui.moldura
import com.rikudai.karma.ui.noMeio
import com.rikudai.karma.ui.rosto

/** As mesmas figuras das telas, em imagem, para as notificações. */
class Figuras(private val context: Context) {
  private val k = CORES_AVISO
  private val lado = 192

  private fun desenhar(f: DrawScope.() -> Unit): Bitmap {
    val img = ImageBitmap(lado, lado)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, androidx.compose.ui.graphics.Canvas(img), Size(lado.toFloat(), lado.toFloat()), f)
    return img.asAndroidBitmap()
  }

  private fun DrawScope.glifo(@DrawableRes id: Int, cor: Color) {
    val d = ContextCompat.getDrawable(context, id)?.mutate() ?: return
    d.setTint(cor.toArgb())
    d.setBounds(0, 0, size.width.toInt(), size.height.toInt())
    drawIntoCanvas { d.draw(it.nativeCanvas) }
  }

  fun selo(t: Tipo) = desenhar {
    drawRoundRect(k.de(t), cornerRadius = CornerRadius(size.width * 0.32f))
    noMeio(0.58f) { glifo(t.icone, k.sobreTipo) }
  }

  fun rosto(c: Categoria) = desenhar { rosto(c, k.de(c), k.sobreTipo) }

  fun medalha(slug: String, nivel: Nivel) = desenhar {
    val cor = k.de(when (nivel) { Nivel.LENDARIO -> Categoria.AMADOR; Nivel.ZOEIRO -> Categoria.PREGUICOSO; Nivel.COMUM -> Categoria.PROFISSIONAL })
    moldura(nivel, cor, k.sobreTipo, if (nivel == Nivel.LENDARIO) k.de(Categoria.PREGUICOSO) else cor) { glifo(iconeDoTitulo(slug), k.sobreTipo) }
  }

  fun resumo(q: Periodo) = desenhar {
    drawCircle(k.de(if (q == Periodo.MANHA) Categoria.AMADOR else Categoria.PREGUICOSO))
    noMeio(0.58f) { glifo(if (q == Periodo.MANHA) R.drawable.ui_resumo else R.drawable.titulo_galo, k.sobreTipo) }
  }

  fun rush() = desenhar {
    drawRoundRect(Brush.linearGradient(CORES_RUSH), cornerRadius = CornerRadius(size.width * 0.32f))
    noMeio(0.7f) { glifo(R.drawable.ui_raio, k.sobreTipo) }
  }

  fun redonda(b: Bitmap): Bitmap {
    val s = minOf(b.width, b.height)
    val r = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
    Canvas(r).drawCircle(s / 2f, s / 2f, s / 2f, p)
    return r
  }
}
