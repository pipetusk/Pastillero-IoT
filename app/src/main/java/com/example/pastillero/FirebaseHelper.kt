package com.example.pastillero

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.util.Patterns
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class UsuarioPerfil(
    val uid: String = "",
    val nombre: String = "",
    val usuario: String = "",
    val email: String = "",
    val rol: String = "paciente",
    val activo: Boolean = true
)

data class AlarmaItem(
    val id: String = "",
    val medicamento: String = "",
    val horaInicio: String = "08:00",
    val cadaHoras: Int = 8,
    val activa: Boolean = true,
    val pacienteUid: String = "",
    val pacienteNombre: String = "General"
)

data class EstadoDispositivo(
    val alarmaActiva: Boolean = false,
    val alertaCritica: Boolean = false,
    val comando: String = "",
    val estado: String = "Conectando...",
    val medicamentoActual: String = "",
    val ultimoEvento: String = "Sin eventos registrados"
)

object RedHelper {
    fun hayInternet(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val red = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(red) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && (
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
                        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                )
    }
}

object ValidacionEntrada {
    private val REGEX_ALIAS = Regex("^[a-z0-9._-]{3,20}$")

    fun validarIdentificador(valor: String): String {
        val limpio = valor.trim().lowercase()
        if (limpio.isEmpty()) return "Ingresa tu usuario corto o correo electrónico."
        if (limpio.contains(" ")) return "El usuario o correo no debe tener espacios."
        return if (limpio.contains("@")) {
            if (Patterns.EMAIL_ADDRESS.matcher(limpio).matches()) ""
            else "Formato de correo electrónico inválido."
        } else {
            if (REGEX_ALIAS.matches(limpio)) ""
            else "Usuario corto inválido (3 a 20 caracteres: letras, números, punto o guion)."
        }
    }

    fun validarCorreo(valor: String): String {
        val limpio = valor.trim().lowercase()
        if (limpio.isEmpty()) return "Ingresa un correo electrónico."
        if (!Patterns.EMAIL_ADDRESS.matcher(limpio).matches()) return "Formato de correo electrónico inválido."
        return ""
    }

    fun validarAlias(valor: String): String {
        val limpio = valor.trim().lowercase()
        if (limpio.isEmpty()) return "Ingresa un usuario corto."
        if (!REGEX_ALIAS.matches(limpio)) return "Usa 3 a 20 caracteres (letras, números, punto o guion, sin @)."
        return ""
    }

    fun validarPassword(valor: String): String {
        if (valor.isEmpty()) return "Ingresa tu contraseña."
        if (valor.length < 6) return "La contraseña debe tener al menos 6 caracteres."
        if (valor.contains(" ")) return "La contraseña no debe contener espacios."
        return ""
    }

    fun validarNombre(valor: String): String {
        if (valor.trim().length < 3) return "Ingresa un nombre válido (mínimo 3 caracteres)."
        return ""
    }

    fun validarMedicamento(valor: String): String {
        val limpio = valor.trim()
        if (limpio.length < 2) return "Ingresa el nombre del medicamento (mínimo 2 caracteres)."
        if (limpio.length > 32) return "El nombre del medicamento es demasiado largo."
        return ""
    }
}

class FirebaseHelper {
    companion object {
        const val MAX_INTENTOS_LOGIN = 3
    }

    private val auth = FirebaseAuth.getInstance()
    private val database = FirebaseDatabase.getInstance()
    private val db = database.reference

    init {
        db.child("dispositivo").keepSynced(true)
        db.child("historial").keepSynced(true)
        db.child("usuarios").keepSynced(true)
    }

    private fun traducirErrorAuth(e: Exception): String = when (e) {
        is FirebaseNetworkException -> "Sin conexión con el servidor. Revisa tu red e intenta nuevamente."
        is FirebaseTooManyRequestsException -> "Demasiados intentos en poco tiempo. Espera unos minutos."
        is FirebaseAuthUserCollisionException -> "Ese correo electrónico ya se encuentra registrado."
        is FirebaseAuthInvalidCredentialsException -> "Las credenciales ingresadas no son válidas."
        else -> "No se pudo completar la operación. Verifica tus datos y conexión."
    }

    // --- 0. MONITOR DE CONEXIÓN EN TIEMPO REAL (.info/connected) ---
    fun escucharConexion(onCambio: (Boolean) -> Unit): ValueEventListener {
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val conectado = snapshot.getValue(Boolean::class.java) ?: false
                onCambio(conectado)
            }

            override fun onCancelled(error: DatabaseError) {
                onCambio(false)
            }
        }
        database.getReference(".info/connected").addValueEventListener(listener)
        return listener
    }

    fun dejarDeEscucharConexion(listener: ValueEventListener) {
        database.getReference(".info/connected").removeEventListener(listener)
    }

    // --- 1. SESIÓN PERSISTENTE + LOGIN FLEXIBLE + BLOQUEO PERSISTENTE ---
    fun verificarSesionActiva(onResultado: (UsuarioPerfil?) -> Unit) {
        val user = auth.currentUser
        if (user == null) {
            onResultado(null)
            return
        }

        db.child("usuarios").child(user.uid)
            .addListenerForSingleValueEvent(object : ValueEventListener {
                override fun onDataChange(snapshot: DataSnapshot) {
                    if (!snapshot.exists()) {
                        auth.signOut()
                        onResultado(null)
                        return
                    }

                    val activo = snapshot.child("activo").getValue(Boolean::class.java) ?: true
                    if (!activo) {
                        auth.signOut()
                        onResultado(null)
                        return
                    }

                    val perfil = UsuarioPerfil(
                        uid = user.uid,
                        nombre = CryptoHelper.descifrar(
                            snapshot.child("nombre").getValue(String::class.java) ?: "Usuario"
                        ),
                        usuario = CryptoHelper.descifrar(
                            snapshot.child("usuario").getValue(String::class.java) ?: ""
                        ),
                        email = CryptoHelper.descifrar(
                            snapshot.child("email").getValue(String::class.java) ?: (user.email ?: "")
                        ),
                        rol = snapshot.child("rol").getValue(String::class.java) ?: "paciente",
                        activo = true
                    )
                    onResultado(perfil)
                }

                override fun onCancelled(error: DatabaseError) {
                    onResultado(null)
                }
            })
    }

    fun login(identificador: String, pass: String, onResultado: (UsuarioPerfil?, String) -> Unit) {
        val errId = ValidacionEntrada.validarIdentificador(identificador)
        if (errId.isNotEmpty()) {
            onResultado(null, errId)
            return
        }
        val errPass = ValidacionEntrada.validarPassword(pass)
        if (errPass.isNotEmpty()) {
            onResultado(null, errPass)
            return
        }

        val idLimpio = identificador.trim().lowercase()
        if (idLimpio.contains("@")) {
            ejecutarLoginConBloqueo(idLimpio, pass, idLimpio, onResultado)
        } else {
            val aliasHash = CryptoHelper.sha256(idLimpio)
            db.child("alias_login").child(aliasHash).get()
                .addOnSuccessListener { snap ->
                    val emailCifrado = snap.getValue(String::class.java)
                    if (!emailCifrado.isNullOrBlank()) {
                        val emailReal = CryptoHelper.descifrar(emailCifrado).trim().lowercase()
                        ejecutarLoginConBloqueo(emailReal, pass, idLimpio, onResultado)
                    } else {
                        procesarFalloEnClaveHash(aliasHash, idLimpio) { msg ->
                            onResultado(null, msg)
                        }
                    }
                }
                .addOnFailureListener {
                    onResultado(null, "No se pudo verificar el usuario. Revisa tu conexión a internet.")
                }
        }
    }

    private fun ejecutarLoginConBloqueo(
        email: String,
        pass: String,
        etiquetaLog: String,
        onResultado: (UsuarioPerfil?, String) -> Unit
    ) {
        val claveHash = CryptoHelper.sha256(email)
        val refSeguridad = db.child("login_seguridad").child(claveHash)

        refSeguridad.get()
            .addOnSuccessListener { snap ->
                val estaBloqueado = snap.child("bloqueado").getValue(Boolean::class.java) ?: false
                val recuperacionPendiente = snap.child("recuperacion_pendiente").getValue(Boolean::class.java) ?: false

                if (estaBloqueado && !recuperacionPendiente) {
                    onResultado(
                        null,
                        "Cuenta bloqueada definitivamente tras $MAX_INTENTOS_LOGIN intentos fallidos. Desbloquéala recuperando tu contraseña por correo o contactando al administrador."
                    )
                    return@addOnSuccessListener
                }

                val intentosPrevios = snap.child("intentos").value?.toString()?.toIntOrNull() ?: 0

                auth.signInWithEmailAndPassword(email, pass)
                    .addOnSuccessListener { result ->
                        val uid = result.user?.uid
                        if (uid == null) {
                            onResultado(null, "No se pudo identificar al usuario.")
                            return@addOnSuccessListener
                        }

                        db.child("usuarios").child(uid).get()
                            .addOnSuccessListener { userSnap ->
                                if (!userSnap.exists()) {
                                    auth.signOut()
                                    onResultado(null, "El usuario no tiene perfil asignado en la base de datos.")
                                    return@addOnSuccessListener
                                }

                                val activo = userSnap.child("activo").getValue(Boolean::class.java) ?: true
                                if (!activo) {
                                    auth.signOut()
                                    onResultado(null, "Esta cuenta fue desactivada por el administrador.")
                                    return@addOnSuccessListener
                                }

                                refSeguridad.removeValue()
                                if (estaBloqueado) {
                                    guardarLog("Cuenta desbloqueada tras recuperación por correo: $etiquetaLog")
                                }

                                val perfil = UsuarioPerfil(
                                    uid = uid,
                                    nombre = CryptoHelper.descifrar(
                                        userSnap.child("nombre").getValue(String::class.java) ?: "Usuario"
                                    ),
                                    usuario = CryptoHelper.descifrar(
                                        userSnap.child("usuario").getValue(String::class.java) ?: ""
                                    ),
                                    email = CryptoHelper.descifrar(
                                        userSnap.child("email").getValue(String::class.java) ?: email
                                    ),
                                    rol = userSnap.child("rol").getValue(String::class.java) ?: "paciente",
                                    activo = true
                                )
                                onResultado(perfil, "")
                            }
                            .addOnFailureListener {
                                auth.signOut()
                                onResultado(null, "No se pudo leer el perfil del usuario. Revisa tu conexión.")
                            }
                    }
                    .addOnFailureListener { e ->
                        if (e is FirebaseNetworkException || e is FirebaseTooManyRequestsException) {
                            onResultado(null, traducirErrorAuth(e))
                            return@addOnFailureListener
                        }
                        if (estaBloqueado) {
                            refSeguridad.child("recuperacion_pendiente").setValue(false)
                            refSeguridad.child("ultimo_intento").setValue(System.currentTimeMillis())
                            guardarLog("Intento fallido tras recuperación (cuenta permanece bloqueada): $etiquetaLog")
                            onResultado(
                                null,
                                "Contraseña incorrecta. La cuenta sigue bloqueada; cambia tu clave desde el enlace del correo o pide desbloqueo al administrador."
                            )
                        } else {
                            registrarFalloLogin(claveHash, intentosPrevios, etiquetaLog) { msg ->
                                onResultado(null, msg)
                            }
                        }
                    }
            }
            .addOnFailureListener {
                onResultado(null, "No se pudo consultar el estado de seguridad. Revisa tu conexión.")
            }
    }

    private fun procesarFalloEnClaveHash(
        claveHash: String,
        etiquetaLog: String,
        onMensaje: (String) -> Unit
    ) {
        val refSeguridad = db.child("login_seguridad").child(claveHash)
        refSeguridad.get()
            .addOnSuccessListener { snap ->
                val estaBloqueado = snap.child("bloqueado").getValue(Boolean::class.java) ?: false
                if (estaBloqueado) {
                    onMensaje("Acceso bloqueado definitivamente tras $MAX_INTENTOS_LOGIN intentos fallidos. Contacta al administrador.")
                } else {
                    val prev = snap.child("intentos").value?.toString()?.toIntOrNull() ?: 0
                    registrarFalloLogin(claveHash, prev, etiquetaLog, onMensaje)
                }
            }
            .addOnFailureListener {
                onMensaje("No se pudo verificar la cuenta. Revisa tu conexión.")
            }
    }

    private fun registrarFalloLogin(
        claveHash: String,
        intentosPrevios: Int,
        etiquetaLog: String,
        onMensaje: (String) -> Unit
    ) {
        val ahora = System.currentTimeMillis()
        val nuevosIntentos = intentosPrevios + 1
        val refSeguridad = db.child("login_seguridad").child(claveHash)

        if (nuevosIntentos >= MAX_INTENTOS_LOGIN) {
            val datos = mapOf(
                "intentos" to nuevosIntentos,
                "bloqueado" to true,
                "recuperacion_pendiente" to false,
                "ultimo_intento" to ahora
            )
            refSeguridad.setValue(datos)
            guardarLog("Cuenta bloqueada definitivamente ($MAX_INTENTOS_LOGIN intentos fallidos): $etiquetaLog")
            onMensaje("Cuenta bloqueada definitivamente tras $MAX_INTENTOS_LOGIN intentos fallidos. Desbloquéala recuperando tu contraseña por correo o contactando al administrador.")
        } else {
            val datos = mapOf(
                "intentos" to nuevosIntentos,
                "bloqueado" to false,
                "recuperacion_pendiente" to false,
                "ultimo_intento" to ahora
            )
            refSeguridad.setValue(datos)
            guardarLog("Login fallido ($nuevosIntentos/$MAX_INTENTOS_LOGIN): $etiquetaLog")
            onMensaje("Usuario/correo o contraseña incorrectos (Intento $nuevosIntentos/$MAX_INTENTOS_LOGIN).")
        }
    }

    fun enviarRecuperacionClave(
        identificador: String,
        onResultado: (Boolean, String) -> Unit
    ) {
        val errId = ValidacionEntrada.validarIdentificador(identificador)
        if (errId.isNotEmpty()) {
            onResultado(false, errId)
            return
        }

        val idLimpio = identificador.trim().lowercase()
        val enviarAEmail: (String) -> Unit = { correoDestino ->
            auth.sendPasswordResetEmail(correoDestino)
                .addOnSuccessListener {
                    val refSeguridad = db.child("login_seguridad").child(CryptoHelper.sha256(correoDestino))
                    refSeguridad.get().addOnSuccessListener { snap ->
                        if (snap.child("bloqueado").getValue(Boolean::class.java) == true) {
                            refSeguridad.child("recuperacion_pendiente").setValue(true)
                        }
                    }
                    guardarLog("Solicitud de recuperación y desbloqueo por correo: $idLimpio")
                    onResultado(
                        true,
                        "Enlace enviado al correo registrado. Cambia tu contraseña e inicia sesión para desbloquear tu cuenta."
                    )
                }
                .addOnFailureListener { e ->
                    onResultado(false, traducirErrorAuth(e))
                }
        }

        if (idLimpio.contains("@")) {
            enviarAEmail(idLimpio)
        } else {
            val aliasHash = CryptoHelper.sha256(idLimpio)
            db.child("alias_login").child(aliasHash).get()
                .addOnSuccessListener { snap ->
                    val emailCifrado = snap.getValue(String::class.java)
                    if (!emailCifrado.isNullOrBlank()) {
                        enviarAEmail(CryptoHelper.descifrar(emailCifrado).trim().lowercase())
                    } else {
                        onResultado(false, "No encontramos un usuario registrado con ese nombre.")
                    }
                }
                .addOnFailureListener {
                    onResultado(false, "Error al buscar el usuario. Revisa tu conexión.")
                }
        }
    }

    fun escucharBloqueos(onCambio: (Set<String>) -> Unit): ValueEventListener {
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val bloqueadas = mutableSetOf<String>()
                for (item in snapshot.children) {
                    val hash = item.key ?: continue
                    val bloqueado = item.child("bloqueado").getValue(Boolean::class.java) ?: false
                    if (bloqueado) {
                        bloqueadas.add(hash)
                    }
                }
                onCambio(bloqueadas)
            }

            override fun onCancelled(error: DatabaseError) {
                println("Error leyendo bloqueos: ${error.message}")
            }
        }
        db.child("login_seguridad").addValueEventListener(listener)
        return listener
    }

    fun dejarDeEscucharBloqueos(listener: ValueEventListener) {
        db.child("login_seguridad").removeEventListener(listener)
    }

    fun desbloquearCuenta(usuario: UsuarioPerfil, onResultado: (Boolean) -> Unit) {
        val hashEmail = CryptoHelper.sha256(usuario.email)
        db.child("login_seguridad").child(hashEmail).removeValue()
            .addOnSuccessListener {
                if (usuario.usuario.isNotBlank()) {
                    db.child("login_seguridad").child(CryptoHelper.sha256(usuario.usuario)).removeValue()
                }
                guardarLog("Admin desbloqueó cuenta de ${usuario.nombre}")
                onResultado(true)
            }
            .addOnFailureListener { onResultado(false) }
    }

    fun cerrarSesion() {
        auth.signOut()
    }

    // --- 2. CRUD DE PACIENTES ---
    fun crearPaciente(
        context: Context,
        nombre: String,
        usuarioCorto: String,
        email: String,
        pass: String,
        onResultado: (Boolean, String) -> Unit
    ) {
        val err = ValidacionEntrada.validarNombre(nombre).ifEmpty {
            ValidacionEntrada.validarAlias(usuarioCorto)
        }.ifEmpty {
            ValidacionEntrada.validarCorreo(email)
        }.ifEmpty {
            ValidacionEntrada.validarPassword(pass)
        }
        if (err.isNotEmpty()) {
            onResultado(false, err)
            return
        }

        val nombreLimpio = nombre.trim()
        val aliasLimpio = usuarioCorto.trim().lowercase()
        val correoLimpio = email.trim().lowercase()
        val aliasHash = CryptoHelper.sha256(aliasLimpio)

        db.child("alias_login").child(aliasHash).get()
            .addOnSuccessListener { aliasSnap ->
                if (aliasSnap.exists()) {
                    onResultado(false, "El usuario \"$aliasLimpio\" ya está ocupado. Elige otro.")
                    return@addOnSuccessListener
                }

                val appPrincipal = FirebaseApp.getInstance()
                val appSecundaria = try {
                    FirebaseApp.getInstance("PastilleroRegistroSecundario")
                } catch (_: IllegalStateException) {
                    FirebaseApp.initializeApp(
                        context.applicationContext,
                        appPrincipal.options,
                        "PastilleroRegistroSecundario"
                    )
                }

                val authSecundario = FirebaseAuth.getInstance(appSecundaria)
                authSecundario.createUserWithEmailAndPassword(correoLimpio, pass)
                    .addOnSuccessListener { result ->
                        val nuevoUid = result.user?.uid
                        authSecundario.signOut()

                        if (nuevoUid == null) {
                            onResultado(false, "No se generó UID para el paciente.")
                            return@addOnSuccessListener
                        }

                        val emailCifrado = CryptoHelper.cifrar(correoLimpio)
                        val datosUsuario = mapOf(
                            "nombre" to CryptoHelper.cifrar(nombreLimpio),
                            "usuario" to CryptoHelper.cifrar(aliasLimpio),
                            "email" to emailCifrado,
                            "rol" to "paciente",
                            "activo" to true
                        )

                        db.child("usuarios").child(nuevoUid).setValue(datosUsuario)
                            .addOnSuccessListener {
                                db.child("alias_login").child(aliasHash).setValue(emailCifrado)
                                guardarLog("Admin creó paciente: $nombreLimpio (usuario: $aliasLimpio)")
                                onResultado(true, "Paciente creado. Puede entrar escribiendo \"$aliasLimpio\".")
                            }
                            .addOnFailureListener {
                                onResultado(false, "No se pudo guardar el perfil del paciente en la base de datos.")
                            }
                    }
                    .addOnFailureListener { e ->
                        onResultado(false, traducirErrorAuth(e))
                    }
            }
            .addOnFailureListener {
                onResultado(false, "No se pudo verificar disponibilidad del usuario. Revisa tu conexión.")
            }
    }

    fun actualizarPaciente(
        uid: String,
        nuevoNombre: String,
        activo: Boolean,
        onResultado: (Boolean) -> Unit
    ) {
        val nombreLimpio = nuevoNombre.trim()
        val cambios = mapOf<String, Any>(
            "nombre" to CryptoHelper.cifrar(nombreLimpio),
            "activo" to activo
        )
        db.child("usuarios").child(uid).updateChildren(cambios)
            .addOnSuccessListener {
                val estadoTxt = if (activo) "activo" else "desactivado"
                guardarLog("Admin actualizó paciente $nombreLimpio ($estadoTxt)")
                onResultado(true)
            }
            .addOnFailureListener { onResultado(false) }
    }

    fun escucharUsuarios(onCambio: (List<UsuarioPerfil>) -> Unit): ValueEventListener {
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val lista = mutableListOf<UsuarioPerfil>()
                for (item in snapshot.children) {
                    val uid = item.key ?: continue
                    val nombreRaw = item.child("nombre").getValue(String::class.java) ?: "Sin nombre"
                    val usuarioRaw = item.child("usuario").getValue(String::class.java) ?: ""
                    val emailRaw = item.child("email").getValue(String::class.java) ?: ""

                    val perfil = UsuarioPerfil(
                        uid = uid,
                        nombre = CryptoHelper.descifrar(nombreRaw),
                        usuario = CryptoHelper.descifrar(usuarioRaw),
                        email = CryptoHelper.descifrar(emailRaw),
                        rol = item.child("rol").getValue(String::class.java) ?: "paciente",
                        activo = item.child("activo").getValue(Boolean::class.java) ?: true
                    )
                    lista.add(perfil)
                }
                onCambio(lista.sortedWith(compareBy({ it.rol != "admin" }, { it.nombre.lowercase() })))
            }

            override fun onCancelled(error: DatabaseError) {
                println("Error leyendo usuarios: ${error.message}")
            }
        }
        db.child("usuarios").addValueEventListener(listener)
        return listener
    }

    fun dejarDeEscucharUsuarios(listener: ValueEventListener) {
        db.child("usuarios").removeEventListener(listener)
    }

    // --- 3. CRUD DE GRUPOS DE ALARMAS (/dispositivo/alarmas) ---
    fun escucharAlarmas(onCambio: (List<AlarmaItem>) -> Unit): ValueEventListener {
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val lista = mutableListOf<AlarmaItem>()
                for (item in snapshot.children) {
                    val id = item.key ?: continue
                    val pacNombreRaw = item.child("paciente_nombre").getValue(String::class.java) ?: "General"

                    val alarma = AlarmaItem(
                        id = id,
                        medicamento = item.child("medicamento").getValue(String::class.java) ?: "Medicamento",
                        horaInicio = item.child("hora_inicio").getValue(String::class.java) ?: "08:00",
                        cadaHoras = item.child("cada_horas").value?.toString()?.toIntOrNull() ?: 0,
                        activa = item.child("activa").getValue(Boolean::class.java) ?: false,
                        pacienteUid = item.child("paciente_uid").getValue(String::class.java) ?: "",
                        pacienteNombre = CryptoHelper.descifrar(pacNombreRaw)
                    )
                    lista.add(alarma)
                }
                onCambio(lista.sortedBy { it.horaInicio })
            }

            override fun onCancelled(error: DatabaseError) {
                println("Error leyendo alarmas: ${error.message}")
            }
        }
        db.child("dispositivo").child("alarmas").addValueEventListener(listener)
        return listener
    }

    fun dejarDeEscucharAlarmas(listener: ValueEventListener) {
        db.child("dispositivo").child("alarmas").removeEventListener(listener)
    }

    fun guardarAlarma(alarma: AlarmaItem, onResultado: (Boolean) -> Unit) {
        val refAlarmas = db.child("dispositivo").child("alarmas")
        val clave = if (alarma.id.isBlank()) refAlarmas.push().key ?: return else alarma.id

        val medLimpio = alarma.medicamento.trim().replace("\"", "").replace("{", "").replace("}", "")
        val pacNombreCifrado = CryptoHelper.cifrar(alarma.pacienteNombre.trim())

        val mapa = mapOf(
            "activa" to alarma.activa,
            "cada_horas" to alarma.cadaHoras,
            "hora_inicio" to alarma.horaInicio,
            "medicamento" to medLimpio,
            "paciente_uid" to alarma.pacienteUid,
            "paciente_nombre" to pacNombreCifrado
        )

        refAlarmas.child(clave).setValue(mapa)
            .addOnSuccessListener {
                val freq = if (alarma.cadaHoras > 0) "cada ${alarma.cadaHoras}h" else "1 vez/día"
                guardarLog("Alarma guardada: $medLimpio (${alarma.horaInicio}, $freq) - ${alarma.pacienteNombre}")
                onResultado(true)
            }
            .addOnFailureListener { onResultado(false) }
    }

    fun cambiarEstadoAlarma(id: String, activa: Boolean) {
        db.child("dispositivo").child("alarmas").child(id).child("activa").setValue(activa)
    }

    fun eliminarAlarma(alarma: AlarmaItem, onResultado: (Boolean) -> Unit = {}) {
        db.child("dispositivo").child("alarmas").child(alarma.id).removeValue()
            .addOnSuccessListener {
                guardarLog("Alarma eliminada: ${alarma.medicamento} (${alarma.horaInicio})")
                onResultado(true)
            }
            .addOnFailureListener { onResultado(false) }
    }

    // --- 4. DISPOSITIVO EN TIEMPO REAL (/dispositivo) ---
    fun escucharDispositivo(onCambio: (EstadoDispositivo) -> Unit): ValueEventListener {
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val info = EstadoDispositivo(
                    alarmaActiva = snapshot.child("alarma_activa").getValue(Boolean::class.java) ?: false,
                    alertaCritica = snapshot.child("alerta_critica").getValue(Boolean::class.java) ?: false,
                    comando = snapshot.child("comando").getValue(String::class.java) ?: "",
                    estado = snapshot.child("estado").getValue(String::class.java) ?: "En espera",
                    medicamentoActual = snapshot.child("medicamento_actual").getValue(String::class.java) ?: "",
                    ultimoEvento = snapshot.child("ultimo_evento").getValue(String::class.java) ?: "Sin eventos"
                )
                onCambio(info)
            }

            override fun onCancelled(error: DatabaseError) {
                println("Error escuchando /dispositivo: ${error.message}")
            }
        }
        db.child("dispositivo").addValueEventListener(listener)
        return listener
    }

    fun dejarDeEscucharDispositivo(listener: ValueEventListener) {
        db.child("dispositivo").removeEventListener(listener)
    }

    fun enviarComando(comando: String, onResultado: (Boolean) -> Unit = {}) {
        db.child("dispositivo").child("comando").setValue(comando)
            .addOnSuccessListener { onResultado(true) }
            .addOnFailureListener { onResultado(false) }
    }

    // --- 5. HISTORIAL CIFRADO EN REPOSO (/historial) ---
    fun guardarLog(accion: String) {
        val formato = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault())
        val fechaActual = formato.format(Date())
        val mapaDatos = mapOf(
            "accion" to CryptoHelper.cifrar(accion),
            "fecha" to fechaActual
        )
        db.child("historial").push().setValue(mapaDatos)
    }

    fun escucharLogs(actualizacionFirebase: (List<String>) -> Unit): ValueEventListener {
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val lista = mutableListOf<String>()
                for (item in snapshot.children) {
                    val actRaw = item.child("accion").getValue(String::class.java) ?: ""
                    val time = item.child("fecha").getValue(String::class.java) ?: ""
                    val act = CryptoHelper.descifrar(actRaw)
                    if (act.isNotEmpty() || time.isNotEmpty()) {
                        lista.add("$time - $act")
                    }
                }
                actualizacionFirebase(lista.reversed())
            }

            override fun onCancelled(error: DatabaseError) {
                println("Error leyendo historial: ${error.message}")
            }
        }
        db.child("historial").addValueEventListener(listener)
        return listener
    }

    fun dejarDeEscucharLogs(listener: ValueEventListener) {
        db.child("historial").removeEventListener(listener)
    }

    // --- 6. CONFIGURACIÓN INICIAL (PRIMER ADMINISTRADOR) ---
    fun escucharAdminConfigurado(onCambio: (Boolean) -> Unit): ValueEventListener {
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val configurado = snapshot.getValue(Boolean::class.java) ?: false
                onCambio(configurado)
            }

            override fun onCancelled(error: DatabaseError) {
                onCambio(true)
            }
        }
        db.child("sistema").child("admin_configurado").addValueEventListener(listener)
        return listener
    }

    fun dejarDeEscucharAdminConfigurado(listener: ValueEventListener) {
        db.child("sistema").child("admin_configurado").removeEventListener(listener)
    }

    fun registrarPrimerAdmin(
        nombre: String,
        email: String,
        pass: String,
        onResultado: (UsuarioPerfil?, String) -> Unit
    ) {
        val err = ValidacionEntrada.validarNombre(nombre).ifEmpty {
            ValidacionEntrada.validarCorreo(email)
        }.ifEmpty {
            ValidacionEntrada.validarPassword(pass)
        }
        if (err.isNotEmpty()) {
            onResultado(null, err)
            return
        }

        val nombreLimpio = nombre.trim()
        val correoLimpio = email.trim().lowercase()

        db.child("sistema").child("admin_configurado").get()
            .addOnSuccessListener { snap ->
                val yaConfigurado = snap.getValue(Boolean::class.java) ?: false
                if (yaConfigurado) {
                    onResultado(null, "Este pastillero ya tiene un administrador registrado.")
                    return@addOnSuccessListener
                }

                auth.createUserWithEmailAndPassword(correoLimpio, pass)
                    .addOnSuccessListener { result ->
                        val nuevoUid = result.user?.uid
                        if (nuevoUid == null) {
                            onResultado(null, "No se pudo obtener el UID del administrador.")
                            return@addOnSuccessListener
                        }

                        val datosAdmin = mapOf(
                            "nombre" to CryptoHelper.cifrar(nombreLimpio),
                            "email" to CryptoHelper.cifrar(correoLimpio),
                            "rol" to "admin",
                            "activo" to true
                        )

                        db.child("usuarios").child(nuevoUid).setValue(datosAdmin)
                            .addOnSuccessListener {
                                db.child("sistema").child("admin_configurado").setValue(true)
                                    .addOnSuccessListener {
                                        guardarLog("Configuración inicial: Administrador registrado ($nombreLimpio)")
                                        val perfil = UsuarioPerfil(
                                            uid = nuevoUid,
                                            nombre = nombreLimpio,
                                            usuario = "",
                                            email = correoLimpio,
                                            rol = "admin",
                                            activo = true
                                        )
                                        onResultado(perfil, "")
                                    }
                                    .addOnFailureListener {
                                        auth.signOut()
                                        onResultado(null, "Error al completar la configuración inicial.")
                                    }
                            }
                            .addOnFailureListener {
                                auth.signOut()
                                onResultado(null, "Error al guardar el perfil de administrador.")
                            }
                    }
                    .addOnFailureListener { e ->
                        onResultado(null, traducirErrorAuth(e))
                    }
            }
            .addOnFailureListener {
                onResultado(null, "No se pudo verificar el estado del pastillero. Revisa tu conexión.")
            }
    }
}