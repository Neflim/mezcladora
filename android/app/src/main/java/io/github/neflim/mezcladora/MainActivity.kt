package io.github.neflim.mezcladora

import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import io.github.neflim.mezcladora.ui.App
import io.github.neflim.mezcladora.ui.Tema
import io.github.neflim.mezcladora.ui.esOscura

class MainActivity : ComponentActivity() {
    private val vm: MezcladoraViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val oscuro = vm.apariencia.esOscura()
            // Los íconos de la barra de estado se tienen que leer sobre el fondo elegido.
            LaunchedEffect(oscuro) {
                val barras = if (oscuro) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = barras, navigationBarStyle = barras)
            }
            LaunchedEffect(vm.pantallaEncendida) {
                if (vm.pantallaEncendida) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
            Tema(oscuro) { App(vm) }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.alMostrar()
    }

    override fun onStop() {
        super.onStop()
        vm.alOcultar()
    }

    /** Con la mezcladora abierta, los botones de volumen del celu manejan el de la PC. */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        val paso = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> PASO
            KeyEvent.KEYCODE_VOLUME_DOWN -> -PASO
            else -> return super.onKeyDown(keyCode, event)
        }
        return vm.cambiarGeneral(paso) || super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if ((keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) && vm.manejaVolumen) {
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    private companion object {
        const val PASO = 0.05f
    }
}
