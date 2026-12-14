package com.example.pastillero

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExitToApp
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.google.firebase.database.FirebaseDatabase

class MainActivity : ComponentActivity() {

    private lateinit var firebaseHelper: FirebaseHelper

    override fun onCreate(instanciaGuardada: Bundle?) {
        super.onCreate(instanciaGuardada)
        try {
            FirebaseDatabase.getInstance().setPersistenceEnabled(true)
        } catch (_: Exception) {
        }
        NotificacionHelper.crearCanal(this)
        firebaseHelper = FirebaseHelper()

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    PastilleroApp(firebaseHelper)
                }
            }
        }
    }
}

@Composable
fun PastilleroApp(firebaseHelper: FirebaseHelper) {
    var verificandoSesion by remember { mutableStateOf(true) }
    var usuarioActual by remember { mutableStateOf<UsuarioPerfil?>(null) }

    LaunchedEffect(Unit) {
        firebaseHelper.verificarSesionActiva { perfil ->
            usuarioActual = perfil
            verificandoSesion = false
        }
    }

    when {
        verificandoSesion -> {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator()
                Spacer(modifier = Modifier.height(14.dp))
                Text("Verificando sesión...", style = MaterialTheme.typography.bodyMedium)
            }
        }
        usuarioActual == null -> {
            LoginPantalla(
                firebaseHelper = firebaseHelper,
                onLoginExitoso = { perfil -> usuarioActual = perfil }
            )
        }
        else -> {
            MainScreen(
                firebaseHelper = firebaseHelper,
                usuario = usuarioActual!!,
                onCerrarSesion = {
                    firebaseHelper.guardarLog("Sesión cerrada: ${usuarioActual?.nombre}")
                    firebaseHelper.cerrarSesion()
                    usuarioActual = null
                }
            )
        }
    }
}

// =========================================================================
// PANTALLA 1: LOGIN FLEXIBLE + BLOQUEO PERSISTENTE + PRIMER ADMINISTRADOR
// =========================================================================
@Composable
fun LoginPantalla(
    firebaseHelper: FirebaseHelper,
    onLoginExitoso: (UsuarioPerfil) -> Unit
) {
    val context = LocalContext.current
    var identificadorText by remember { mutableStateOf("") }
    var passText by remember { mutableStateOf("") }
    var errorIdentificador by remember { mutableStateOf("") }
    var errorPass by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf("") }
    var infoMsg by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var mostrarDialogoRecuperar by remember { mutableStateOf(false) }
    var estaConectado by remember { mutableStateOf(RedHelper.hayInternet(context)) }

    var adminConfigurado by remember { mutableStateOf(true) }
    var mostrarDialogoPrimerAdmin by remember { mutableStateOf(false) }

    val gestorTeclado = LocalFocusManager.current

    DisposableEffect(Unit) {
        val listener = firebaseHelper.escucharAdminConfigurado { configurado ->
            adminConfigurado = configurado
        }
        val connListener = firebaseHelper.escucharConexion { conectado ->
            estaConectado = conectado
        }
        onDispose {
            firebaseHelper.dejarDeEscucharAdminConfigurado(listener)
            firebaseHelper.dejarDeEscucharConexion(connListener)
        }
    }

    Column(
        modifier = Modifier
            .padding(24.dp)
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Center
    ) {
        Text("Pastillero IoT", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Text(
            "Ingresa con tu usuario corto o correo electrónico",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (!estaConectado) {
            Spacer(modifier = Modifier.height(14.dp))
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.Warning,
                        contentDescription = "Sin conexión",
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "Sin conexión a internet. Necesitas red para iniciar sesión o recuperar tu cuenta.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        OutlinedTextField(
            value = identificadorText,
            onValueChange = {
                identificadorText = it
                errorIdentificador = ""
                errorMsg = ""
            },
            label = { Text("Usuario o correo electrónico") },
            placeholder = { Text("Ej: donjuan o admin@correo.cl") },
            isError = errorIdentificador.isNotEmpty(),
            supportingText = if (errorIdentificador.isNotEmpty()) {
                { Text(errorIdentificador) }
            } else null,
            modifier = Modifier.fillMaxWidth(),
            enabled = !isLoading,
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Next
            ),
            keyboardActions = KeyboardActions(
                onNext = { gestorTeclado.moveFocus(FocusDirection.Next) }
            )
        )

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = passText,
            onValueChange = {
                passText = it
                errorPass = ""
                errorMsg = ""
            },
            label = { Text("Contraseña") },
            visualTransformation = PasswordVisualTransformation(),
            isError = errorPass.isNotEmpty(),
            supportingText = if (errorPass.isNotEmpty()) {
                { Text(errorPass) }
            } else null,
            modifier = Modifier.fillMaxWidth(),
            enabled = !isLoading,
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(
                onDone = { gestorTeclado.clearFocus() }
            )
        )

        if (errorMsg.isNotEmpty()) {
            Text(
                text = errorMsg,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 10.dp)
            )
        }

        if (infoMsg.isNotEmpty()) {
            Text(
                text = infoMsg,
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 10.dp)
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Button(
            onClick = {
                gestorTeclado.clearFocus()
                errorMsg = ""
                infoMsg = ""
                errorIdentificador = ValidacionEntrada.validarIdentificador(identificadorText)
                errorPass = ValidacionEntrada.validarPassword(passText)

                if (errorIdentificador.isNotEmpty() || errorPass.isNotEmpty()) {
                    return@Button
                }
                if (!RedHelper.hayInternet(context)) {
                    errorMsg = "Sin conexión a internet. Conéctate a una red antes de iniciar sesión."
                    return@Button
                }

                isLoading = true
                firebaseHelper.login(identificadorText, passText) { perfil, error ->
                    isLoading = false
                    if (perfil != null) {
                        firebaseHelper.guardarLog("Login exitoso: ${perfil.nombre} (${perfil.rol})")
                        onLoginExitoso(perfil)
                    } else {
                        errorMsg = error
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            enabled = !isLoading
        ) {
            Text(if (isLoading) "Verificando..." else "Iniciar Sesión")
        }

        Spacer(modifier = Modifier.height(8.dp))

        TextButton(
            onClick = { mostrarDialogoRecuperar = true },
            enabled = !isLoading,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            Text("¿Olvidaste tu contraseña o cuenta bloqueada?")
        }

        if (!adminConfigurado) {
            Spacer(modifier = Modifier.height(20.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "Primer encendido del pastillero",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.CenterHorizontally)
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = { mostrarDialogoPrimerAdmin = true },
                enabled = !isLoading && estaConectado,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.Person, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Configurar Pastillero (Crear Admin)")
            }
        }
    }

    if (mostrarDialogoRecuperar) {
        var idRecup by remember { mutableStateOf(identificadorText) }
        var enviando by remember { mutableStateOf(false) }
        var errorRecup by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { if (!enviando) mostrarDialogoRecuperar = false },
            title = { Text("Recuperar o desbloquear cuenta") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Ingresa tu usuario corto o correo registrado. Te enviaremos un enlace oficial para crear una contraseña nueva y desbloquear el acceso.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = idRecup,
                        onValueChange = {
                            idRecup = it
                            errorRecup = ""
                        },
                        label = { Text("Usuario o correo") },
                        isError = errorRecup.isNotEmpty(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (errorRecup.isNotEmpty()) {
                        Text(errorRecup, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !enviando,
                    onClick = {
                        val errId = ValidacionEntrada.validarIdentificador(idRecup)
                        if (errId.isNotEmpty()) {
                            errorRecup = errId
                            return@Button
                        }
                        if (!RedHelper.hayInternet(context)) {
                            errorRecup = "Sin conexión a internet. Revisa tu red para enviar el correo."
                            return@Button
                        }
                        enviando = true
                        errorRecup = ""
                        firebaseHelper.enviarRecuperacionClave(idRecup) { ok, msg ->
                            enviando = false
                            if (ok) {
                                infoMsg = msg
                                errorMsg = ""
                                mostrarDialogoRecuperar = false
                            } else {
                                errorRecup = msg
                            }
                        }
                    }
                ) {
                    Text(if (enviando) "Enviando..." else "Enviar enlace")
                }
            },
            dismissButton = {
                TextButton(enabled = !enviando, onClick = { mostrarDialogoRecuperar = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (mostrarDialogoPrimerAdmin) {
        var nombreAdmin by remember { mutableStateOf("") }
        var emailAdmin by remember { mutableStateOf("") }
        var passAdmin by remember { mutableStateOf("") }
        var passConfirm by remember { mutableStateOf("") }
        var errorAdmin by remember { mutableStateOf("") }
        var registrando by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { if (!registrando) mostrarDialogoPrimerAdmin = false },
            title = { Text("Configurar Administrador") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Crea la cuenta principal de este pastillero. Una vez registrada, esta opción se deshabilitará por seguridad.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = nombreAdmin,
                        onValueChange = {
                            nombreAdmin = it
                            errorAdmin = ""
                        },
                        label = { Text("Nombre completo") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = emailAdmin,
                        onValueChange = {
                            emailAdmin = it
                            errorAdmin = ""
                        },
                        label = { Text("Correo electrónico real") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = passAdmin,
                        onValueChange = {
                            passAdmin = it
                            errorAdmin = ""
                        },
                        label = { Text("Contraseña (mín. 6 caracteres)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = passConfirm,
                        onValueChange = {
                            passConfirm = it
                            errorAdmin = ""
                        },
                        label = { Text("Confirmar contraseña") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (errorAdmin.isNotEmpty()) {
                        Text(errorAdmin, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !registrando,
                    onClick = {
                        val err = ValidacionEntrada.validarNombre(nombreAdmin).ifEmpty {
                            ValidacionEntrada.validarCorreo(emailAdmin)
                        }.ifEmpty {
                            ValidacionEntrada.validarPassword(passAdmin)
                        }.ifEmpty {
                            if (passAdmin != passConfirm) "Las contraseñas no coinciden." else ""
                        }
                        if (err.isNotEmpty()) {
                            errorAdmin = err
                            return@Button
                        }
                        if (!RedHelper.hayInternet(context)) {
                            errorAdmin = "Sin conexión a internet. Conéctate a una red para configurar el pastillero."
                            return@Button
                        }
                        registrando = true
                        errorAdmin = ""
                        firebaseHelper.registrarPrimerAdmin(nombreAdmin, emailAdmin, passAdmin) { perfil, errReg ->
                            registrando = false
                            if (perfil != null) {
                                mostrarDialogoPrimerAdmin = false
                                onLoginExitoso(perfil)
                            } else {
                                errorAdmin = errReg
                            }
                        }
                    }
                ) {
                    Text(if (registrando) "Configurando..." else "Crear Admin")
                }
            },
            dismissButton = {
                TextButton(enabled = !registrando, onClick = { mostrarDialogoPrimerAdmin = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

// =========================================================================
// PANTALLA 2: CONTENEDOR PRINCIPAL + VIGILANCIA GLOBAL + MODO OFFLINE
// =========================================================================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    firebaseHelper: FirebaseHelper,
    usuario: UsuarioPerfil,
    onCerrarSesion: () -> Unit
) {
    val context = LocalContext.current
    val esAdmin = usuario.rol == "admin"

    var tabSeleccionada by remember { mutableStateOf(0) }
    var dispositivo by remember { mutableStateOf(EstadoDispositivo()) }
    var listaUsuarios by remember { mutableStateOf(listOf<UsuarioPerfil>()) }
    var cuentasBloqueadas by remember { mutableStateOf(setOf<String>()) }
    var listaAlarmas by remember { mutableStateOf(listOf<AlarmaItem>()) }
    var estaConectado by remember { mutableStateOf(RedHelper.hayInternet(context)) }

    val permisoNotifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(esAdmin) {
        if (esAdmin && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permisoNotifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    DisposableEffect(Unit) {
        val connListener = firebaseHelper.escucharConexion { conectado -> estaConectado = conectado }
        val dispListener = firebaseHelper.escucharDispositivo { nuevo -> dispositivo = nuevo }
        val alarmListener = firebaseHelper.escucharAlarmas { nuevas -> listaAlarmas = nuevas }
        val usersListener = if (esAdmin) {
            firebaseHelper.escucharUsuarios { nuevos -> listaUsuarios = nuevos }
        } else null
        val bloqueosListener = if (esAdmin) {
            firebaseHelper.escucharBloqueos { bloqueadas -> cuentasBloqueadas = bloqueadas }
        } else null

        onDispose {
            firebaseHelper.dejarDeEscucharConexion(connListener)
            firebaseHelper.dejarDeEscucharDispositivo(dispListener)
            firebaseHelper.dejarDeEscucharAlarmas(alarmListener)
            if (usersListener != null) {
                firebaseHelper.dejarDeEscucharUsuarios(usersListener)
            }
            if (bloqueosListener != null) {
                firebaseHelper.dejarDeEscucharBloqueos(bloqueosListener)
            }
        }
    }

    LaunchedEffect(dispositivo.alertaCritica, esAdmin) {
        if (esAdmin && dispositivo.alertaCritica) {
            NotificacionHelper.mostrarAlertaCritica(
                context = context,
                medicamento = dispositivo.medicamentoActual.ifEmpty { "Medicamento programado" },
                detalle = dispositivo.ultimoEvento
            )
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Pastillero IoT", style = MaterialTheme.typography.titleLarge)
                        Text(
                            text = "${usuario.nombre} (${if (esAdmin) "Administrador" else "Paciente"})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = onCerrarSesion) {
                        Icon(Icons.Filled.ExitToApp, contentDescription = "Cerrar sesión")
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    icon = { Icon(Icons.Filled.Home, contentDescription = "Control") },
                    label = { Text("Control") },
                    selected = tabSeleccionada == 0,
                    onClick = { tabSeleccionada = 0 }
                )
                NavigationBarItem(
                    icon = { Icon(Icons.Filled.Alarm, contentDescription = "Alarmas") },
                    label = { Text("Alarmas") },
                    selected = tabSeleccionada == 1,
                    onClick = { tabSeleccionada = 1 }
                )
                if (esAdmin) {
                    NavigationBarItem(
                        icon = { Icon(Icons.Filled.Person, contentDescription = "Pacientes") },
                        label = { Text("Pacientes") },
                        selected = tabSeleccionada == 2,
                        onClick = { tabSeleccionada = 2 }
                    )
                    NavigationBarItem(
                        icon = { Icon(Icons.Filled.List, contentDescription = "Historial") },
                        label = { Text("Historial") },
                        selected = tabSeleccionada == 3,
                        onClick = { tabSeleccionada = 3 }
                    )
                }
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .padding(paddingValues)
                .fillMaxSize()
        ) {
            if (!estaConectado) {
                Surface(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Warning,
                            contentDescription = "Modo offline",
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Sin conexión: modo offline activo. Los cambios se guardan localmente y se sincronizarán al volver internet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }

            Box(modifier = Modifier.weight(1f)) {
                when (tabSeleccionada) {
                    0 -> ControlView(firebaseHelper, dispositivo, usuario, esAdmin, estaConectado)
                    1 -> AlarmasView(firebaseHelper, listaAlarmas, listaUsuarios, usuario, esAdmin)
                    2 -> if (esAdmin) PacientesView(firebaseHelper, listaUsuarios, cuentasBloqueadas, estaConectado)
                    3 -> if (esAdmin) LogsView(firebaseHelper)
                }
            }
        }
    }
}

// =========================================================================
// VISTA 1: PANEL DE CONTROL + ALERTA CRÍTICA + GUÍA WI-FI
// =========================================================================
@Composable
fun ControlView(
    firebaseHelper: FirebaseHelper,
    dispositivo: EstadoDispositivo,
    usuario: UsuarioPerfil,
    esAdmin: Boolean,
    estaConectado: Boolean
) {
    val context = LocalContext.current
    var mostrarDialogoWifi by remember { mutableStateOf(false) }
    var medicamentoPrueba by remember { mutableStateOf("Losartan") }
    var errorMedPrueba by remember { mutableStateOf("") }
    var aviso by remember { mutableStateOf("") }

    val comandoPendiente = dispositivo.comando.isNotEmpty()

    Column(
        modifier = Modifier
            .padding(20.dp)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {
        if (dispositivo.alertaCritica) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Filled.Warning,
                        contentDescription = "Alerta crítica",
                        tint = MaterialTheme.colorScheme.onError,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            "¡ALERTA CRÍTICA!",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onError
                        )
                        Text(
                            "El paciente no ha confirmado su dosis (${dispositivo.medicamentoActual.ifEmpty { "Medicamento" }}).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onError
                        )
                    }
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = when {
                    dispositivo.alarmaActiva -> MaterialTheme.colorScheme.errorContainer
                    !estaConectado -> MaterialTheme.colorScheme.tertiaryContainer
                    else -> MaterialTheme.colorScheme.surfaceVariant
                }
            )
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = when {
                        dispositivo.alarmaActiva -> "ALARMA SONANDO"
                        !estaConectado -> "Modo sin conexión (caché local)"
                        else -> "Pastillero en línea"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        dispositivo.alarmaActiva -> MaterialTheme.colorScheme.onErrorContainer
                        !estaConectado -> MaterialTheme.colorScheme.onTertiaryContainer
                        else -> MaterialTheme.colorScheme.primary
                    }
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text("Estado: ${dispositivo.estado}", style = MaterialTheme.typography.bodyLarge)
                if (dispositivo.medicamentoActual.isNotEmpty()) {
                    Text(
                        "Medicamento activo: ${dispositivo.medicamentoActual}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Último evento: ${dispositivo.ultimoEvento}",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        if (comandoPendiente) {
            Spacer(modifier = Modifier.height(12.dp))
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Text(
                if (estaConectado) {
                    "Enviando comando al ESP32 (${dispositivo.comando})..."
                } else {
                    "Comando en cola local (${dispositivo.comando}). Se enviará al recuperar internet."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 4.dp)
            )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Button(
            onClick = {
                aviso = ""
                if (!estaConectado) {
                    firebaseHelper.enviarComando("CONFIRM")
                    firebaseHelper.guardarLog("Confirmación en cola offline por ${usuario.nombre}")
                    aviso = "Sin conexión: confirmación guardada en caché local para sincronizar al volver internet."
                } else {
                    firebaseHelper.enviarComando("CONFIRM") { ok ->
                        if (ok) {
                            firebaseHelper.guardarLog("Confirmación enviada desde app por ${usuario.nombre}")
                            aviso = "Confirmación enviada al pastillero."
                        } else {
                            aviso = "Error al enviar confirmación."
                        }
                    }
                }
            },
            enabled = !comandoPendiente,
            modifier = Modifier
                .fillMaxWidth()
                .height(60.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (dispositivo.alarmaActiva) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                }
            )
        ) {
            Text(
                text = if (dispositivo.alarmaActiva) "APAGAR ALARMA / CONFIRMAR TOMA" else "CONFIRMAR TOMA",
                fontWeight = FontWeight.Bold
            )
        }

        if (aviso.isNotEmpty()) {
            Text(
                aviso,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 8.dp)
            )
        }

        if (esAdmin) {
            Spacer(modifier = Modifier.height(28.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(16.dp))

            Text("Herramientas de Administrador", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = medicamentoPrueba,
                onValueChange = {
                    medicamentoPrueba = it
                    errorMedPrueba = ""
                },
                label = { Text("Medicamento para prueba manual") },
                isError = errorMedPrueba.isNotEmpty(),
                supportingText = if (errorMedPrueba.isNotEmpty()) {
                    { Text(errorMedPrueba) }
                } else null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    val errMed = ValidacionEntrada.validarMedicamento(medicamentoPrueba)
                    if (errMed.isNotEmpty()) {
                        errorMedPrueba = errMed
                        return@OutlinedButton
                    }
                    val med = medicamentoPrueba.trim()
                    firebaseHelper.enviarComando("TEST:$med") { ok ->
                        aviso = if (ok) "Alarma de prueba enviada ($med)." else "Error enviando prueba."
                    }
                },
                enabled = !comandoPendiente && estaConectado,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (estaConectado) "Disparar Alarma de Prueba" else "Prueba manual (requiere internet)")
            }

            Spacer(modifier = Modifier.height(12.dp))

            FilledTonalButton(
                onClick = { mostrarDialogoWifi = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.Wifi, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Configurar Wi-Fi del Pastillero")
            }
        }
    }

    if (mostrarDialogoWifi) {
        AlertDialog(
            onDismissRequest = { mostrarDialogoWifi = false },
            title = { Text("Configurar Wi-Fi (WiFiManager)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Sigue estos pasos para cambiar la red Wi-Fi del pastillero:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text("1. Si el pastillero ya está conectado a otra red, reinicia su Wi-Fi:")
                    OutlinedButton(
                        enabled = estaConectado,
                        onClick = {
                            firebaseHelper.enviarComando("RESET_WIFI")
                            aviso = "Comando RESET_WIFI enviado. Busca la red Pastillero-IoT-Config."
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (estaConectado) "1. Activar modo configuración" else "1. Activar modo configuración (sin red)")
                    }

                    Text("2. Conecta tu celular a la red \"Pastillero-IoT-Config\" (clave: Pastillero2026):")
                    OutlinedButton(
                        onClick = {
                            context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("2. Abrir ajustes de Wi-Fi")
                    }

                    Text("3. Abre el portal cautivo para elegir tu Wi-Fi y clave:")
                    Button(
                        onClick = {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("http://192.168.4.1"))
                            context.startActivity(intent)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("3. Abrir Portal (192.168.4.1)")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { mostrarDialogoWifi = false }) {
                    Text("Cerrar")
                }
            }
        )
    }
}

// =========================================================================
// VISTA 2: GRUPOS DE ALARMAS (CRUD ADMIN / LECTURA FILTRADA PACIENTE)
// =========================================================================
@Composable
fun AlarmasView(
    firebaseHelper: FirebaseHelper,
    listaAlarmas: List<AlarmaItem>,
    listaUsuarios: List<UsuarioPerfil>,
    usuario: UsuarioPerfil,
    esAdmin: Boolean
) {
    var mostrarDialogo by remember { mutableStateOf(false) }
    var alarmaAEditar by remember { mutableStateOf<AlarmaItem?>(null) }

    val alarmasVisibles = if (esAdmin) {
        listaAlarmas
    } else {
        listaAlarmas.filter { it.pacienteUid == usuario.uid || it.pacienteUid.isEmpty() }
    }

    val pacientesActivos = listaUsuarios.filter { it.rol != "admin" && it.activo }

    Scaffold(
        floatingActionButton = {
            if (esAdmin) {
                FloatingActionButton(
                    onClick = {
                        alarmaAEditar = null
                        mostrarDialogo = true
                    }
                ) {
                    Icon(Icons.Filled.Add, contentDescription = "Nueva alarma")
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .fillMaxSize()
        ) {
            Text(
                text = if (esAdmin) "Grupos de Alarmas" else "Mis Alarmas Asignadas",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(12.dp))

            if (alarmasVisibles.isEmpty()) {
                Text(
                    text = if (esAdmin) "No hay alarmas creadas. Toca + para agregar una." else "No tienes alarmas asignadas todavía.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(alarmasVisibles, key = { it.id }) { alarma ->
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            alarma.medicamento,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        val repeticion = if (alarma.cadaHoras > 0) {
                                            "Desde ${alarma.horaInicio} • cada ${alarma.cadaHoras} h"
                                        } else {
                                            "Diaria a las ${alarma.horaInicio}"
                                        }
                                        Text(repeticion, style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            "Paciente: ${alarma.pacienteNombre}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }

                                    if (esAdmin) {
                                        Switch(
                                            checked = alarma.activa,
                                            onCheckedChange = { nuevoEstado ->
                                                firebaseHelper.cambiarEstadoAlarma(alarma.id, nuevoEstado)
                                            }
                                        )
                                    } else {
                                        Text(
                                            text = if (alarma.activa) "Activa" else "Pausada",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (alarma.activa) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                        )
                                    }
                                }

                                if (esAdmin) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                        TextButton(onClick = {
                                            alarmaAEditar = alarma
                                            mostrarDialogo = true
                                        }) {
                                            Icon(Icons.Filled.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Editar")
                                        }
                                        TextButton(
                                            onClick = { firebaseHelper.eliminarAlarma(alarma) },
                                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                        ) {
                                            Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Eliminar")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (mostrarDialogo) {
        DialogoAlarma(
            alarmaInicial = alarmaAEditar,
            pacientes = pacientesActivos,
            onDismiss = { mostrarDialogo = false },
            onGuardar = { alarmaNueva ->
                firebaseHelper.guardarAlarma(alarmaNueva) {
                    mostrarDialogo = false
                }
            }
        )
    }
}

@Composable
fun DialogoAlarma(
    alarmaInicial: AlarmaItem?,
    pacientes: List<UsuarioPerfil>,
    onDismiss: () -> Unit,
    onGuardar: (AlarmaItem) -> Unit
) {
    val partesHora = (alarmaInicial?.horaInicio ?: "08:00").split(":")
    var medicamento by remember { mutableStateOf(alarmaInicial?.medicamento ?: "") }
    var horaTxt by remember { mutableStateOf(partesHora.getOrNull(0) ?: "08") }
    var minTxt by remember { mutableStateOf(partesHora.getOrNull(1) ?: "00") }
    var cadaHorasTxt by remember { mutableStateOf((alarmaInicial?.cadaHoras ?: 8).toString()) }
    var activa by remember { mutableStateOf(alarmaInicial?.activa ?: true) }

    var pacienteUid by remember { mutableStateOf(alarmaInicial?.pacienteUid ?: "") }
    var pacienteNombre by remember { mutableStateOf(alarmaInicial?.pacienteNombre ?: "General") }
    var expandirMenu by remember { mutableStateOf(false) }
    var errorForm by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (alarmaInicial == null) "Nueva Alarma" else "Editar Alarma") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = medicamento,
                    onValueChange = {
                        medicamento = it
                        errorForm = ""
                    },
                    label = { Text("Medicamento (Ej: Omeprazol)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = horaTxt,
                        onValueChange = {
                            if (it.length <= 2 && it.all { c -> c.isDigit() }) {
                                horaTxt = it
                                errorForm = ""
                            }
                        },
                        label = { Text("Hora (0-23)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = minTxt,
                        onValueChange = {
                            if (it.length <= 2 && it.all { c -> c.isDigit() }) {
                                minTxt = it
                                errorForm = ""
                            }
                        },
                        label = { Text("Min (0-59)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = cadaHorasTxt,
                    onValueChange = {
                        if (it.length <= 2 && it.all { c -> c.isDigit() }) {
                            cadaHorasTxt = it
                            errorForm = ""
                        }
                    },
                    label = { Text("Repetir cada X horas (0 = 1 vez/día)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Box {
                    OutlinedButton(
                        onClick = { expandirMenu = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Paciente: $pacienteNombre")
                    }
                    DropdownMenu(
                        expanded = expandirMenu,
                        onDismissRequest = { expandirMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("General (todos)") },
                            onClick = {
                                pacienteUid = ""
                                pacienteNombre = "General"
                                expandirMenu = false
                            }
                        )
                        pacientes.forEach { pac ->
                            DropdownMenuItem(
                                text = {
                                    val etiqueta = if (pac.usuario.isNotBlank()) "${pac.nombre} (${pac.usuario})" else pac.nombre
                                    Text(etiqueta)
                                },
                                onClick = {
                                    pacienteUid = pac.uid
                                    pacienteNombre = pac.nombre
                                    expandirMenu = false
                                }
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = activa, onCheckedChange = { activa = it })
                    Text("Alarma activa")
                }

                if (errorForm.isNotEmpty()) {
                    Text(errorForm, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                val errMed = ValidacionEntrada.validarMedicamento(medicamento)
                val h = horaTxt.toIntOrNull()
                val m = minTxt.toIntOrNull()
                val cadaH = cadaHorasTxt.toIntOrNull() ?: 0

                if (errMed.isNotEmpty()) {
                    errorForm = errMed
                } else if (h == null || h !in 0..23 || m == null || m !in 0..59) {
                    errorForm = "Hora inválida (usa formato 24h, ej: 10 y 30)."
                } else if (cadaH < 0 || cadaH > 24) {
                    errorForm = "Repetición debe estar entre 0 y 24 horas."
                } else {
                    val horaFormateada = "%02d:%02d".format(h, m)
                    onGuardar(
                        AlarmaItem(
                            id = alarmaInicial?.id ?: "",
                            medicamento = medicamento.trim(),
                            horaInicio = horaFormateada,
                            cadaHoras = cadaH,
                            activa = activa,
                            pacienteUid = pacienteUid,
                            pacienteNombre = pacienteNombre
                        )
                    )
                }
            }) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

// =========================================================================
// VISTA 3: CRUD DE PACIENTES + DESBLOQUEO + RECUPERACIÓN DE CLAVE
// =========================================================================
@Composable
fun PacientesView(
    firebaseHelper: FirebaseHelper,
    listaUsuarios: List<UsuarioPerfil>,
    cuentasBloqueadas: Set<String>,
    estaConectado: Boolean
) {
    val context = LocalContext.current
    var mostrarCrear by remember { mutableStateOf(false) }
    var usuarioAEditar by remember { mutableStateOf<UsuarioPerfil?>(null) }
    var mensajeEstado by remember { mutableStateOf("") }

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(onClick = { mostrarCrear = true }) {
                Icon(Icons.Filled.Add, contentDescription = "Crear paciente")
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .fillMaxSize()
        ) {
            Text(
                "Gestión de Cuentas",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            if (mensajeEstado.isNotEmpty()) {
                Text(
                    mensajeEstado,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            Spacer(modifier = Modifier.height(12.dp))

            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(listaUsuarios, key = { it.uid }) { usr ->
                    val hashEmail = CryptoHelper.sha256(usr.email)
                    val estaBloqueado = cuentasBloqueadas.contains(hashEmail)

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = if (estaBloqueado) {
                                MaterialTheme.colorScheme.errorContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            }
                        )
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        usr.nombre,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    if (usr.usuario.isNotBlank()) {
                                        Text(
                                            "Usuario de acceso: ${usr.usuario}",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(usr.email, style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        text = "${usr.rol.uppercase()} • ${if (usr.activo) "Activo" else "Desactivado"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (usr.activo) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                    )
                                }

                                if (usr.rol != "admin") {
                                    IconButton(onClick = { usuarioAEditar = usr }) {
                                        Icon(Icons.Filled.Edit, contentDescription = "Editar paciente")
                                    }
                                }
                            }

                            if (estaBloqueado) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Filled.Lock,
                                            contentDescription = "Bloqueado",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            "BLOQUEADO (3 intentos)",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                    Button(
                                        onClick = {
                                            firebaseHelper.desbloquearCuenta(usr) { ok ->
                                                mensajeEstado = if (ok) {
                                                    "Cuenta de ${usr.nombre} desbloqueada."
                                                } else {
                                                    "No se pudo desbloquear."
                                                }
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                                    ) {
                                        Text("Desbloquear")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (mostrarCrear) {
        var nombre by remember { mutableStateOf("") }
        var usuarioCorto by remember { mutableStateOf("") }
        var email by remember { mutableStateOf("") }
        var pass by remember { mutableStateOf("") }
        var errorCrear by remember { mutableStateOf("") }
        var guardando by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { if (!guardando) mostrarCrear = false },
            title = { Text("Crear Cuenta de Paciente") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = nombre,
                        onValueChange = {
                            nombre = it
                            errorCrear = ""
                        },
                        label = { Text("Nombre completo") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = usuarioCorto,
                        onValueChange = {
                            usuarioCorto = it.replace(" ", "")
                            errorCrear = ""
                        },
                        label = { Text("Usuario corto (sin @, ej: donjuan)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = email,
                        onValueChange = {
                            email = it
                            errorCrear = ""
                        },
                        label = { Text("Correo real (para recuperar clave)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = pass,
                        onValueChange = {
                            pass = it
                            errorCrear = ""
                        },
                        label = { Text("Contraseña (mín. 6 caracteres)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (errorCrear.isNotEmpty()) {
                        Text(errorCrear, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !guardando,
                    onClick = {
                        val err = ValidacionEntrada.validarNombre(nombre).ifEmpty {
                            ValidacionEntrada.validarAlias(usuarioCorto)
                        }.ifEmpty {
                            ValidacionEntrada.validarCorreo(email)
                        }.ifEmpty {
                            ValidacionEntrada.validarPassword(pass)
                        }
                        if (err.isNotEmpty()) {
                            errorCrear = err
                            return@Button
                        }
                        if (!estaConectado || !RedHelper.hayInternet(context)) {
                            errorCrear = "Sin conexión a internet. Se requiere conexión para crear cuentas."
                            return@Button
                        }
                        guardando = true
                        errorCrear = ""
                        firebaseHelper.crearPaciente(context, nombre, usuarioCorto, email, pass) { ok, msg ->
                            guardando = false
                            if (ok) {
                                mensajeEstado = msg
                                mostrarCrear = false
                            } else {
                                errorCrear = msg
                            }
                        }
                    }
                ) {
                    Text(if (guardando) "Creando..." else "Crear")
                }
            },
            dismissButton = {
                TextButton(enabled = !guardando, onClick = { mostrarCrear = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    usuarioAEditar?.let { usr ->
        var nombreEdit by remember { mutableStateOf(usr.nombre) }
        var activoEdit by remember { mutableStateOf(usr.activo) }
        var errorEdit by remember { mutableStateOf("") }
        val hashEmail = CryptoHelper.sha256(usr.email)
        val estaBloqueado = cuentasBloqueadas.contains(hashEmail)

        AlertDialog(
            onDismissRequest = { usuarioAEditar = null },
            title = { Text("Editar Paciente") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (usr.usuario.isNotBlank()) {
                        Text(
                            "Usuario corto: ${usr.usuario}",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(usr.email, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = nombreEdit,
                        onValueChange = {
                            nombreEdit = it
                            errorEdit = ""
                        },
                        label = { Text("Nombre") },
                        isError = errorEdit.isNotEmpty(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (errorEdit.isNotEmpty()) {
                        Text(errorEdit, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = activoEdit, onCheckedChange = { activoEdit = it })
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (activoEdit) "Cuenta habilitada" else "Cuenta desactivada (sin acceso)")
                    }

                    HorizontalDivider()

                    OutlinedButton(
                        enabled = estaConectado,
                        onClick = {
                            if (!RedHelper.hayInternet(context)) {
                                errorEdit = "Sin conexión a internet para enviar el enlace."
                                return@OutlinedButton
                            }
                            firebaseHelper.enviarRecuperacionClave(usr.email) { _, msg ->
                                mensajeEstado = msg
                                usuarioAEditar = null
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (estaConectado) "Enviar enlace para cambiar clave" else "Cambiar clave (requiere internet)")
                    }

                    if (estaBloqueado) {
                        Button(
                            onClick = {
                                firebaseHelper.desbloquearCuenta(usr) { ok ->
                                    mensajeEstado = if (ok) {
                                        "Cuenta de ${usr.nombre} desbloqueada."
                                    } else {
                                        "Error al desbloquear."
                                    }
                                    usuarioAEditar = null
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Desbloquear acceso ahora")
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val errNom = ValidacionEntrada.validarNombre(nombreEdit)
                    if (errNom.isNotEmpty()) {
                        errorEdit = errNom
                        return@Button
                    }
                    firebaseHelper.actualizarPaciente(usr.uid, nombreEdit, activoEdit) {
                        mensajeEstado = "Paciente actualizado."
                        usuarioAEditar = null
                    }
                }) {
                    Text("Guardar")
                }
            },
            dismissButton = {
                TextButton(onClick = { usuarioAEditar = null }) { Text("Cancelar") }
            }
        )
    }
}

// =========================================================================
// VISTA 4: HISTORIAL DEL SISTEMA (SOLO ADMIN)
// =========================================================================
@Composable
fun LogsView(firebaseHelper: FirebaseHelper) {
    var listaLogs by remember { mutableStateOf(listOf<String>()) }

    DisposableEffect(Unit) {
        val listener = firebaseHelper.escucharLogs { nuevosLogs ->
            listaLogs = nuevosLogs
        }
        onDispose {
            firebaseHelper.dejarDeEscucharLogs(listener)
        }
    }

    Column(
        modifier = Modifier
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .fillMaxSize()
    ) {
        Text("Historial del Sistema", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(10.dp))

        LazyColumn(modifier = Modifier.fillMaxSize()) {
            items(listaLogs) { log ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Text(
                        text = log,
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
    }
}