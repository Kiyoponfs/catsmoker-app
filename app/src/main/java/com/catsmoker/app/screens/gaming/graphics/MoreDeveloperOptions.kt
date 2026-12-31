package com.catsmoker.app.screens.gaming.graphics

import android.content.Context
import androidx.compose.foundation.layout.*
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

/** [table] is a Settings table, or "prop" for a system property. */
private class DevOption(
    val label: String,
    val table: String,
    val key: String,
    val on: String = "1",
    val off: String = "0",
    val default: String = off,
    val choices: List<String> = emptyList()
) {
    val read = if (table == "prop") "getprop $key" else "settings get $table $key"
    // 1599295570 asks running services to reload system properties.
    fun write(v: String) = if (table == "prop") {
        "setprop $key $v && { service call activity 1599295570 >/dev/null 2>&1; true; }"
    } else "settings put $table $key $v"
}

private val scales = listOf("0", "0.5", "1", "1.5", "2", "5", "10")

private val options = listOf(
    DevOption("Pantalla activa al cargar", "global", "stay_on_while_plugged_in", on = "7"),
    DevOption("Verificar apps instaladas por ADB", "global", "verifier_verify_adb_installs", default = "1"),
    DevOption("Mostrar toques", "system", "show_touches"),
    DevOption("Ubicación del puntero", "system", "pointer_location"),
    DevOption("Mostrar límites de diseño", "prop", "debug.layout", "true", "false"),
    DevOption("Mostrar sobredibujado de GPU", "prop", "debug.hwui.overdraw", "show", "false"),
    DevOption("Perfil de renderizado HWUI (barras)", "prop", "debug.hwui.profile", "visual_bars", "false"),
    DevOption("Mostrar actualizaciones de vistas", "prop", "debug.hwui.show_dirty_regions", "true", "false"),
    DevOption("Mostrar capas de hardware actualizadas", "prop", "debug.hwui.show_layers_updates", "true", "false"),
    DevOption("Forzar diseño de derecha a izquierda", "global", "debug.force_rtl"),
    DevOption("Forzar actividades redimensionables", "global", "force_resizable_activities"),
    DevOption("Ventanas de formato libre", "global", "enable_freeform_support"),
    DevOption("Modo escritorio en pantalla externa", "global", "force_desktop_mode_on_external_displays"),
    DevOption("Multiventana para apps no redimensionables", "global", "enable_non_resizable_multi_window"),
    DevOption("Mostrar ANR en segundo plano", "secure", "anr_show_background"),
    DevOption("Limitar búsqueda de Wi-Fi", "global", "wifi_scan_throttle_enabled", default = "1"),
    DevOption("Datos móviles siempre activos", "global", "mobile_data_always_on", default = "1"),
    DevOption("Desactivar aceleración de conexión compartida", "global", "tether_offload_disabled"),
    DevOption("Escala de animación de ventana", "global", "window_animation_scale", default = "1", choices = scales),
    DevOption("Escala de transición", "global", "transition_animation_scale", default = "1", choices = scales),
    DevOption("Escala de duración de animador", "global", "animator_duration_scale", default = "1", choices = scales),
    DevOption("Búfer del registro", "prop", "persist.logd.size", default = "", choices = listOf("64K", "256K", "1M", "4M", "8M"))
)

@Composable
fun MoreDeveloperOptions(hasPrivilege: Boolean) {
    val context: Context = LocalContext.current.applicationContext
    val shell = remember { EntryPointAccessors.fromApplication(context, DevShellEntryPoint::class.java).shellRunner() }
    val values = remember { mutableStateMapOf<String, String>() }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    suspend fun refresh(o: DevOption) {
        val r = shell.execResult(o.read, allowAppFallback = false)
        if (r.isSuccess) {
            val v = r.stdout.trim()
            values[o.key] = if (v.isEmpty() || v == "null") o.default else v
        } else values.remove(o.key)
    }

    fun set(o: DevOption, v: String) {
        busy = true
        scope.launch {
            val r = shell.execResult(o.write(v), allowAppFallback = false)
            refresh(o)
            error = if (r.isSuccess) null else "${o.label}: ${r.stderr.ifBlank { "el sistema rechazó el cambio" }}"
            busy = false
        }
    }

    LaunchedEffect(hasPrivilege) { if (hasPrivilege) options.forEach { refresh(it) } }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Más opciones de desarrollador", style = MaterialTheme.typography.titleSmall)
        if (!hasPrivilege) {
            Text("Requiere root o Shizuku.", style = MaterialTheme.typography.bodySmall)
            return@Column
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        options.forEach { o ->
            val current = values[o.key]
            if (o.choices.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(o.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    LabelledSwitch(
                        label = o.label,
                        checked = current != null && current != o.off,
                        onCheckedChange = { set(o, if (it) o.on else o.off) },
                        enabled = current != null && !busy
                    )
                }
            } else {
                Text(o.label, style = MaterialTheme.typography.bodyMedium)
                ChipFlowRow {
                    o.choices.forEach { c ->
                        FilterChip(
                            selected = current == c || (current?.toFloatOrNull() != null && current.toFloatOrNull() == c.toFloatOrNull()),
                            onClick = { set(o, c) },
                            enabled = !busy,
                            label = { Text(c) }
                        )
                    }
                }
            }
        }
    }
}
