
package com.example.gym360.core.auth;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

//Controla la autorización administrativa del módulo de asistencias durante la sesión actual de la aplicación.
// Permite realizar operaciones locales sin conexión después de haber confirmado los permisos desde Firestore.
// La autorización se conserva únicamente en memoria.
// No se almacena permanentemente en SharedPreferences.

public final class AdminAttendanceSession {
    private static volatile String authorizedUid;
    private AdminAttendanceSession() {
    }

    // Autoriza al administrador después de verificar sus permisos desde el servidor.
    public static void authorize(String uid) {
        FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();

        if (current != null && uid != null && uid.equals(current.getUid())) {
            authorizedUid = uid;
        }
    }

    // Comprueba que la cuenta actual corresponde al administrador previamente autorizado.
    public static boolean isAuthorized(String uid) {
        FirebaseUser current = FirebaseAuth.getInstance().getCurrentUser();
        return current != null && uid != null && uid.equals(current.getUid()) && uid.equals(authorizedUid);
    }

    // Impide ejecutar operaciones administrativas locales cuando no existe una sesión autorizada.
    public static void requireAuthorization(String uid) {
        if (!isAuthorized(uid)) {
            throw new SecurityException("Debes verificar tus permisos administrativos");
        }
    }

    // Elimina la autorización al cerrar sesión.
    public static void clear() {
        authorizedUid = null;
    }
}
