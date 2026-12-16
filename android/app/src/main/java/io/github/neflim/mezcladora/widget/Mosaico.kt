package io.github.neflim.mezcladora.widget

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.neflim.mezcladora.nucleo.Atajos
import io.github.neflim.mezcladora.red.hacerAtajoConEstado

// Mosaicos rápidos en la barra de ajustes rápidos de Android: silenciar la PC o apagar el
// micrófono desde cualquier app, sin volver al escritorio ni abrir la Mezcladora.

abstract class MosaicoBase(private val accion: String) : TileService() {
    private val principal = Handler(Looper.getMainLooper())

    override fun onStartListening() {
        super.onStartListening()
        val mosaico = qsTile ?: return
        if (mosaico.state == Tile.STATE_UNAVAILABLE) {
            mosaico.state = Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= 29 && mosaico.subtitle.isNullOrBlank()) {
            val nombrePc = getSharedPreferences("mezcladora", MODE_PRIVATE).getString("pc_nombre", null)
            mosaico.subtitle = nombrePc ?: "Mezcladora"
        }
        mosaico.updateTile()
    }

    override fun onClick() {
        super.onClick()
        val aplicacion = applicationContext
        actualizarMosaico(subtitulo = "…", activo = null)
        WidgetMezcladora.ejecutar {
            val resultado = hacerAtajoConEstado(aplicacion, accion)
            principal.post { actualizarMosaico(subtitulo = resultado.texto, activo = resultado.activo) }
        }
    }

    private fun actualizarMosaico(subtitulo: String, activo: Boolean?) {
        val mosaico = qsTile ?: return
        if (activo != null) {
            mosaico.state = if (activo) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        }
        if (Build.VERSION.SDK_INT >= 29) {
            mosaico.subtitle = subtitulo
        }
        mosaico.updateTile()
    }
}

class MosaicoSilencio : MosaicoBase(Atajos.SILENCIO)

class MosaicoMicrofono : MosaicoBase(Atajos.MICROFONO)
