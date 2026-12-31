@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.catsmoker.app.screens.gaming.graphics

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.catsmoker.app.platform.shell.ShellRunner
import com.catsmoker.app.ui.components.ChipFlowRow
import com.catsmoker.app.ui.components.LabelledSwitch
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.launch

@EntryPoint
@InstallIn(SingletonComponent::class)
internal interface DevShellEntryPoint {
    fun shellRunner(): ShellRunner
}

/** table: a Settings table, "prop", "open" (Android screen only) or "header". */
private class Opt(
    val label: String, val info: String, val table: String, val key: String = "",
    val on: String = "1", val off: String = "0", val def: String = off,
    val choices: List<Pair<String, String>> = emptyList()
) {
    val id = "$table/$key"
    val read = if (table == "prop") "getprop $key" else "settings get $table $key"
    fun write(v: String) = when {
        table == "prop" -> "setprop $key '$v' && { service call activity 1599295570 >/dev/null 2>&1; true; }"
        v.isEmpty() -> "settings delete $table $key"
        else -> "settings put $table $key '$v'"
    }
}

private fun h(l: String) = Opt(l, "", "header")
private fun o(l: String, i: String) = Opt(l, i, "open")
private fun g(l: String, k: String, i: String, def: String = "0", on: String = "1", off: String = "0") =
    Opt(l, i, "global", k, on, off, def)
private fun p(l: String, k: String, i: String, on: String = "true", off: String = "false") =
    Opt(l, i, "prop", k, on, off)
private fun c(l: String, t: String, k: String, i: String, def: String, vararg v: Pair<String, String>) =
    Opt(l, i, t, k, def = def, choices = v.toList())

private fun scale(l: String, k: String, i: String) = c(l, "global", k, i, "1",
    *listOf("0", "0.5", "1", "1.5", "2", "5", "10").map { it to it + "x" }.toTypedArray())

private val options = listOf(
    h("General"),
    g("Pantalla activa al cargar", "stay_on_while_plugged_in", "La pantalla no se apaga mientras se carga.", on = "7"),
    o("Memoria", "Muestra cuánta RAM usan las apps."),
    o("Informe de errores", "Genera un archivo con el estado del sistema para diagnosticar fallos."),
    o("Contraseña de copias de seguridad", "Protege las copias completas hechas desde el PC."),
    o("Desbloqueo de OEM", "El desbloqueo OEM permite desbloquear el bootloader. Puede borrar el teléfono y anular la garantía."),
    o("Servicios en ejecución", "Muestra y permite detener procesos activos."),
    o("Modo de color de imagen", "Elige el espacio de color de la pantalla, como sRGB."),
    o("Implementación de WebView", "Elige el motor que muestra páginas web dentro de las apps."),
    g("No actualizar al reiniciar", "ota_disable_automatic_update", "Evita que las actualizaciones se apliquen solas al reiniciar."),
    o("DSU Loader", "Prueba otra imagen del sistema sin reemplazar la actual."),
    o("Marcas de funciones", "Activa funciones experimentales de Android."),
    o("Mosaicos para desarrolladores", "Añade accesos de desarrollo a los ajustes rápidos."),
    g("Modo demo", "sysui_demo_allowed", "Permite limpiar la barra de estado para capturas."),
    o("Rastreo del sistema", "Graba la actividad del sistema para analizar el rendimiento."),

    h("Depuración"),
    g("Depuración USB", "adb_enabled", "Permite controlar el teléfono desde un PC. Apagarla puede cortar Shizuku."),
    g("Depuración inalámbrica", "adb_wifi_enabled", "ADB por Wi-Fi. Apagarla puede cortar Shizuku."),
    o("Revocar autorizaciones USB", "Olvida los ordenadores autorizados."),
    g("No caducar autorizaciones ADB", "adb_allowed_connection_time", "Los PC autorizados no caducan. Menos seguro.", def = "604800000", on = "0", off = "604800000"),
    Opt("Atajo de informe de errores", "Añade el informe de errores al menú de apagado.", "secure", "bugreport_in_power_menu"),
    o("App de ubicación simulada", "Permite que una app falsifique el GPS para pruebas."),
    g("Inspección de atributos de vista", "debug_view_attributes", "Deja que herramientas lean las propiedades de la interfaz."),
    o("App a depurar y esperar depurador", "Elige una app para depurarla desde que arranca."),
    g("Verificar apps por ADB", "verifier_verify_adb_installs", "Analiza las apps instaladas desde el PC.", def = "1"),
    c("Búfer del registro", "prop", "persist.logd.size", "Tamaño de los registros. Más tamaño usa más RAM.", "",
        "64K" to "64K", "256K" to "256K", "1M" to "1M", "4M" to "4M", "8M" to "8M"),
    g("Capas de depuración de GPU", "enable_gpu_debug_layers", "Permite capas de análisis gráfico en apps depurables."),

    h("Redes"),
    g("Certificación de pantalla inalámbrica", "wifi_display_certification_on", "Muestra opciones de certificación al transmitir pantalla."),
    o("Registro detallado de Wi-Fi", "Añade más datos de Wi-Fi a los registros."),
    g("Limitar búsqueda de Wi-Fi", "wifi_scan_throttle_enabled", "Reduce búsquedas de redes para ahorrar batería.", def = "1"),
    g("MAC aleatoria no persistente", "enhanced_mac_randomization_force_enabled", "Cambia la MAC Wi-Fi con más frecuencia."),
    g("Datos móviles siempre activos", "mobile_data_always_on", "Acelera el cambio desde Wi-Fi; gasta más batería.", def = "1"),
    g("Desactivar aceleración al compartir red", "tether_offload_disabled", "Desactiva el hardware que acelera el punto de acceso."),
    o("Configuración USB predeterminada", "Elige qué hace el cable: cargar, archivos, etc."),

    h("Bluetooth"),
    p("Desactivar volumen absoluto", "persist.bluetooth.disableabsvol", "Separa el volumen del teléfono y del auricular. Reactiva Bluetooth."),
    c("Versión AVRCP", "prop", "persist.bluetooth.avrcpversion", "Versión de los controles multimedia.", "",
        "avrcp14" to "1.4", "avrcp15" to "1.5", "avrcp16" to "1.6"),
    c("Versión MAP", "prop", "persist.bluetooth.mapversion", "Versión del acceso a mensajes para autos y relojes.", "",
        "map12" to "1.2", "map13" to "1.3", "map14" to "1.4"),
    c("Registro HCI Bluetooth", "prop", "persist.bluetooth.btsnooplogmode", "Guarda el tráfico Bluetooth; puede incluir datos privados.", "disabled",
        "disabled" to "No", "filtered" to "Filtrado", "full" to "Completo"),
    o("Códec, muestreo, bits y canales de audio", "Ajusta la calidad del audio con el auricular conectado."),
    o("LE Audio", "Opciones del audio Bluetooth de bajo consumo."),

    h("Entrada y dibujo"),
    Opt("Mostrar toques", "Marca donde tocas la pantalla.", "system", "show_touches"),
    Opt("Ubicación del puntero", "Muestra coordenadas y trayectoria del dedo.", "system", "pointer_location"),
    o("Actualizaciones de superficie", "Hace parpadear las superficies al redibujarse."),
    p("Límites de diseño", "debug.layout", "Dibuja bordes y márgenes de cada elemento."),
    p("Diseño de derecha a izquierda", "debug.force_rtl", "Invierte la interfaz; puede requerir cambiar de idioma."),
    scale("Animación de ventana", "window_animation_scale", "Velocidad de apertura de ventanas. 0 la quita."),
    scale("Animación de transición", "transition_animation_scale", "Velocidad al cambiar de pantalla."),
    scale("Duración de animador", "animator_duration_scale", "Velocidad de animaciones dentro de las apps."),
    c("Pantalla secundaria simulada", "global", "overlay_display_devices", "Crea una pantalla flotante para pruebas.", "",
        "" to "No", "720x480/142" to "480p", "1280x720/213" to "720p", "1920x1080/320" to "1080p"),
    o("Ancho mínimo y recorte de pantalla", "Cambia el tamaño de la interfaz o simula una muesca."),

    h("Renderizado y color"),
    p("Actualizaciones de vistas", "debug.hwui.show_dirty_regions", "Resalta las zonas redibujadas."),
    p("Capas de hardware actualizadas", "debug.hwui.show_layers_updates", "Marca en verde las capas al actualizarse."),
    p("Sobredibujado de GPU", "debug.hwui.overdraw", "Colorea los píxeles pintados varias veces.", on = "show"),
    p("Perfil HWUI en barras", "debug.hwui.profile", "Gráfica del tiempo de cada fotograma.", on = "visual_bars"),
    p("Forzar MSAA 4x", "debug.egl.force_msaa", "Suaviza bordes en OpenGL ES 2; gasta más batería."),
    p("Forzar modo oscuro", "debug.hwui.force_dark", "Oscurece apps sin tema oscuro. Puede verse mal."),
    o("Desactivar superposiciones HW", "Usa siempre la GPU para componer la pantalla."),
    o("Mostrar frecuencia de actualización", "Muestra los Hz actuales en pantalla."),
    c("Simular espacio de color", "secure", "accessibility_display_daltonizer", "Elige el tipo de visión a simular. Actívalo abajo.", "",
        "0" to "Gris", "12" to "Deuteranomalía", "11" to "Protanomalía", "13" to "Tritanomalía"),
    Opt("Aplicar espacio de color", "Activa o desactiva la simulación elegida.", "secure", "accessibility_display_daltonizer_enabled"),
    Opt("Desactivar audio USB automático", "No envía el sonido a dispositivos USB.", "secure", "usb_audio_automatic_routing_disabled"),

    h("Apps y multimedia"),
    p("Modo estricto visual", "persist.sys.strictmode.visual", "La pantalla parpadea si una app bloquea su hilo principal.", on = "1", off = "0"),
    g("Forzar actividades redimensionables", "force_resizable_activities", "Permite redimensionar cualquier app. Puede requerir reinicio."),
    g("Ventanas de formato libre", "enable_freeform_support", "Ventanas flotantes redimensionables. Requiere reinicio."),
    g("Modo escritorio externo", "force_desktop_mode_on_external_displays", "Escritorio en monitores conectados."),
    g("Multiventana no redimensionable", "enable_non_resizable_multi_window", "Fuerza multiventana en apps incompatibles."),
    g("Permitir apps en almacenamiento externo", "force_allow_on_external", "Permite mover cualquier app a la SD."),
    g("Animación predictiva de atrás", "enable_back_animation", "Previsualiza el destino al deslizar atrás."),
    Opt("Mostrar ANR en segundo plano", "Avisa si una app en segundo plano deja de responder.", "secure", "anr_show_background"),
    Opt("Mostrar siempre el cuadro de fallo", "Avisa desde el primer cierre de una app.", "secure", "show_first_crash_dialog_dev_option"),
    g("Avisos de canal de notificación", "show_notification_channel_warnings", "Avisa si una app notifica sin canal válido."),
    c("Suspender apps en caché", "global", "cached_apps_freezer", "Congela apps inactivas. Requiere reinicio.", "device_default",
        "device_default" to "Auto", "enabled" to "Sí", "disabled" to "No"),
    g("Vigilar procesos fantasma", "settings_enable_monitor_phantom_procs", "Android limita subprocesos excesivos. Apagarlo gasta más recursos.", def = "true", on = "true", off = "false"),
    g("Medición GNSS completa", "enable_gnss_raw_meas_full_tracking", "Mide el GPS sin ciclos de ahorro."),
    o("Reiniciar límite de ShortcutManager", "Restablece el límite de actualizaciones de accesos directos."),
    o("Cambios de compatibilidad", "Activa o desactiva cambios de Android por app."),

    h("Xiaomi (MIUI / HyperOS)"),
    o("Instalar vía USB", "Permite instalar apps desde el PC. Puede pedir cuenta Mi."),
    o("Depuración USB (ajustes de seguridad)", "Permite a ADB simular toques y cambiar permisos."),
    o("Desactivar control de permisos", "Quita restricciones de Xiaomi a ADB. Úsalo con cuidado."),
    o("Optimización MIUI", "Optimizaciones propias de Xiaomi. En versiones nuevas puede estar oculta."),
    o("Desactivar límites de memoria", "Reduce el cierre de procesos secundarios, si tu versión lo ofrece.")
)

@Composable
private fun InfoMark(onLongPress: () -> Unit) {
    Box(
        Modifier.padding(end = 8.dp).size(28.dp)
            .border(BorderStroke(1.dp, MaterialTheme.colorScheme.primary), CircleShape)
            .combinedClickable(onClick = {}, onLongClick = onLongPress, onLongClickLabel = "Ver explicación"),
        contentAlignment = Alignment.Center
    ) { Text("¡", color = MaterialTheme.colorScheme.primary) }
}

@Composable
fun MoreDeveloperOptions(hasPrivilege: Boolean) {
    val context = LocalContext.current
    val app: Context = context.applicationContext
    val shell = remember { EntryPointAccessors.fromApplication(app, DevShellEntryPoint::class.java).shellRunner() }
    val values = remember { mutableStateMapOf<String, String>() }
    var error by remember { mutableStateOf<String?>(null) }
    var help by remember { mutableStateOf<Opt?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmOff by remember { mutableStateOf<Opt?>(null) }
    val scope = rememberCoroutineScope()

    suspend fun refresh(opt: Opt) {
        val r = shell.execResult(opt.read, allowAppFallback = false)
        if (r.isSuccess) {
            val v = r.stdout.trim()
            values[opt.id] = if (v.isEmpty() || v == "null") opt.def else v
        } else values.remove(opt.id)
    }

    fun set(opt: Opt, v: String) {
        busy = true
        scope.launch {
            val r = shell.execResult(opt.write(v), allowAppFallback = false)
            refresh(opt)
            error = if (r.isSuccess && values[opt.id] == v) null
                else "${opt.label}: el sistema no aceptó el cambio. ${r.stderr}"
            busy = false
        }
    }

    fun openAndroid() {
        runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
            .onFailure { error = "No se pudieron abrir las opciones de desarrollador." }
    }

    LaunchedEffect(hasPrivilege) {
        if (hasPrivilege) options.filter { it.table != "open" && it.table != "header" }.forEach { refresh(it) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Mantén presionado ¡ para saber qué hace cada opción.", style = MaterialTheme.typography.bodySmall)
        if (!hasPrivilege) Text("Los interruptores requieren root o Shizuku.", style = MaterialTheme.typography.bodySmall)
        options.forEach { opt ->
            if (opt.table == "header") {
                HorizontalDivider()
                Text(opt.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                return@forEach
            }
            val current = values[opt.id]
            Row(verticalAlignment = Alignment.CenterVertically) {
                InfoMark { help = opt }
                Text(opt.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                if (opt.table == "open") {
                    TextButton(onClick = { openAndroid() }) { Text("Abrir") }
                } else if (opt.choices.isEmpty()) {
                    LabelledSwitch(
                        label = opt.label,
                        checked = current != null && current != opt.off,
                        onCheckedChange = {
                            if (!it && opt.key.startsWith("adb_") && opt.key.endsWith("enabled")) confirmOff = opt
                            else set(opt, if (it) opt.on else opt.off)
                        },
                        enabled = hasPrivilege && current != null && !busy
                    )
                }
            }
            if (opt.choices.isNotEmpty()) {
                ChipFlowRow {
                    opt.choices.forEach { (value, name) ->
                        FilterChip(
                            selected = current == value || (current?.toFloatOrNull() != null && current.toFloatOrNull() == value.toFloatOrNull()),
                            onClick = { set(opt, value) },
                            enabled = hasPrivilege && !busy,
                            label = { Text(name) }
                        )
                    }
                }
            }
        }
    }

    confirmOff?.let { opt ->
        AlertDialog(
            onDismissRequest = { confirmOff = null },
            title = { Text("¿Apagar ${opt.label}?") },
            text = { Text("Shizuku puede detenerse y los interruptores dejarán de funcionar hasta que lo inicies otra vez.") },
            confirmButton = { TextButton(onClick = { confirmOff = null; set(opt, opt.off) }) { Text("Apagar") } },
            dismissButton = { TextButton(onClick = { confirmOff = null }) { Text("Cancelar") } }
        )
    }
    help?.let {
        AlertDialog(
            onDismissRequest = { help = null },
            title = { Text(it.label) },
            text = { Text(it.info) },
            confirmButton = { TextButton(onClick = { help = null }) { Text("Entendido") } }
        )
    }
    error?.let {
        AlertDialog(
            onDismissRequest = { error = null },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("Cerrar") } }
        )
    }
}
